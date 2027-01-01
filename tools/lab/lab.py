#!/usr/bin/env python3
"""Drive the MeshLink lab apps on real phones (ADR 0017 decision 7; standard library only).

`run` builds the lab apps from this worktree, installs them on the named lab phones, launches each with
`key=value` launch arguments, waits for every phone's `done` record, pulls the JSON Lines results into
`build/lab/<run>/` and prints a pass or fail summary. `evidence` turns a run folder into a T9 record under
`docs/evidence/`. The `link-*` scenarios prove the link layer on two phones (ticket 33); `link-proximity`
prints when to move the phones and needs `--attended`; `link-coc-interrupt` toggles Bluetooth and backgrounds a
phone itself and prints `HUMAN NEEDED` when it can't; `inbox-full` fills a phone's inbox until it refuses (ticket 138);
`link-fragment-break` breaks a link mid-message and lets a broadcast expire behind withheld credits (ticket 140);
`swift-task-collection` sends to the Swift lab app on an iPhone, which keeps cancelling its SwiftUI `.task` (ticket 139).
The `mesh-line-*` scenarios force 2-8 phones into a line in `--devices` order
and send across it (ticket 43); a `whoami` step first records every phone's NodeId. `grant` accepts the iOS Bluetooth alert through the UI-test runner; `stop` stops the lab apps. `clock` checks
each phone's clock against the host's and repairs an Android phone's; `run` does the same before it installs.

Phones are named by lab alias only. Aliases resolve through the local, untracked file
`~/.config/meshlink-lab/devices.json` (or `$MESHLINK_LAB_CONFIG/devices.json`); see `tools/lab/README.md`.

Usage (from a dedicated worktree with a clean tree):
  python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,ip15 --profile unsecured
  python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,nothing2 --profile classical --gated --hci-snoop
  python3 tools/lab/lab.py run --scenario link-coc --devices pixel6,ip15 --hci-snoop
  python3 tools/lab/lab.py run --scenario link-credit --devices pixel6,nothing2
  python3 tools/lab/lab.py run --scenario crypto-bench --devices p10lite,se2016 --duration 900
  python3 tools/lab/lab.py run --scenario mesh-line-churn --devices pixel6,ip15,nothing2,ip12mini
  python3 tools/lab/lab.py evidence --run build/lab/<run>
  python3 tools/lab/lab.py grant --devices ip15
  python3 tools/lab/lab.py stop --devices pixel6,ip15
  python3 tools/lab/lab.py clock --devices pixel6,se2016
"""

import argparse
import datetime
import json
import os
import subprocess
import sys
import tempfile
import time
from pathlib import Path

import hci_trace
import lab_clock
import link_trace
from lab_config import ROOT, RESULTS, LabError, config_dir, load_config, load_key, log, resolve, split_list
from lab_devices import Lab, command, require_worktree, runner_command
from lab_evidence import evidence
from lab_plan import (BEARERS, DEFAULT_DURATIONS_S, DURATION_S, FLEET_SMOKE, LINK_COC, LINK_PHY, NODE_LISTS, PAIRED,
                      PROFILES, SCENARIOS, WHOAMI, attended_problem, coc_problem, cue_actions, cues, default_run_id,
                      dropper_problem, expected_bearer, hidden_keys, method, plan, swift_problem, swift_receiver)
from lab_results import app_failures, delivery_check, first, last, node_ids, outcome, records, summary

DONE_GRACE_S = 120
POLL_S = 10
TRACED = (PAIRED, LINK_PHY, LINK_COC)
# btsnoop and run times come from different clocks; the trace window takes this much on either side.
TRACE_SLACK_S = 60


def require_snoop_mode(alias, mode):
    if problem := hci_trace.mode_problem(alias, mode):
        raise LabError(problem)


def wait(lab, devices, run_id, out_dir, deadline, cue_list, started, actions=(), clock=time.time, sleep=time.sleep):
    """Polls every phone each cycle until each has a `done` record or the deadline passes; prints each cue
    when its time comes and starts each action (`cue_actions`) at its start time. An action that fails asks
    for a person. Returns the records per alias."""
    pending, results, cue_list, actions = list(devices), {}, list(cue_list), list(actions)
    by_alias, running = {device["alias"]: device for device in devices}, []
    while True:
        while cue_list and clock() - started >= cue_list[0][0]:
            log(f"cue: {cue_list.pop(0)[1]}")
        while actions and clock() - started >= actions[0][0]:
            _, due_s, action, alias, text = actions.pop(0)
            output = out_dir / f"cue-{alias}-{action}.log"
            log(f"automated: {text}")
            running.append((lab.cue(by_alias[alias], action, output), due_s, text, output))
        running = [entry for entry in running if not finished(*entry)]
        for device in list(pending):
            destination = out_dir / f"{device['alias']}.jsonl"
            try:
                fetched = lab.fetch(device, run_id, destination)
            except subprocess.TimeoutExpired as stall:
                # devicectl copies stalled for minutes during ticket 136; the next cycle copies again.
                log(f"{device['alias']}: copying the results timed out after {stall.timeout:g} s; polling again")
                continue
            if fetched and outcome(records(destination))[0] != "incomplete":
                pending.remove(device)
        if not pending or clock() > deadline:
            break
        next_at = [cue_list[0][0]] if cue_list else []
        next_at += [actions[0][0]] if actions else []
        next_cue = min(next_at) + started - clock() if next_at else POLL_S
        sleep(max(1, min(POLL_S, next_cue)))
    for process, _, text, output in running:
        process.terminate()
        log(f"HUMAN NEEDED: {text} never finished before the run ended; see {output.name}")
    for device in devices:
        results[device["alias"]] = records(out_dir / f"{device['alias']}.jsonl")
    return results


def finished(process, due_s, text, output):
    """Reports a finished cue action; a failed one asks for a person to do it now."""
    code = process.poll()
    if code is None:
        return False
    if code == 0:
        log(f"done: {text}")
    else:
        log(f"HUMAN NEEDED: {text} now (due at {due_s} s); the automation exited {code}, see {output.name}\a")
    return True


def stale_builds(devices, commit, stamp):
    """The aliases whose app on disk was not built at `commit`; `stamp` gives the commit a phone's app was built
    at, `None` if unknown. `--no-build` would otherwise install an app from an older commit."""
    return [device["alias"] for device in devices if stamp(device) != commit]


def held_results(lab, devices, run_ids):
    """The aliases of the phones that already hold a results file for one of `run_ids`. An earlier attempt's
    `done` record stays on the phone until the new app writes its first line, so `wait` would read it."""
    with tempfile.TemporaryDirectory() as folder:
        scratch = Path(folder) / "held.jsonl"
        return [device["alias"] for device in devices
                if any(lab.fetch(device, run_id, scratch) for run_id in run_ids)]


def trace_failure(scenario, api, expect, rows, packets):
    """Why a phone's link trace breaks the scenario, or `None`: `link-phy` checks the central's PHY commands,
    `link-coc` counts CoC connection requests against the links the phone opened (its `rows`)."""
    if scenario == LINK_PHY:
        return link_trace.phy_failure(api, link_trace.commands(packets))
    opened = (last(rows, "bearer") or {}).get("opened")
    if opened is None:
        return "no bearer record"
    return link_trace.coc_failure(expect, opened, link_trace.coc_requests(packets))


def traced_summary(text, traces, passed):
    """The run summary `text` with the HCI trace lines before its result line, which counts them too."""
    lines = text.splitlines()[:-1]
    return "\n".join([*lines, *traces, f"result: {'pass' if passed else 'fail'}"])


def traced_devices(scenario, devices, hci_snoop, results=None):
    """The phones whose HCI trace a run checks; `link-phy` checks the Android central only."""
    android = [device for device in devices if hci_snoop and device["platform"] == "android"]
    if scenario != LINK_PHY or results is None:
        return android
    return [device for device in android
            if (first(results[device["alias"]], "link") or {}).get("role") == "central"]


def identify(lab, devices, run_id, profile):
    """The `whoami` step before a mesh line: launches every installed phone alone to record its NodeId into
    `build/lab/<run_id>/`; returns the NodeIds in device order."""
    aliases = [device["alias"] for device in devices]
    duration_s = DEFAULT_DURATIONS_S[WHOAMI]
    launches = plan(aliases, None, WHOAMI, profile, run_id, duration_s)
    out_dir = RESULTS / run_id
    out_dir.mkdir(parents=True)
    started = time.time()
    for device in devices:
        lab.launch(device, launches[device["alias"]])
    results = wait(lab, devices, run_id, out_dir, started + duration_s + DONE_GRACE_S, [], started)
    for device in devices:
        lab.stop(device)
    ids = node_ids(results)
    log(f"line: {' -> '.join(f'{alias} {ids[alias][:16]}' for alias in aliases)}")
    return [ids[alias] for alias in aliases]


def run(lab, devices, roles, scenario, profile, duration_s, run_id, build, mesh="open", hci_snoop=False,
        bearer=None, attended=False):
    """Runs one scenario on `devices`; returns whether every phone passed. With `hci_snoop` each Android phone's
    HCI trace is pulled after the run: `direct-message` searches it for the message body
    (`hci_trace.failure`), `link-phy` and `link-coc` check its commands and requests (`link_trace`)."""
    if problem := attended_problem(scenario, attended) or swift_problem(
            scenario, [device["platform"] for device in devices], roles):
        raise LabError(problem)
    devices = swift_receiver(scenario, devices)
    commit = require_worktree()
    aliases = [device["alias"] for device in devices]
    default_s = DEFAULT_DURATIONS_S[scenario]
    duration_s = default_s if duration_s is None else duration_s
    traced = traced_devices(scenario, devices, hci_snoop)
    if hci_snoop and (scenario not in TRACED or not traced):
        raise LabError(f"--hci-snoop needs one of {list(TRACED)} and at least one Android phone")
    apis = {device["alias"]: lab.api(device) for device in devices}
    expect = expected_bearer(apis.values()) if scenario == LINK_COC else None
    if problem := dropper_problem(scenario, [device["platform"] for device in devices]):
        raise LabError(problem)
    if problem := coc_problem(scenario, apis.values()):
        raise LabError(problem)
    # A mesh line learns its NodeIds after the install; this checks every other argument first.
    line = [f"{index:064x}" for index in range(len(aliases))] if scenario in NODE_LISTS else None
    launches = plan(aliases, roles, scenario, profile, run_id, duration_s, mesh, bearer=bearer, expect=expect,
                    line=line)
    out_dir = RESULTS / run_id
    whoami_id = f"{run_id}-whoami"
    if out_dir.exists() or (line and (RESULTS / whoami_id).exists()):
        raise LabError(f"{out_dir} or its whoami step exists; pick another --run-id")
    if held := held_results(lab, devices, [run_id, whoami_id]):
        raise LabError(f"{', '.join(held)} already hold results for {run_id}; pick another --run-id")
    for device in traced:
        require_snoop_mode(device["alias"], lab.snoop_mode(device))
    lab_clock.check(lab, devices)
    if build:
        lab.build(devices, commit)
    elif stale := stale_builds(devices, commit, lab.stamp):
        raise LabError(f"the apps for {', '.join(stale)} were not built at {commit[:12]}; run without --no-build")
    for device in devices:
        lab.install(device)
        lab.stop(device)
    if line:
        launches = plan(aliases, roles, scenario, profile, run_id, duration_s, mesh, bearer=bearer,
                        line=identify(lab, devices, whoami_id, profile))
    meta = {
        "run": run_id,
        "scenario": scenario,
        "profile": profile,
        "mesh": mesh,
        "duration_s": duration_s,
        "commit": commit,
        "date": datetime.datetime.now().astimezone().isoformat(timespec="seconds"),
        "method": method(scenario, aliases, profile, roles, run_id, build, mesh, hci_snoop,
                         None if duration_s == default_s else duration_s, bearer),
        "xcode": command(["xcodebuild", "-version"], quiet=True).stdout.splitlines()[0]
        if any(device["platform"] == "ios" for device in devices) else None,
        "devices": {
            device["alias"]: {"platform": device["platform"], **lab.describe(device),
                              "args": hidden_keys(launches[device["alias"]])}
            for device in devices
        },
    }
    out_dir.mkdir(parents=True)
    (out_dir / "run.json").write_text(json.dumps(meta, indent=2) + "\n")
    android = [device for device in devices if device["platform"] == "android"] if scenario == FLEET_SMOKE else []
    launched = {device["alias"]: lab.local_time(device) for device in android}
    started = time.time()
    for device in devices:
        lab.launch(device, launches[device["alias"]])
    results = wait(lab, devices, run_id, out_dir, started + duration_s + DONE_GRACE_S, cues(scenario, aliases),
                   started, cue_actions(scenario, devices))
    ended = time.time()
    for device in devices:
        lab.stop(device)
    text, passed = summary(results, expect_link=mesh != "mismatched")
    traces, delivered = delivery_check(scenario, results)
    failures, crashed = record_app_failures(lab, android, launched, out_dir, results)
    traces += failures
    passed &= delivered and not crashed
    traced = traced_devices(scenario, devices, hci_snoop, results)
    if hci_snoop and scenario == LINK_PHY and not traced:
        passed = False
        traces.append("  no Android phone was the central; nothing to trace")
    for device in traced:
        alias = device["alias"]
        bugreport = out_dir / f"{alias}-bugreport.zip"
        lab.bugreport(device, bugreport)
        taken_us = int(time.time() * 1_000_000)
        if scenario == PAIRED:
            search = hci_trace.search(bugreport, hci_trace.needle(run_id))
            failure = hci_trace.failure(profile, search)
        else:
            start_us = int((started - TRACE_SLACK_S) * 1_000_000)
            end_us = int((ended + TRACE_SLACK_S) * 1_000_000)
            packets, logs, mode, problem = link_trace.read(bugreport, start_us, end_us, taken_us,
                                                           lab.utc_offset(device))
            search = {"logs": logs, "bytes": sum(len(packet) for _, packet in packets), "mode": mode}
            failure = problem or (hci_trace.mode_problem(alias, mode) if not logs else None) or trace_failure(
                scenario, apis[alias], expect, results[alias], packets)
        bugreport.unlink()
        meta.setdefault("hci_snoop", {})[alias] = dict(search, failure=failure)
        passed &= failure is None
        traces.append(f"  {alias:10} hci trace: {failure or 'as expected'} ({search['logs']} logs, {search['bytes']} B)")
    if traced:
        (out_dir / "run.json").write_text(json.dumps(meta, indent=2) + "\n")
    log(f"run {run_id} at {commit[:12]}; results in {out_dir.relative_to(ROOT)}")
    print(traced_summary(text, traces, passed))
    return passed


def record_app_failures(lab, devices, launched, out_dir, results):
    """Reads each Android phone's crashes and ANRs of the lab app since `launched` (alias to its clock's time) and
    appends them as an `app_failures` record to its results; returns a line per phone and whether any failed."""
    lines, crashed = [], False
    for device in devices:
        alias = device["alias"]
        found = app_failures(lab, device, launched[alias])
        results[alias].append(found)
        with (out_dir / f"{alias}.jsonl").open("a") as file:
            file.write(json.dumps(found) + "\n")
        failed = found["crashes"] + found["anrs"] > 0
        crashed |= failed
        lines.append(f"  {alias:10} app: {found['crashes']} crashes, {found['anrs']} ANRs" if failed else
                     f"  {alias:10} app: no crash or ANR")
    return lines, crashed


def grant_report(output):
    """Picks the lines worth printing from xcodebuild output: grant steps, errors and the failure summary."""
    report, summary = [], False
    for line in output.splitlines():
        text = line.strip()
        summary = (summary and bool(text)) or text == "Testing failed:"
        if summary or "LAB-GRANT" in text or "error:" in text or text.startswith("** TEST"):
            report.append(text[:300])
    return report


def grant(lab, device, app=None):
    """Runs the UI-test runner that accepts the Bluetooth alert by exact button label, for the Kotlin lab app or,
    with `app` `swift`, the Swift one. The permission stays with the app, so no runner is left installed."""
    if device["platform"] != "ios":
        raise LabError(f"{device['alias']} is not an iPhone")
    device = {**device, "app": app}
    xctestrun = lab.xctestrun(device)
    environment = dict(os.environ)
    if device.get("grant_attach"):
        # On some iOS releases XCUIApplication.launch() fails; the host launches the app and the runner attaches.
        environment["TEST_RUNNER_GRANT_ATTACH"] = "1"
        lab.stop(device)
        lab.launch(device, ["grant=1"])
        time.sleep(3)
    lab.remove_runners(device)
    result = command([*runner_command(xctestrun, device["udid"], "GrantBluetoothTests", app), "-allowProvisioningUpdates"],
                     timeout=600, check=False, environment=environment)
    lab.remove_runners(device)
    output = result.stdout + result.stderr
    for line in grant_report(output):
        print("  " + line)
    return result.returncode == 0 and "** TEST EXECUTE SUCCEEDED **" in output


def parser():
    root = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    subparsers = root.add_subparsers(dest="command", required=True)
    run = subparsers.add_parser("run", help="build, install, launch, wait and fetch one scenario")
    run.add_argument("--scenario", required=True, choices=SCENARIOS)
    run.add_argument("--devices", required=True, type=split_list,
                     help="lab aliases, comma-separated: one or more for crypto-bench, 2-8 in line order for whoami and"
                     " mesh-line-*, two for every other scenario")
    run.add_argument("--profile", default="unsecured", choices=PROFILES)
    run.add_argument("--roles", type=split_list, help="one role per phone (any, central, peripheral), comma-separated")
    run.add_argument("--duration", type=int,
                     help=f"seconds each phone runs ({DURATION_S.start}-{DURATION_S.stop - 1}); defaults per scenario"
                     f" ({', '.join(f'{name} {seconds}' for name, seconds in DEFAULT_DURATIONS_S.items())});"
                     " crypto-bench gives up after it")
    run.add_argument("--bearer", choices=BEARERS,
                     help="link scenarios only: gatt turns the L2CAP upgrade off (link-credit always runs on gatt)")
    keys = run.add_mutually_exclusive_group()
    keys.add_argument("--gated", dest="mesh", action="store_const", const="gated", default="open",
                      help="both phones get one random mesh key (secured profiles only)")
    keys.add_argument("--mismatched-keys", dest="mesh", action="store_const", const="mismatched",
                      help="each phone gets its own random mesh key; passes only if no phone links")
    run.add_argument("--hci-snoop", action="store_true",
                     help="check each Android phone's HCI snoop log after the run: the message body"
                     " (direct-message), the PHY commands (link-phy) or the CoC requests (link-coc)")
    run.add_argument("--attended", action="store_true",
                     help="a person is at the phones to follow printed cues (link-proximity needs one)")
    run.add_argument("--run-id", help="defaults to <scenario>-<date>-<time>")
    run.add_argument("--no-build", action="store_true", help="install the apps already built in this worktree at its commit")
    evidence = subparsers.add_parser("evidence", help="write a T9 record under docs/evidence/ from a run folder")
    evidence.add_argument("--run", required=True, type=Path, action="append",
                   help="build/lab/<run>; repeat it to cover several runs in one record")
    evidence.add_argument("--name", help="evidence folder name after the date; defaults to the run id of a single run")
    grant = subparsers.add_parser("grant", help="accept the iOS Bluetooth alert through the UI-test runner")
    grant.add_argument("--devices", required=True, type=split_list)
    grant.add_argument("--app", choices=("swift",),
                       help="grant the Swift lab app (swift-task-collection's receiver) instead of the Kotlin one")
    stop = subparsers.add_parser("stop", help="stop the lab apps")
    stop.add_argument("--devices", required=True, type=split_list)
    clock = subparsers.add_parser("clock", help="check each phone's clock against the host's and repair it")
    clock.add_argument("--devices", required=True, type=split_list)
    clock.add_argument("--no-repair", dest="repair", action="store_false",
                       help="only report; leave Wi-Fi and automatic time alone")
    return root


def main(argv=None):
    args = parser().parse_args(argv)
    try:
        if args.command == "evidence":
            folder = evidence(args.run, args.name, load_key(config_dir()), datetime.date.today().isoformat())
            print(folder.relative_to(ROOT))
            return 0
        lab = Lab(load_config(config_dir()))
        devices = resolve(lab.config, args.devices)
        if args.command == "run":
            run_id = args.run_id or default_run_id(args.scenario, datetime.datetime.now())
            passed = run(lab, devices, args.roles, args.scenario, args.profile, args.duration, run_id,
                         not args.no_build, args.mesh, args.hci_snoop, args.bearer, args.attended)
            return 0 if passed else 2
        if args.command == "grant":
            return 0 if all([grant(lab, device, args.app) for device in devices]) else 2
        if args.command == "clock":
            lab_clock.check(lab, devices, args.repair)
            return 0
        for device in devices:
            lab.stop(device)
        return 0
    except LabError as error:
        print(f"lab: {error}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())

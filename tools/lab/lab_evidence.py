"""Lab evidence: a T9 record under `docs/evidence/` from one or more run folders (Constitution T9)."""

import gzip
import json
import shutil

import bench_evidence
import lab_config
from lab_config import LabError, pseudonymize
from lab_plan import BENCH, LINK_SCENARIOS, MESH_LINES, NODE_LISTS
from lab_results import delivery_check, details, first, hop_latencies, identities, outcome, summary, timings

GZIP_ABOVE_BYTES = 64 * 1024


def latency_table(results):
    """Send-to-`Delivered` latency per hop count of a mesh line's unicasts, or nothing without one."""
    latencies = hop_latencies(results)
    if not latencies:
        return ""
    rows = "\n".join(f"| {hops} | {count} | {median} | {p95} |" for hops, (count, median, p95) in latencies.items())
    return f"""
Unicast send to `Delivered`, in ms on the sender's clock, over every phone:

| Hops | Delivered | Median | p95 |
|---|---|---|---|
{rows}
"""


def evidence(run_dirs, name, key, today):
    """Writes `docs/evidence/<date>-<name>/` from run folders: a README with every T9 field and the raw files."""
    if len(run_dirs) > 1 and not name:
        raise LabError("a record covering several runs needs --name")
    metas = [json.loads((run_dir / "run.json").read_text()) for run_dir in run_dirs]
    folder = lab_config.EVIDENCE / f"{today}-{name or metas[0]['run']}"
    if folder.exists():
        raise LabError(f"{folder} exists")
    runs, sections, rows, devices, pairs, passed = [], [], [], {}, [], True
    for run_dir, meta in zip(run_dirs, metas):
        raw = folder / "raw" / meta["run"]
        raw.mkdir(parents=True)
        results = {}
        for path in sorted(run_dir.glob("*.jsonl")):
            text = pseudonymize(key, path.read_text())
            results[path.stem] = [json.loads(line) for line in text.splitlines() if line.startswith("{")]
            data = text.encode()
            if len(data) > GZIP_ABOVE_BYTES:
                (raw / f"{path.name}.gz").write_bytes(gzip.compress(data, mtime=0))
            else:
                (raw / path.name).write_bytes(data)
        shutil.copyfile(run_dir / "run.json", raw / "run.json")
        runs.append(results)
        text, run_passed = summary(results, expect_link=meta.get("mesh", "open") != "mismatched")
        checks, delivered = delivery_check(meta["scenario"], results)
        if checks:
            text = "\n".join([*text.splitlines()[:-1], *checks, f"result: {'pass' if run_passed and delivered else 'fail'}"])
        run_passed &= delivered
        for alias, trace in meta.get("hci_snoop", {}).items():
            run_passed &= trace["failure"] is None
            text += f"\n  {alias:10} hci trace: {trace['failure'] or 'as expected'} ({trace['logs']} logs, {trace['bytes']} B)"
        passed &= run_passed
        devices.update(meta["devices"])
        pair = "-".join(sorted(device["platform"] for device in meta["devices"].values()))
        if pair not in pairs:
            pairs.append(pair)
        for alias, records_ in results.items():
            link = first(records_, "link")
            timing = timings(records_)
            cells = " | ".join("–" if value is None else str(value) for value in timing.values())
            rows.append(f"| `{meta['run']}` | `{alias}` | {link.get('role') if link else '–'} "
                        f"| {outcome(records_)[0]} | {cells} |")
        files = "\n".join(f"- [`raw/{meta['run']}/{path.name}`](raw/{meta['run']}/{path.name})"
                          for path in sorted(raw.iterdir()))
        args = "\n".join(f"- `{alias}`: `{' '.join(device['args'])}`" for alias, device in meta["devices"].items())
        ios = any(device["platform"] == "ios" for device in meta["devices"].values())
        xcode = f"; iOS apps built with {meta['xcode']}" if ios and meta.get("xcode") else ""
        bench = "" if meta["scenario"] != BENCH else f"""
Median / p95 in µs; the SE 2016 prior column is the median (handshakes: median / p95) of
[the prior run](../2026-11-se2016-bench/README.md), which timed prototype code, not MeshLink's.

{bench_evidence.table(results)}

On-device vectors:

{bench_evidence.vector_lines(results)}
"""
        link_details = "" if meta["scenario"] not in (*LINK_SCENARIOS, *NODE_LISTS) else "\nLink details:\n\n" + "\n".join(
            f"- `{alias}`: {details(meta['scenario'], records_) or 'none'}" for alias, records_ in results.items()) + "\n"
        # A fleet's phones are not in a line, so its `hops` are no hop counts.
        link_details += latency_table(results) if meta["scenario"] in MESH_LINES else ""
        sections.append(f"""### `{meta['run']}`

- **Date:** {meta['date']}
- **Commit:** `{meta['commit']}`
- **Method:** `{meta['method']}`{xcode}
- **Profile:** `{meta['profile']}`, {meta.get('mesh', 'open')} mesh, {meta['duration_s']} s per phone
{bench}{link_details}
Launch arguments:

{args}

```text
{text}
```

Raw results:

{files}
""")
    device_rows = "\n".join(f"| `{alias}` | {device['model']} | {device['os']} |" for alias, device in devices.items())
    id_rows = "\n".join(f"| `{alias}` | {', '.join(f'`{node_id}`' for node_id in ids)} | {'same' if len(ids) == 1 else 'changed'} |"
                         for alias, ids in identities(runs).items())
    run_rows = "\n".join(rows)
    commits = ", ".join(sorted({f"`{meta['commit']}`" for meta in metas}))
    scenarios = ", ".join(f"`{scenario}`" for scenario in dict.fromkeys(meta["scenario"] for meta in metas))
    readme = f"""# Lab record `{name or metas[0]['run']}`: {scenarios}

- **Date:** {metas[0]['date']}
- **Commit:** {commits}
- **Platform pairs:** {' and '.join(pairs)}
- **Runs:** {len(metas)}
- **Result:** {'pass' if passed else 'fail'}

Observed on real phones by the lab apps in `labapp/`. Bluetooth addresses are keyed pseudonyms that keep
the 2 address-type bits; the key stays on the lab Mac.

## Devices

| Alias | Model | OS |
|---|---|---|
{device_rows}

## Runs

Times are in ms, each on the phone's own monotonic clock: connect is app start to first link, send to
`Sent` and send to `Read` are on the sender (send to `Read` is the round trip to the peer's read receipt),
link to received is on the receiver and includes the peer's own link and send. The phones' clocks are not
synchronized, so one-way latency is not measured.

| Run | Phone | Role | Result | Connect | Send to `Sent` | Send to `Read` | Link to received |
|---|---|---|---|---|---|---|---|
{run_rows}

## Identity across relaunches

Each run relaunches the apps. A phone's NodeId is the one its partner recorded on linking, or in a mesh line
the one it recorded for itself.

| Phone | NodeIds seen | Across runs |
|---|---|---|
{id_rows}

## Run details

{chr(10).join(sections)}"""
    (folder / "README.md").write_text(readme)
    return folder

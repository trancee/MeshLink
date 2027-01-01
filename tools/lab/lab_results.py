"""Lab results: the JSON Lines records a phone writes, its outcome, and the numbers a record reports."""

import json
import math
import re

from lab_config import ANDROID_PACKAGE, LabError
from lab_plan import (FLEET_SMOKE, INBOX_FULL, LINK_COC, LINK_COC_INTERRUPT, LINK_CREDIT, LINK_FRAGMENT_BREAK,
                      LINK_FRAGMENTS, LINK_PHY, LINK_PROXIMITY, LINK_REKEY, LINK_ROTATION, LINK_STOP, MESH_LINE_CHURN,
                      MESH_LINE_STORE, MESH_LINES, SWIFT_TASK_COLLECTION)

# The record whose fields sum up a link scenario on one phone; the last one written counts.
DETAIL_EVENTS = {
    LINK_ROTATION: "counts",
    LINK_FRAGMENTS: "bearer",
    LINK_COC: "bearer",
    LINK_PHY: "phy",
    LINK_CREDIT: "credits",
    LINK_PROXIMITY: "phases",
    LINK_FRAGMENT_BREAK: "fragment_break",
}
DELIVERED = ("Delivered", "Read")
# The messages of an `inbox-full` fill: 64 fillers and the probe (InboxRules.MESSAGES in the lab app).
INBOX_MESSAGES = 65
# The `dropbox` tags of an app's crashes and ANRs, by the field a fleet phone's `app_failures` record counts them in.
APP_FAILURE_TAGS = {"crashes": "data_app_crash", "anrs": "data_app_anr"}
DROPBOX_ENTRY = re.compile(r"^(\d{4}-\d\d-\d\d \d\d:\d\d:\d\d) \S+ \(", re.MULTILINE)


def records(path):
    out = []
    if not path.exists():
        return out
    for line in path.read_text().splitlines():
        line = line.strip()
        if line.startswith("{"):
            try:
                out.append(json.loads(line))
            except json.JSONDecodeError:
                out.append({"event": "unparsable", "line": line})
    return out


def outcome(rows):
    """`pass`, `fail` or `incomplete` (no `done` record) and the failures the phone reported."""
    done = [row for row in rows if row.get("event") == "done"]
    if not done:
        return "incomplete", ["no done record"]
    return done[-1].get("result", "fail"), list(done[-1].get("failures", []))


def summary(results, expect_link=True):
    """One line per phone plus the overall result; `results` maps alias to its records. With mismatched mesh
    keys (`expect_link` false) a phone passes when it reports `done` without ever linking."""
    lines, passed = [], True
    for alias, rows in results.items():
        result, failures = outcome(rows)
        link = next((row for row in rows if row.get("event") == "link"), None)
        if not expect_link and result != "incomplete":
            result, failures = ("linked", ["linked despite mismatched mesh keys"]) if link else ("no link", [])
        passed &= result in ("pass", "no link")
        role = f" role={link['role']}" if link and link.get("role") else ""
        lines.append(f"  {alias:10} {result:10}{role} {'; '.join(failures)}".rstrip())
    lines.append(f"result: {'pass' if passed else 'fail'}")
    return "\n".join(lines), passed


def first(rows, event, **fields):
    return next((row for row in rows if row.get("event") == event
                 and all(row.get(key) == value for key, value in fields.items())), None)


def last(rows, event):
    return next((row for row in reversed(rows) if row.get("event") == event), None)


def timings(rows):
    """Connect, send-to-Sent, send-to-Read and link-to-received times in ms, each on this phone's own clock."""
    def between(start, end):
        return end["t_ms"] - start["t_ms"] if start and end else None
    link = first(rows, "link")
    return {
        "connect_ms": between(first(rows, "start"), link),
        "send_to_sent_ms": between(first(rows, "send"), first(rows, "status", status="Sent")),
        "send_to_read_ms": between(first(rows, "send"), first(rows, "status", status="Read")),
        "link_to_received_ms": between(link, first(rows, "received")),
    }


def identities(runs):
    """Maps each phone to its NodeIds in run order: the one a mesh-line phone recorded for itself, else the one
    its partner of a two-phone run recorded on linking."""
    ids = {}
    for results in runs:
        partners = dict(zip(results, reversed(list(results)))) if len(results) == 2 else {}
        for alias, rows in results.items():
            own = first(rows, "line")
            link = first(results[partners[alias]], "link") if alias in partners else None
            node_id = own["node_id"] if own else link["peer_node"] if link else None
            seen = ids.setdefault(alias, [])
            if node_id and node_id not in seen:
                seen.append(node_id)
    return ids


def node_ids(results):
    """Each phone's full NodeId from its `whoami` record, by alias; fails if a phone recorded none."""
    ids = {alias: (last(rows, "whoami") or {}).get("node_id") for alias, rows in results.items()}
    if missing := [alias for alias, node_id in ids.items() if not node_id]:
        raise LabError(f"no NodeId from {missing}; see their whoami results")
    return ids


def percentile(values, fraction):
    """The nearest-rank percentile of `values`."""
    ordered = sorted(values)
    return ordered[max(0, math.ceil(len(ordered) * fraction) - 1)] if ordered else None


def hop_latencies(results):
    """Send-to-`Delivered` ms of the unicasts of every phone by hop count: count, median and p95."""
    latencies = {}
    for rows in results.values():
        for row in rows:
            if row.get("event") == "status" and row.get("status") in DELIVERED and "hops" in row:
                latencies.setdefault(row["hops"], []).append(row["latency_ms"])
    return {hops: (len(values), percentile(values, 0.5), percentile(values, 0.95))
            for hops, values in sorted(latencies.items())}


def throughput(rows):
    """Bytes per second this phone's delivered messages took from the first send to the last delivery, or
    `None` without one; receipts make it a lower bound."""
    sent = first(rows, "send")
    delivered = [row for row in rows if row.get("event") == "status" and row.get("status") in DELIVERED]
    if not sent or not delivered:
        return None
    elapsed_ms = max(row["t_ms"] for row in delivered) - sent["t_ms"]
    return round(sum(row.get("bytes", 0) for row in delivered) * 1000 / max(elapsed_ms, 1))


def rekey_times(rows):
    """The seconds since launch at which this phone's link `REKEY` counts rose."""
    times, previous = [], 0
    for row in rows:
        if row.get("event") == "rekey":
            total = row.get("sent", 0) + row.get("received", 0)
            if total > previous:
                times.append(round(row["t_ms"] / 1000))
            previous = total
    return times


def dropbox_entries(output, package, since):
    """How many entries of `dumpsys dropbox --print <tag>` output name `package` as their process and were
    written at or after `since`, a `YYYY-MM-DD HH:MM:SS` time on the phone's clock."""
    starts = list(DROPBOX_ENTRY.finditer(output))
    bodies = [output[start.end():end.start() if end else len(output)]
              for start, end in zip(starts, [*starts[1:], None])]
    return sum(1 for start, body in zip(starts, bodies)
               if start.group(1) >= since and re.search(rf"^Process: {re.escape(package)}$", body, re.MULTILINE))


def app_failures(lab, device, since):
    """The lab app's crashes and ANRs on an Android `device` since `since` (its clock), as an `app_failures`
    record; `lab.dropbox` returns `dumpsys dropbox --print` output for one tag (several tags must all match)."""
    return {"event": "app_failures", **{field: dropbox_entries(lab.dropbox(device, tag), ANDROID_PACKAGE, since)
                                        for field, tag in APP_FAILURE_TAGS.items()}}


def details(scenario, rows):
    """The numbers of a link scenario on one phone, as `key=value` text; empty for other scenarios."""
    fields = {}
    if scenario in DETAIL_EVENTS and (row := last(rows, DETAIL_EVENTS[scenario])):
        fields.update((key, value) for key, value in row.items() if key not in ("t_ms", "event", "role"))
    if scenario == LINK_FRAGMENTS:
        fields["busy"] = (last(rows, "busy") or {}).get("count")
        fields["throughput_bps"] = throughput(rows)
    if scenario == LINK_REKEY:
        fields["rekeys_at_s"] = rekey_times(rows)
    if scenario == LINK_PROXIMITY and (left := last(rows, "peer_left")):
        fields["peer_left_after_ms"] = left.get("after_ms")
    if scenario == LINK_STOP:
        fields.update(stop_details(rows))
    if scenario == LINK_COC_INTERRUPT:
        fields.update(interrupt_details(rows))
    if scenario == INBOX_FULL:
        fields.update(inbox_details(rows))
    if scenario == SWIFT_TASK_COLLECTION:
        fields.update(task_details(rows))
    if scenario in MESH_LINES:
        line = first(rows, "line") or {}
        fields["position"] = line.get("position")
        fields["sent"] = sum(1 for row in rows if row.get("event") in ("send", "broadcast"))
        fields["received"] = sum(1 for row in rows if row.get("event") == "received")
        refusals = sorted((row for row in rows if row.get("event") == "refusal"), key=lambda row: row.get("position"))
        if refusals:
            fields["refused"] = ",".join(f"{row.get('position')}:{row.get('count')}/{row.get('slowest_ms')}ms"
                                         for row in refusals)
    if scenario == FLEET_SMOKE:
        fields.update(fleet_details(rows))
    if scenario in (MESH_LINE_CHURN, MESH_LINE_STORE):
        relinks = [row for row in rows if row.get("event") in ("drop", "outage")]
        if relinks:
            fields["relinked_after_ms"] = [row.get("relinked_after_ms") for row in relinks]
    return " ".join(f"{key}={value}" for key, value in fields.items())


def swift_app(rows):
    """Whether these records come from the Swift lab app, whose `start` record says so."""
    return (first(rows, "start") or {}).get("app") == "swift"


def delivery_check(scenario, results):
    """The `swift-task-collection` check across both phones: every message the sender saw Delivered or Read reached
    the Swift app intact. Returns the summary lines and whether it passed; nothing for other scenarios."""
    if scenario != SWIFT_TASK_COLLECTION:
        return [], True
    receivers = [alias for alias, rows in results.items() if swift_app(rows)]
    if not receivers:
        return ["  no Swift receiver records"], False
    receiver = receivers[0]
    taken = {row.get("seq") for row in results[receiver] if row.get("event") == "received" and row.get("intact")}
    delivered = {row.get("seq") for alias, rows in results.items() if alias != receiver for row in rows
                 if row.get("event") == "status" and row.get("status") in DELIVERED}
    lost = sorted(delivered - taken)
    if lost:
        return [f"  {receiver:10} messages {lost} were Delivered but never reached the app"], False
    return [], True


def task_details(rows):
    """A `swift-task-collection` phone's numbers: the receiver's dismissals while messages arrived, takes
    cancelled by a dismissal, task cycles, streams that ended while their task ran and messages taken; or the
    sender's sent and delivered messages."""
    if not swift_app(rows):
        return {"sent": sum(1 for row in rows if row.get("event") == "send"),
                "delivered": sum(1 for row in rows if row.get("event") == "status" and row.get("status") in DELIVERED)}
    check = last(rows, "task_check") or {}
    ends = [row for row in rows if row.get("event") == "task_end"]
    return {"dismissals": check.get("dismissals"), "cancelled_takes": check.get("cancelled_takes"),
            "cycles": len(ends), "early_ends": sum(1 for row in ends if not row.get("cancelled")),
            "received": sum(1 for row in rows if row.get("event") == "received")}


def stop_details(rows):
    """A `link-stop` stopper's cycles: how many, how many cancelled, its slowest stop and relink, and the stops
    that never reached Stopped; nothing for the phone that stays."""
    cycles = [row for row in rows if row.get("event") == "stop_cycle"]
    if not cycles:
        return {}
    stops = [row["stop_ms"] for row in cycles if row.get("stop_ms") is not None]
    relinks = [row["relinked_after_ms"] for row in cycles if row.get("relinked_after_ms") is not None]
    return {"cycles": len(cycles), "cancelled": sum(1 for row in cycles if row.get("cancelled")),
            "slowest_stop_ms": max(stops, default=None), "slowest_relink_ms": max(relinks, default=None),
            "never_stopped": len(cycles) - len(stops)}


def inbox_details(rows):
    """An `inbox-full` phone's cycles: the sender's warm-up, delivered messages and slowest early and late cycle,
    or the receiver's refusals and wait after the first refusal per drain, and the messages it took."""
    fills = [row for row in rows if row.get("event") == "fill_cycle"]
    drains = [row for row in rows if row.get("event") == "drain_cycle"]
    if fills:
        def slowest(early):
            times = [row.get("slowest_ms") for row in fills if row.get("early") == early]
            return max((time for time in times if time is not None), default=None)
        return {"warm_up": (last(rows, "warm_up") or {}).get("status"), "fills": len(fills),
                "delivered": f"{sum(row.get('delivered', 0) for row in fills)}/{INBOX_MESSAGES * len(fills)}",
                "slowest_early_ms": slowest(True), "slowest_late_ms": slowest(False)}
    if drains:
        return {"drains": len(drains), "refusals": [row.get("refusals") for row in drains],
                "waited_ms": [row.get("waited_ms") for row in drains], "taken": sum(row.get("taken", 0) for row in drains)}
    return {}


def interrupt_details(rows):
    """A `link-coc-interrupt` phone's cycles, if it interrupted: how many dropped and stopped, how many hit the
    upgrade before its channel opened, the slowest clear and relink; and the channels it held at the check."""
    cycles = [row for row in rows if row.get("event") == "interrupt_cycle"]
    fields = {}
    if cycles:
        clears = [row["cleared_ms"] for row in cycles if row.get("cleared_ms") is not None]
        relinks = [row["relinked_after_ms"] for row in cycles if row.get("relinked_after_ms") is not None]
        fields = {"cycles": len(cycles), "drops": sum(1 for row in cycles if row.get("interruption") == "drop"),
                  "before_channel": sum(1 for row in cycles if row.get("open_at_interrupt") == 0),
                  "slowest_clear_ms": max(clears, default=None), "slowest_relink_ms": max(relinks, default=None)}
    if check := last(rows, "channels_check"):
        fields["channels"] = f"{check.get('open')}/{check.get('published')}"
    return fields


def fleet_details(rows):
    """A fleet phone's position, traffic, crashes and ANRs, diagnostic codes and most links at once."""
    failures = last(rows, "app_failures") or {}
    return {
        "position": (first(rows, "fleet") or {}).get("position"),
        "sent": sum(1 for row in rows if row.get("event") in ("send", "broadcast")),
        "delivered": sum(1 for row in rows if row.get("event") == "status" and row.get("status") in DELIVERED),
        "received": sum(1 for row in rows if row.get("event") == "received"),
        "crashes": failures.get("crashes"),
        "anrs": failures.get("anrs"),
        "codes": ",".join(sorted({row["code"] for row in rows if row.get("event") == "diagnostic"})) or None,
        "most_links": (last(rows, "fleet_links") or {}).get("most_links"),
    }

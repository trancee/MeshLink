"""Lab results: the JSON Lines records a phone writes, its outcome, and the numbers a record reports."""

import json

from lab_plan import LINK_COC, LINK_CREDIT, LINK_FRAGMENTS, LINK_PHY, LINK_PROXIMITY, LINK_REKEY, LINK_ROTATION

# The record whose fields sum up a link scenario on one phone; the last one written counts.
DETAIL_EVENTS = {
    LINK_ROTATION: "counts",
    LINK_FRAGMENTS: "bearer",
    LINK_COC: "bearer",
    LINK_PHY: "phy",
    LINK_CREDIT: "credits",
    LINK_PROXIMITY: "phases",
}
DELIVERED = ("Delivered", "Read")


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
        role = f" role={link.get('role')}" if link else ""
        lines.append(f"  {alias:10} {result:10}{role} {'; '.join(failures)}".rstrip())
    lines.append(f"result: {'pass' if passed else 'fail'}")
    return "\n".join(lines), passed


def first(rows, event, **fields):
    return next((row for row in rows if row.get("event") == event
                 and all(row.get(key) == value for key, value in fields.items())), None)


def last(rows, event):
    return next((row for row in reversed(rows) if row.get("event") == event), None)


def timings(rows):
    """Connect, send-to-Sent and link-to-received times in ms, each on this phone's own clock."""
    def between(start, end):
        return end["t_ms"] - start["t_ms"] if start and end else None
    link = first(rows, "link")
    return {
        "connect_ms": between(first(rows, "start"), link),
        "send_to_sent_ms": between(first(rows, "send"), first(rows, "status", status="Sent")),
        "link_to_received_ms": between(link, first(rows, "received")),
    }


def identities(runs):
    """Maps each phone to the NodeIds its partner recorded for it, in run order; `runs` hold two phones each."""
    ids = {}
    for results in runs:
        for alias, partner in zip(results, reversed(list(results))):
            link = first(results[partner], "link")
            seen = ids.setdefault(alias, [])
            if link and link["peer_node"] not in seen:
                seen.append(link["peer_node"])
    return ids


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
    return " ".join(f"{key}={value}" for key, value in fields.items())

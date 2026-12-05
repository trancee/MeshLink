"""The `crypto-bench` part of a T9 evidence record: the timing table and each phone's vector result."""

# Median µs of the prior SE 2016 run (docs/evidence/2026-11-se2016-bench), which timed prototype code;
# the handshake rows are median / p95.
SE2016_PRIOR = {
    "x25519-keypair": "42.92", "x25519-scalarmult": "114.04", "ed25519-sign": "45.63", "ed25519-verify": "139.69",
    "chacha20poly1305-seal-244": "1.83", "chacha20poly1305-seal-2048": "8.13", "sha256-2048": "12.50",
    "hkdf-sha256": "6.17", "mlkem768-keypair": "45.23", "mlkem768-encapsulate": "44.06",
    "mlkem768-decapsulate": "50.42", "xwing-keypair": "86.79", "xwing-encapsulate": "210.69",
    "xwing-decapsulate": "250.08", "xxhfs initiator": "790 / 900", "xxhfs responder": "729 / 811",
}


def micros(nanos):
    return f"{nanos / 1000:.1f}"


def row_name(row):
    """The table label and prior key of a `bench` or `handshake` record, or `None` for other records."""
    if row.get("event") == "bench":
        return f"`{row['operation']}`", row["operation"]
    if row.get("event") == "handshake":
        return f"`{row['pattern']}` {row['side']}", f"{row['pattern']} {row['side']}"
    return None


def table(results):
    """A Markdown table of every phone's median / p95 in µs, beside the prior SE 2016 median."""
    columns, rows = list(results), {}
    for alias, records in results.items():
        for row in records:
            named = row_name(row)
            if named:
                name, prior = named
                rows.setdefault(name, {"prior": SE2016_PRIOR.get(prior, "–")})[alias] = (
                    f"{micros(row['median_ns'])} / {micros(row['p95_ns'])}")
    lines = ["| Operation | " + " | ".join(f"`{alias}`" for alias in columns) + " | SE 2016 prior |",
             "|---" * (len(columns) + 2) + "|"]
    for name, cells in rows.items():
        lines.append(f"| {name} | " + " | ".join(cells.get(alias, "–") for alias in columns) + f" | {cells['prior']} |")
    return "\n".join(lines)


def vector_lines(results):
    """One line per phone: the on-device vector result and its file reports."""
    lines = []
    for alias, records in results.items():
        row = next((row for row in records if row.get("event") == "vectors"), None)
        if row is None:
            lines.append(f"- `{alias}`: missing (no vectors record)")
        else:
            lines.append(f"- `{alias}`: {row['result']} ({'; '.join(row.get('files') or [row.get('message', '')])})")
    return "\n".join(lines)

# The end-to-end session cache is a fixed 64

Status: done
Type: AFK

## Behavior

ADR 0002 sized the session cache per preset, but no preset sets one and `Sessions.CAPACITY` (64) carried a stale "until ticket 53" comment; the spec named no limit (SPEC_AUDIT 3.5). `e2e-session-cache` = 64 entries is now a spec limit, fixed in every preset.

## Spec and ADR references

- [ADR 0002](../../../docs/adr/0002-noise-suites-and-handshake-patterns.md) amendment 2026-12-02; spec [end-to-end.md](../../../docs/spec/end-to-end.md#sessions).

## Acceptance criteria

- [x] `limits.json` has `e2e-session-cache`; `end-to-end.md` table matches; `Sessions.kt` comment names the limit.

## Proof commands

- `python3 tools/spec/check_spec.py`

## Docs to update

ADR 0002, `docs/spec/end-to-end.md`, `docs/spec/data/limits.json`.

## Devices needed

None.

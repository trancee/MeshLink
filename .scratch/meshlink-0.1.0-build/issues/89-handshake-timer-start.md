# The handshake timer runs from bearer open

Status: done
Type: AFK

## Behavior

"Handshake limits" said `handshake-timeout` runs from the first message; "Unsecured link" and `Links.kt` start it when the bearer opens (SPEC_AUDIT 3.3). The spec now says bearer open everywhere. Docs only; code unchanged.

## Spec and ADR references

- [D-20](../../../docs/spec/decisions.md); spec [link.md](../../../docs/spec/link.md).

## Acceptance criteria

- [x] "Handshake limits" matches `Links.serve` (timer launched when the link is served).

## Proof commands

- `python3 tools/spec/check_spec.py`

## Docs to update

`docs/spec/link.md`.

## Devices needed

None.

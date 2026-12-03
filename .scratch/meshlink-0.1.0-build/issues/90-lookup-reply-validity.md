# A requester takes the first valid lookup reply

Status: done
Type: AFK

## Behavior

"Certificate lookup" said the requester opens the first reply and drops later ones, leaving open whether an invalid first reply ends the wait; relays pass one reply per salt and can't tell a forged one (SPEC_AUDIT 3.4). The spec now says first valid reply (as `Lookups.kt` does) and documents the forged-reply trade-off and its mitigation: each retry floods with a new salt. Docs only.

## Spec and ADR references

- ADR 0018 amendment; [D-37](../../../docs/spec/decisions.md); spec [routing.md](../../../docs/spec/routing.md#certificate-lookup).

## Acceptance criteria

- [x] "Certificate lookup" states first valid reply and the relay trade-off.

## Proof commands

- `python3 tools/spec/check_spec.py`

## Docs to update

`docs/spec/routing.md`.

## Devices needed

None.

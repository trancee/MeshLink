# A spec rule or limit value is stated in one section

Status: needs-triage
Type: HITL

## Behavior

Constitution O9 and ADR 0006 (amendment 2026-12-03): a normative rule or limit value is defined in one spec section; every other section names and links it. The spec audit found two sections disagreeing twice: a certificate lapsing at `not_after` against `not_after + 30 s` (D-46, ticket 87), and `handshake-timeout` starting at the first message against at bearer open (D-20, ticket 89). `limits.json` already checks each limit's table row against its registry entry, but not prose that repeats the value. Add a `check_spec` rule that fails when spec prose states a registered limit's value next to its name outside the limit's defining section, or another check the triage finds sound. A check that only matches names is not enough; the audit's cases repeated the rule in words.

## Spec and ADR references

- ADR 0006 decision 3 and amendment 2026-12-03; Constitution O9; `tools/spec/check_spec.py` (`check_tables`).

## Acceptance criteria

- [ ] Owner decision on what the check can detect without false positives.
- [ ] The check fails on a reintroduced copy of the ticket 87 and 89 conflicts (test in `tools/spec`).
- [ ] `python3 tools/spec/check_spec.py` passes on `main`.

## Proof commands

- `python3 tools/spec/gen_vectors.py && python3 tools/spec/check_spec.py`

## Docs to update

ADR 0006 (name the check); PR template comment drops O9 once the check covers it.

## Devices needed

None.

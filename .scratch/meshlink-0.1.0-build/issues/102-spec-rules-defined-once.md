# A spec rule or limit value is stated in one section

Status: done
Type: HITL

## Behavior

Constitution O9 and ADR 0006 (amendment 2026-12-03): a normative rule or limit value is defined in one spec section; every other section names and links it. The spec audit found two sections disagreeing twice: a certificate lapsing at `not_after` against `not_after + 30 s` (D-46, ticket 87), and `handshake-timeout` starting at the first message against at bearer open (D-20, ticket 89). `limits.json` already checks each limit's table row against its registry entry, but not prose that repeats the value. Add a `check_spec` rule that fails when spec prose states a registered limit's value next to its name outside the limit's defining section, or another check the triage finds sound. A check that only matches names is not enough; the audit's cases repeated the rule in words.

## Spec and ADR references

- ADR 0006 decision 3 and amendment 2026-12-03; Constitution O9; `tools/spec/check_spec.py` (`check_tables`).

## Acceptance criteria

- [x] Owner decision on what the check can detect without false positives (A, below).
- [x] ~~The check fails on a reintroduced copy of the ticket 87 and 89 conflicts~~ replaced by the owner's decision: the check fails on a limit named with its value outside its defining section, such as the `not_after + 30 s` beside `clock-skew` it found in `identity.md` (`tools/spec/tests/test_one_definition.py`).
- [x] `python3 tools/spec/check_spec.py` passes on `main`.

## Evidence

Prototype scan (session file `proto-102/scan.py`) over the spec without the decision log: a limit named with its value outside its defining section, 1 line (`identity.md:86`); a value without its name, 55 lines (many limits share `30 s` or `5 s`); the decision log alone, 11 lines of recorded rationale. The audit's cases 87 and 89 restated rules in words with no value, and `not_after` appears 14 times outside `identity.md`, nearly all as references, so a term check can't tell a restatement from a reference.

## Owner decision (2026-12-04)

A of three (A name+value check with the decision log exempt; B plus curated forbidden phrasings per rule; C no gate). Rule wording stays an audit rule in the PR template.

## Proof commands

- `python3 tools/spec/gen_vectors.py && python3 tools/spec/check_spec.py`

## Docs to update

ADR 0006 (name the check); PR template comment drops O9 once the check covers it.

## Devices needed

None.

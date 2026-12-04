<!-- markdownlint-disable-file MD041 -->
<!-- Title: a Conventional Commit, e.g. "feat: send a direct message". It becomes the squash commit on main. -->

## Ticket

<!-- Link to .scratch/…/issues/NN-slug.md, or "none" with the reason. -->

## Proof

<!-- Exact commands run and their results. CI is the authoritative gate (E7). -->

## Docs

<!-- Docs, examples and compatibility artifacts changed (O1/O2, G4), or why none needed to change. -->

## Constitution Check (G5)

<!-- One line per group: "ok", "n/a" or the approved amendment. -->
<!-- Audit rules without a gate yet (5.1.0), check each the change touches: S10 authenticate before disclosure, S11 cap peer-supplied values, S12 wipe secrets, Q13 match async completions, Q14 abortable blocking I/O, Q15 bounded queues, C11 type placements, C12 platform adapter guards, O9 one definition per rule (gated: forward ticket references by `checkTicketReferences`, restated limit values by `check_spec.py`; rule wording is not). -->

- S security and trust:
- Q quality:
- T tests:
- C public and platform contracts:
- P performance:
- D design:
- O documentation and completeness:
- E dependencies and tooling:
- G merge and release:

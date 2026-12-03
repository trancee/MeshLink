# DensityTest low link budget is not always used

Status: needs-triage
Type: AFK

## Behavior

`DensityTest.eachNodeFollowsTheDensityItHearsWithItsScanScheduleAndLinkBudget` (`meshlink-testing`) failed once with "the low budget is never used" during a full parallel `./gradlew check koverVerify dokkaGenerate --continue` on 2026-12-03 (branch `fix/wipe-remaining-secrets`, ticket 108). It passed in two isolated runs of the test and two runs of the whole `:meshlink-testing:testAndroidHostTest` suite, with and without that branch's changes.

The test runs in virtual time on `SeededRandom(1)` air. Its `unsecured` nodes are created by `MeshLink.create` with the real sodium provider, so their identities and message ids are random on each run. Which nodes settle on `LOW_LINKS` links can then vary; the assertion needs at least one node at exactly the low budget in a low stage.

## Questions

- Is the failure caused by random node identities (seed the node keys through the test platform), or by an ordering effect under load?
- Should the assertion hold for every random outcome, or should the test pin the identities?

## Acceptance criteria

- [ ] The cause is named with evidence (a seed or identity set that reproduces the failure).
- [ ] The test is deterministic, or its assertion holds for every outcome the rule allows.

## Proof commands

- `./gradlew :meshlink-testing:testAndroidHostTest --tests '*DensityTest*'`, looped until the failure reproduces.

## Devices needed

None.

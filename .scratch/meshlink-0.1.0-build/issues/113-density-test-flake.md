# DensityTest low link budget is not always used

Status: done
Type: AFK

## Behavior

`DensityTest.eachNodeFollowsTheDensityItHearsWithItsScanScheduleAndLinkBudget` (`meshlink-testing`) failed once with "the low budget is never used" during a full parallel `./gradlew check koverVerify dokkaGenerate --continue` on 2026-12-03 (branch `fix/wipe-remaining-secrets`, ticket 108), and again on PR #190's iOS simulator job.

## Cause

Node identities were the only nondeterminism: `VirtualPlatform` stored identities from the real sodium `ed25519KeyPair()`, while `air(SEED)` seeded only latency and peer choice. With identity seeds drawn from `SeededRandom(seed)`, 22 of 120 seeds failed, seed 1 among them, and a fixed identity seed gave the same result in 20 of 20 runs.

In every 8-node low stage, failing and passing seeds alike settle with every node at 5 links (d − 1). That is ADR 0008's steady state: a node dials only below d − 1, keeping the last slot for a newcomer, and accepts while below d. Passing seeds reached 6 only while the mesh formed, so "the low budget is used" asserted a transient. The product rule was correct.

## Resolution (owner decisions)

- **Q2 A:** `VirtualAir` gets an `identities` stream, apart from its latency stream, and `VirtualPlatform`'s `SeededIdentityStore` draws each new identity's seed from it. Every `VirtualAir` test, and `VirtualMesh`, now creates the same identities on every run (ADR 0017 T8). Seed-driven helpers (`air(seed)`, `ChatMesh`, `SeededMesh`, `SecuredLine`) derive the stream from their seed. Two findings: `NoNewKeyPairs` now refuses the seeded overload too, and `DirectMessageTest`'s second, unrelated mesh gets its own seed, since two airs with equal streams create equal identities.
- **Q1 A:** `aNodeOfAFullMeshUnderTheLowBudgetAcceptsANewcomerAsItsSixthLink` proves the low budget of 6: a six-node full mesh settles at 5 links each, and the node a seventh node dials accepts it as its sixth link. The staged test drops the transient assertion and keeps its budget ceiling, scan off time and refusal caps checks. Capping acceptance at d − 1 turns the new test red (expected 6, was 5).

## Acceptance criteria

- [x] The cause is named with evidence (a seed or identity set that reproduces the failure).
- [x] The test is deterministic, or its assertion holds for every outcome the rule allows.

## Proof commands

- `./gradlew :meshlink-testing:testAndroidHostTest --tests '*DensityTest*' --tests '*VirtualAirTest*'`
- `./gradlew :meshlink-testing:testAndroidHostTest`

## Devices needed

None.

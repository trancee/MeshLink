# A session that loses a crossing keeps opening the peer's frames

Status: done
Type: AFK

## Behavior

Found in ticket 62 (block `r62d` fragments, `Classical`, `--bearer gatt`, at 1af43171): 5 of the first 11 `link-fragments` runs failed. The central got the peripheral's messages late, out of order (0, 3, 4, 1, 2) or not within 240 s. The central's own messages reached the peripheral at once. BUSY count was 0.

A deterministic VirtualMesh loop (two nodes, `Classical`, both sending at t=0) showed that the link layer reassembled every frame on time and the router admitted it, but `SecuredEnd.deliver` returned false until the peripheral's second retry, at about 15 s. Cause: both nodes sent first messages at once, so two sessions opened. The peripheral answered the central's first message and sealed its messages with that session. Both nodes then kept the session the lower NodeId initiated. The central had sealed nothing in the losing session but its first message, so `Sessions` dropped it at once, and the peripheral's frames in it could not be opened. The spec said the same ("drop the other once its outstanding frames are answered").

Fix (owner decision A, 2026-12-09, D-74): a session that loses a crossing to another initiator's session keeps opening the peer's frames until `message-lifetime-max` plus `clock-skew` after the crossing (3,630 s), or longer while its own frames wait for receipts, unless the session cache evicts it. A later session of the same initiator still replaces the earlier one at once.

## Acceptance criteria

- [x] `SessionsTest.aCrossedOutSessionKeepsOpeningThePeersFramesForTheLongestMessageLifetime`: the losing session still owns its tags at the last second and not one second later. Red before the fix (`expected same: Conversation was not: null`).
- [x] Scenario "Messages sealed in the session that loses a crossing still open" (`secured-sessions.feature`): 10 messages each way, one every 200 ms, all Delivered within 5 s of the last send and each received once. Red before the fix (`To Alice 2 expected:<Delivered> but was:<Sent>`), green after, on the Android host and the iOS simulator.
- [ ] Ticket 62 reruns the whole matrix at the fixed commit.

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest --tests '*SessionsTest*'`
- `./gradlew :meshlink-testing:testAndroidHostTest --tests '*SecuredSessionsFeatureTest*'`
- `./gradlew :meshlink-testing:iosSimulatorArm64Test --tests '*SecuredSessionsFeatureTest*'`

## Docs to update

`docs/spec/end-to-end.md` ("Crossed sessions"), `docs/spec/decisions.md` (D-74), ADR 0002 (amendment, v8), `CHANGELOG.md` (Fixed), `docs/agents/lessons.md` (End-to-end sessions).

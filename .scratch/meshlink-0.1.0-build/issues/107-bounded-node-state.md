# Bounded node state: scanner candidates, key sets, receipts

Status: done
Type: AFK

## Behavior

Q15 and S11 (verified 2026-12-03):

1. `Scanner` keeps candidates without an advertisement for the whole run (`Scanner.kt:292`); rotated addresses pile up and `Links.connectTo` rescans them all. Drop candidates not heard for `STALE_FORGET_MILLIS` and cap the count (evict the oldest).
2. Every session start certifies a new key set (`MeshLink.kt:393-400`); `KeyRing` holds each until `notAfter` + grace with no count cap. Cap held key sets (evict and wipe the oldest) or reuse unexpired credentials.
3. `Receipting.opened` (`SecuredEnd.kt`) is pruned only lazily and survives `Post.end()`. Cap it and clear it on end.

Each bound is a named constant with a stated overflow behavior (Q15) and appears in the spec limits table.

## Acceptance criteria

- [x] Tests per bound: filling past the cap evicts as stated. Red before the fix (all six), green after. Owner choices 2026-12-03 (all A):
  - Scanner: identifier-less candidate forgotten after 10 min unheard; 256 candidates and 256 stale addresses, least recently heard first (`ScannerCandidateTest`).
  - `KeyRing`: at most 4 key sets, the oldest deleted and wiped (`StaticKeyRotationTest`; D-71).
  - `OpenedMessages` (held by `Receipting`): at most 1,000, oldest forgotten; `stop()` clears the acknowledger and sessions, which forgets them and wipes their conversations (`SecuredEndTest`; D-72).
- [x] `docs/spec` limits list the bounds: `candidate-unheard-max`, `scan-candidates-max`, `stale-addresses-max` (discovery.md, informative), `static-key-sets-held` (identity.md), `e2e-opened-messages` (end-to-end.md). ADR 0014 v11.

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest`

## Devices needed

None.

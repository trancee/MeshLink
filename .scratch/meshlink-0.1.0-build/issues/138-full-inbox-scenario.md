# Add the lab scenario for a full inbox (#262)

Status: blocked
Type: AFK

## Behavior

Ticket 63 needs a scenario for #262: a secured and a post-quantum inbox fills to 1,024 messages or 256 KiB per sender. A drain before the first retry ends `Delivered` through the re-sealed retry; a drain between retries also ends `Delivered`.

## Acceptance criteria

- [x] The scenario's pass rules are unit-tested in `labapp` (`InboxRulesTest`, and `FullInboxTest` runs the scenario on `VirtualMesh` under `Classical` and `PostQuantum`).
- [ ] It passes on a pair in both roles under `Classical` and `PostQuantum`.
- [x] `tools/lab/README.md` names it.

## Decisions

1. Owner 2026-12-30, design A: the scenario `inbox-full` fills the receiver's per-sender bound (64 × 4,096 B = 256 KiB) rather than the count bound, so a fill fits a GATT link's time. The receiver (`leaves=1`) does not collect on its own. Phase A drains at the first `ML7003 InboxFull`, before the first retry 5 s after the probe; the probe must end `Delivered` within 15 s, through the re-sealed retry. Phase B waits until the coalescing window closed, refills, and drains at the coalesced repeat `ML7003` (the refused first retry), before the second retry. Two cycles of A then B. Every filler and probe ends `Delivered` and arrives once, intact.
2. A warm-up message, drained before the fills, opens the secured conversation: the reply to a conversation's first message goes back only when the app takes it, and later messages wait `Queued` until then (found by `FullInboxTest`, whose first fill never filled the inbox without it).
3. Device pair: pixel6 + ip12mini, both roles × `Classical`/`PostQuantum`.
4. Owner 2026-12-30: the first device run (`t138-p6m-cen-classical-1`, merge `f34fd198`) failed: fills delivered 0/64/1/65 of 65 and drains fell out of phase, though all 261 messages arrived once and intact. Cause: a library defect, not the scenario's timing. The fill takes about 24 s on this CoC link (about 11 kB/s); a held filler's second retry ends the session, and its resealed first message blocks the probe until the drain. Fixed by ticket 141 (option A, held signal); this scenario stays as designed and reruns after it. Rejected: receipt on admission (changes `Delivered`), Android-only pair (leaves the defect). The remaining matrix runs were stopped.

## Blocked by

141

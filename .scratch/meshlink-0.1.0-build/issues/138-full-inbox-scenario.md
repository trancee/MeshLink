# Add the lab scenario for a full inbox (#262)

Status: done
Type: AFK

## Behavior

Ticket 63 needs a scenario for #262: a secured and a post-quantum inbox fills to 1,024 messages or 256 KiB per sender. A drain before the first retry ends `Delivered` through the re-sealed retry; a drain between retries also ends `Delivered`.

## Acceptance criteria

- [x] The scenario's pass rules are unit-tested in `labapp` (`InboxRulesTest`, and `FullInboxTest` runs the scenario on `VirtualMesh` under `Classical` and `PostQuantum`).
- [x] It passes on a pair in both roles under `Classical` and `PostQuantum`.
- [x] `tools/lab/README.md` names it.

## Decisions

1. Owner 2026-12-30, design A: the scenario `inbox-full` fills the receiver's per-sender bound (64 × 4,096 B = 256 KiB) rather than the count bound, so a fill fits a GATT link's time. The receiver (`leaves=1`) does not collect on its own. Phase A drains at the first `ML7003 InboxFull`, before the first retry 5 s after the probe; the probe must end `Delivered` within 15 s, through the re-sealed retry. Phase B waits until the coalescing window closed, refills, and drains at the coalesced repeat `ML7003` (the refused first retry), before the second retry. Two cycles of A then B. Every filler and probe ends `Delivered` and arrives once, intact.
2. A warm-up message, drained before the fills, opens the secured conversation: the reply to a conversation's first message goes back only when the app takes it, and later messages wait `Queued` until then (found by `FullInboxTest`, whose first fill never filled the inbox without it).
3. Device pair: pixel6 + ip12mini, both roles × `Classical`/`PostQuantum`.
4. Owner 2026-12-30: the first device run (`t138-p6m-cen-classical-1`, merge `f34fd198`) failed: fills delivered 0/64/1/65 of 65 and drains fell out of phase, though all 261 messages arrived once and intact. Cause: a library defect, not the scenario's timing. The fill takes about 24 s on this CoC link (about 11 kB/s); a held filler's second retry ends the session, and its resealed first message blocks the probe until the drain. Fixed by ticket 141 (option A, held signal); this scenario stays as designed and reruns after it. Rejected: receipt on admission (changes `Delivered`), Android-only pair (leaves the defect). The remaining matrix runs were stopped.

5. Owner 2026-12-31, option A: the rerun after ticket 141 (`15f36e3a`, `t138-*-2`) passed 1 of 4. Ticket 141 holds on phones: every refused probe was taken within 1.6 s of its drain while the link stayed up. The failures were the scenario's: `Sent` means the first write succeeded, and on a CoC link at about 11 kB/s about 13 s of filler bytes were still queued below it when the probe went out, so the probe's first refusal reached the receiver 13.5–16.3 s after it was sent (3.2 s on the faster link that passed). Its original copy and first retries then arrive within one 10 s coalescing window: an early drain lands just before the 15 s retry (Delivered at 15.8–16.1 s), a late drain sees one refusal, not two, and one late probe waited for the 75 s retry. The rules now judge from the receiver: every drain follows a refusal and takes all 65 messages, a late drain waits at least the 10 s coalescing window after the first refusal, and the sender's 65 messages end `Delivered` within 90 s of the probe (past the 75 s retry). The run lasts 1,200 s. Rejected: counting `Sent` from when a copy leaves the bearer (B: public `DeliveryStatus` meaning, unmeasured OS buffers, too late for 0.1.0); accepting 1 of 4 (C). The slow first link and the missing relink seen with the iPhone as central are ticket 142.

## Evidence

The matrix at `ea9e61ee` (`t138-*-3`, Pixel 6 + iPhone 12 mini over CoC, both roles × `Classical`/`PostQuantum`) passed 4 of 4: [`docs/evidence/2026-12-31-inbox-full`](../../../docs/evidence/2026-12-31-inbox-full/README.md). Every fill delivered 65 of 65 (slowest early fill 36.1 s, slowest late fill 76.1 s); every drain followed a refusal and took 65; late drains came 10.0–20.0 s after their first refusal, seven of eight after the repeat refusal; every message arrived once, intact.

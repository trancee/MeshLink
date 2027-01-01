# Add the lab scenario for a link break during fragments (#266)

Status: done
Type: AFK

## Behavior

Ticket 63 needs a scenario for #266: a link break during fragments puts the message back once, an expired broadcast is not written, and a CoC switch wakes a writer waiting for credits.

## Acceptance criteria

- [x] The scenario's pass rules are unit-tested in `labapp`.
- [x] It passes on a pair in both roles under `Classical` and `PostQuantum`, over GATT and over CoC.
- [x] `tools/lab/README.md` names it.

## Blocked by

None.

## Decisions

1. Owner 2027-01-01, option A: a new lab hook, `LinkLab.withholdCredits(withhold)`, node-wide and settable before the node starts. While it is on, the node grants no credits beyond each link's opening window. Grants it owes are sent when it is released; a fresh account (the peer's `BEARER_SWITCH`) drops the ones owed for the old account, since those would no longer be sent anyway (spec "Flow control"). `LinkCounts.switchWakes` counts a writer's credit waits that the bearer switch ended (`BEARER_SWITCH` written, or the central's received), not a grant. Options B (no hook: expired broadcast proven in `VirtualAir` only) and C (split into two tickets) were rejected.
2. Scenario `link-fragment-break`: the first phone sends, the second (`leaves=1`) receives. The node's message lifetime is 120 s, the shortest a preset allows, so a broadcast is dropped 150 s after its send (its lifetime plus the 30 s `clock-skew`). Phases, timed from each phone's link:
   - **Wake** (CoC runs only): both nodes delay their bearer switch 5 s (decision 3); the receiver withholds from its start; the sender sends 10 one-record messages at once: more than the 8-record window, yet room in the channel's fresh window for a post-quantum session's first message, which takes several records. The receiver releases once all 10 arrived or after 30 s; before releasing it must count more credited records than the 8-record window (decision 5), and the sender must count at least one switch wake.
   - **Break** (both bearers): the sender sends one 32,768 B message. The central, either phone, drops the link once 8,192 B of the link's bytes have moved in its direction since the phase began; an iPhone peripheral cannot end a central's connection. The message must arrive once and intact, be `Delivered`, and the sender must write at most 1.5 × its size on the new link. The lane put-back into a surviving queue needs a duplicate link, which a phone can't be made to open; `LanesTest` covers that.
   - **Expired broadcast** (both bearers): the receiver withholds once the large message arrived. 2 s after its `Delivered` the sender (on a CoC run once the link is back on CoC, up to 30 s, since the switch opens a fresh window) sends 12 one-record fillers with `send`, not counted as traffic since they may expire, then broadcast B1. The receiver releases 175 s after the large message arrived, past B1's 150 s, and the sender sends broadcast B2 once B1 ended. B1 must end `Expired` without ever reaching `Sent` and must never arrive; B2 must arrive.
3. Owner 2027-01-01, option A: a second lab hook, `LinkLab.delayBearerSwitch(millis)`, delays the node's L2CAP CoC upgrades after the channel opened. In `VirtualAir` and on phones the switch lands before a sender runs out of credits, so the wake phase would prove nothing without it. Options B (keep the race and accept whatever the run shows) and C (prove the wake in `VirtualAir` only) were rejected.
4. Owner 2027-01-01, option A: with the delay, a central sender never woke. Its `BEARER_SWITCH` took no credit but queued behind its own writer waiting for one, so the switch waited for a grant the withholding peer never sent (`LinkLabControlsTest`: 6 of 12 messages, no switch wake). Fix D-92: an end's own `BEARER_SWITCH` passes a record waiting for credit, as `CREDIT` does; `REKEY` keeps its place (option B, letting it pass too, rejected; option C, no fix, rejected). The fix let a central's GATT link end after its switch but before the peer's, which left the channel open: such a central now closes the link (`ReleasedLinkTest`).
5. Owner 2027-01-01, option A′: the receiver no longer has to take all 10 wake messages while withholding; it must count more credited records from the sender than the 8-record window before it releases (`LinkCounts.creditedRecords`, recorded as `wake_records`), and the sender must still count a switch wake. The first device matrix at 7e177bac passed 7 of 8; `nothing2`→`ip12mini` peripheral `post-quantum` CoC took 8 of 10. A `VirtualAir` probe showed why: a `post-quantum` session's first message takes about 8–9 records, so 10 messages don't fit the opening window plus the channel's fresh one (16 records); the receiver took 8–9 of 10 in 11 of 12 seeds, with 16 credited records and a switch wake each time. Under `classical` all 10 arrived with 11–14 credited records, so a rule of exactly 16 (option A) would have depended on timing; more than 8 holds in both, and only the switch's fresh window allows it.

## Progress

- 2027-01-01: the first device matrix built nothing: the cache cleanup for PR #297's CI had deleted the XCFramework, and the lab built it only for `SwiftLabHost` (fixed in PR #298). The second, at `7e177bac`, passed 7 of 8; the wake rule failed `post-quantum` as decision 5 records (fixed in PR #299).
- 2027-01-01: all eight cells pass at `b8a20f70`: `nothing2` sends and `ip12mini` receives, each phone as central and as peripheral, under `Classical` and `PostQuantum`, over CoC and over GATT. Every CoC sender counted one switch wake. The receiver counted 11 to 16 credited records while withholding, and took 8 of 10 wake messages only in the peripheral `post-quantum` CoC cell, where it counted 16. Every link broke mid-message, and the new link carried 33,931 to 40,244 B (limit 49,152). B1 ended `Queued`, then `Expired`, and never arrived; B2 arrived once. Run IDs end in `-2`. Evidence: [`docs/evidence/2027-01-01-link-fragment-break`](../../../docs/evidence/2027-01-01-link-fragment-break/README.md), 8 runs, all pass.

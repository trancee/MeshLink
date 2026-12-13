# Large messages on an L2CAP CoC link are delivered late

Status: done
Type: AFK

## Behavior

Found in ticket 62. In the matrix at `eb71e5e1`, `link-fragments` over L2CAP CoC between a Pixel 6 and an iPhone SE (2016) (`t62-pixel6-se2016-1-frag-coc`) failed: the SE's largest message (sequence 4, 131,072 B) never reached `Delivered`, and the delivery receipts for the other messages came 106–175 s late. The run at `76a50e92` shows the same, so this predates the matrix commit.

Two defects, each with its own red test:

1. **Unpaced channel writes (D-85).** D-49 waived record credits once a link switched to CoC. A CoC write returns once its bytes are in the platform's socket buffer, not once they are sent. Both HCI snoops showed the channel running at about 5 kB/s, while timed retries of the 131,072 B message kept adding whole copies to the buffer. `withdraw` cannot reach bytes the platform already holds, so the receipts queued behind those copies for minutes. Fix (owner option A): an L2CAP CoC link keeps record credits. Each end starts a fresh channel account with `gatt-credit-window` = 8 credits when it writes its own `BEARER_SWITCH`, without a `CREDIT` frame. Its peer starts counting the channel records it reads after that `BEARER_SWITCH`, and grants 4 again per 4 records on the channel. A GATT-era grant that arrives after the switch is ignored, and one not yet written by then is dropped. The peripheral's GATT records between the central's `BEARER_SWITCH` and its own stay uncredited (D-49).
2. **A proved certificate sent sealed messages again (D-86).** `Releases.arrived` sent every unfinished message to a peer whenever that peer's certificate was proved, which happens with every first message of a session. A sealed message already sent therefore went out a second time as soon as its first copy settled. On a slow link the second 131,072 B copy doubled the backlog. Fix: only messages still waiting for the certificate (no sealed draft) are sent at once.

Prototype (throwaway branch `prototype/coc-credits`, `PrototypeFragmentsTest`, VirtualAir at 5,000 B/s, unsecured, CoC) measured the window. Times in seconds for sequence 4, received and `Delivered` at its sender:

| Window | Received | Delivered |
|---|---|---|
| 4 | 46 | 64 |
| 8 | 45 | 59 |
| 16 | 45 | 62 |
| 32 | 44.5 | 62 and 89 |
| GATT | 44 | 58 |
| CoC before the fix | 44 | 149 |

The verdict is 8 (`gatt-credit-window`): throughput is flat above it, and receipts wait only behind the 8 records in flight. A receipt still waits in order behind this end's own queued messages, as on GATT (D-75).

## Acceptance criteria

- [x] `LargeMessageTest.peersSendingLargestMessagesToEachOtherOnAChannelSeeThemDeliveredPromptly`: red before (`Delivered` 53.7 s after arrival; 26.9 s with only the second fix), green with both (68 and 73 ms).
- [x] `LargeMessageTest.aCertificateProvedAgainDoesNotSendAMessageAlreadySentAgain`: red before (271 kB written each way, two copies), green after.
- [x] Unit tests cover the stale-grant cases: a GATT-era grant arriving after the switch is ignored (`BearerSwitchTest.aGattCreditArrivingAfterTheCentralsBearerSwitchIsIgnored`: red without the check, the link closed), and a grant written after this end's switch is dropped (`BearerSwitchTest.aGattGrantQueuedBehindTheCentralsBearerSwitchIsNotWritten`: red with the skip removed, `CREDIT` 4 written on the channel).
- [x] Full gate `./gradlew check koverVerify` passes (100 % line and branch coverage).
- [x] Device: `link-fragments` CoC `pixel6,se2016` passes at the fixed commit (ticket 62 rerun). At `4be04fe8`, runs `t62-pixel6-se2016-1-frag-coc-132-1`, `-132-2`, `t62-pixel6-se2016-2-frag-coc-132-1` and `-132-2` passed in both roles, 4 of 4. The SE (2016)'s largest `Delivered` came 58 to 75 s after sending, against 164 to 208 s before. Arrival times did not change (about 2.4 kB/s each way on this pair), so what remains is the pair's link rate, not a backlog.

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest --tests '*CreditsTest*'`
- `./gradlew :meshlink-testing:testAndroidHostTest --tests '*LargeMessageTest*' --tests '*BearerSwitchTest*'`
- `python3 tools/lab/lab.py run --scenario link-fragments --devices pixel6,se2016 --profile classical --bearer any`

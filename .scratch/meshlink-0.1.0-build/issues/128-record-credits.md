# Both ends of a GATT link pace records with credits

Status: in-progress
Type: AFK

## Behavior

Found in ticket 62 (`link-fragments` over GATT, Pixel 6 central and iPhone SE (2016) peripheral, runs `d62pe-5` to `d62pe-9`). The link closed with `PROTOCOL_ERROR` while both ends sent large messages. The central's writes without response were uncredited (D-47), and Android queues them, so its `CREDIT` waited behind its own messages: 2.0–2.7 s per grant in `d62pe-9`, about 250 KB written against 6 KB received. The peripheral ran out of credits mid-stream, the central's reassembly purged the half-received stream after 21 s idle, and the next fragment of that stream was fatal.

Fix (owner decision, D-75): both ends grant each other record credits. One credit allows one whole record: 8 when the link opens, 4 again per 4 credited records received. An end takes the credit before a record's first chunk and writes records in send order; `CREDIT`, `CLOSE`, `BEARER_SWITCH` and `REKEY` take none, and a `CREDIT` never waits behind a record. A grant above the window still closes with `PROTOCOL_ERROR`; a peripheral's `CREDIT` no longer does.

Found on the way: each later `ROUTE_REPLY` re-armed the `route-flush-gap` flush for messages already sent on a route, so a large message slower than 1.2 s went out twice. The flush now sends only messages still searching (D-61 consequence).

## Acceptance criteria

- [x] `LargeMessageTest.peersSendingLargestMessagesToEachOtherAtOnceBothDeliver`: closed the link before the change, both messages delivered after.
- [x] `LargeMessageTest.inTheLowClassALargeMessageCrossesALineOnARouteItsOriginFound`: each link carries one copy of the largest message; two before the `placed` fix.
- [x] Gherkin `large-messages.feature` "Two linked peers sending each other their largest message at once both receive it" (VirtualAir glue `LargeMessageSteps.kt`): red at the commit before the fix (`expected:<[[131072], [131072]]> but was:<[[], [131072]]>`), green after.
- [x] `CreditsTest` and `LinkLimitsTest`: records within the grant, a grant above the window closes from either end, `CLOSE` needs no credit, a slow central holds at most the window outstanding.
- [x] `ReleasedLinkTest`: a central's `BEARER_SWITCH` that waits behind a writer out of credits and is written after the link is lost leaves its channel disconnected; red before (the link moved to the channel though the switch sealed nothing), green after.
- [x] Device: `link-fragments` GATT `pixel6,se2016` passes several times in a row (`rc128-1`, `rc128-2`, `rc128-3` at `8e126cd1`, all pass).
- [x] Device: `link-credit` with an iOS central and an Android peripheral (R14: the link never closes), and an Android pair (`rc128-credit-ia-1` ip15 central + pixel6 peripheral, `rc128-credit-aa-1` pixel6 central + nothing2 peripheral, both pass at `8e126cd1`).
- [ ] Ticket 62 reruns the whole matrix at the fixed commit.

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest --tests '*CreditsTest*'`
- `./gradlew :meshlink-testing:testAndroidHostTest --tests '*LargeMessageTest*' --tests '*LinkLimitsTest*'`
- `python3 tools/lab/lab.py run --scenario link-fragments --devices pixel6,se2016 --profile classical --roles central,peripheral --bearer gatt`

## Docs to update

`docs/spec/link.md` (Flow control), `docs/spec/decisions.md` (D-75; D-47, D-61 notes), ADR 0009 and ADR 0007 (amendments), `CHANGELOG.md` (Fixed), `docs/agents/lessons.md`.

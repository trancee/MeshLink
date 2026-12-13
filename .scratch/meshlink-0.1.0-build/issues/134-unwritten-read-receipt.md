# A read receipt sent while no link is open is lost

Status: done
Type: AFK

## Behavior

Found in ticket 62. In the diagnosis loop run `d62b-4` (Huawei P10 lite to iPhone 12 mini, unsecured), both ends reached `Delivered` at 34.5 s, and the recipient's link dropped at 35.6 s, inside the 2 s read-receipt batch. The batch went out after that, and `Router.originate` found no link, so nothing carried it. The sender's `Outbox` stops retrying at `Delivered`, so D-84 (a later copy brings the read receipt again) never fires, and the message stayed `Delivered`. Ticket 62 decision 6 claimed D-84 covers a read receipt lost on the way. It covers only one lost together with its delivery receipt.

Fix (owner option A, 2026-12-13; D-88): the recipient keeps the messages of each read receipt until a link writes a frame carrying it (`Settled.SENT`). It lists them again whenever a link opens, while it still remembers them as read. At most `MessageIds.CAPACITY` (4,096) are kept, and none across a stop.

## Acceptance criteria

- [x] Gherkin "A read receipt that found no link goes once a link opens again" (`read-receipts.feature`): red before the fix (`expected:<Read> but was:<Delivered>`), green after, on the Android host and the iOS simulator.
- [x] `ReadsTest`: a written receipt is not listed again, an unwritten one is once a link opens, a forgotten message is dropped, and the kept set is bounded.
- [x] D-88, `end-to-end.md` "Read receipts", ADR 0013 amendment, CHANGELOG.
- [x] Device rerun of the ticket 62 diagnosis loop (`d62c`) shows no message left `Delivered` after a link drop. `d62c` at `ddd8821b`: every `direct-message` run that linked reached `Read` (31 of 32; the miss never linked, HCI `0x3E`).

## Blocked by

None.

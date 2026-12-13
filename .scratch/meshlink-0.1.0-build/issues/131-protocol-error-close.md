# Find which check closed a post-quantum link with ProtocolError

Status: needs-triage
Type: HITL

## Behavior

Found in ticket 62, rerun `t62-p10lite-pixel6-2-dm-post-quantum-r6`. The P10 lite (central) closed its new link to the Pixel 6 with `ML3002 LinkClosed reason=ProtocolError byPeer=false` 0.37 s after `ML3001 LinkOpened`. The Pixel 6 also logged `ProtocolError` with `byPeer=false` 3 s later, and the link reopened about 10 s after that. The read receipt batched just before the close was lost; [D-84](../../../docs/spec/decisions.md#d-84-a-later-copy-of-a-read-message-is-listed-in-a-read-receipt-again) now repairs that on the next copy. `ProtocolError` appears only once in both phones' logcat history.

Neither end sent `CLOSE`, so the close came from one of these paths, which close without sending one:

- invalid record framing (`LinkInbound`);
- a record that fails to decrypt (`LinkCipher.Opened.Failed`);
- `StreamOverflowException` (`Links`).

A probe that logged each `PROTOCOL_ERROR` close path with its context (branch `prototype/protocol-error-probe`, never merged) ran 20 more post-quantum runs between the same phones, `pe62-p10lite-pixel6-pq-2` to `-21`. None closed with `ProtocolError`. Owner decision 2026-12-12: record it as an unreproduced one-off and continue the release evidence.

## Acceptance criteria

- [ ] Evidence from later device runs (ticket 63 and after): any further `ML3002 ProtocolError`, with the close path named. The probe branch, or a Debug diagnostic naming the close path if the owner chooses one, gives that.
- [ ] Owner decision: root-cause and fix with a `VirtualAir` regression case, or close as not reproduced.

## Proof commands

- `python3 tools/lab/lab.py run --scenario direct-message --profile post-quantum --devices p10lite,pixel6 --roles central,peripheral`

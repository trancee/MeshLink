# The initiator checks the responder before message 3

Status: done
Type: AFK

## Behavior

The link spec had both sides check the peer's certificate after `XX` message 3. Message 3 carries the initiator's certificate and, in a gated mesh, its resolving key, so an initiator sent them to a responder it was about to reject (SPEC_AUDIT 1.2). The initiator now checks the responder's certificate and static key after message 2; on failure it sends no message 3 and closes with `HANDSHAKE_FAILED` in clear.

## Spec and ADR references

- [D-68](../../../docs/spec/decisions.md#d-68-initiator-checks-the-responder-before-message-3); [ADR 0002](../../../docs/adr/0002-noise-suites-and-handshake-patterns.md) amendment 2026-12-02; spec [link.md](../../../docs/spec/link.md).

## Acceptance criteria

- [x] A `SecuredLinkTest` case shows an initiator that rejects the responder's certificate sends no message 3; red before the fix.
- [x] Spec, ADR and decision updated.

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest --tests '*SecuredLinkTest'`

## Docs to update

`docs/spec/link.md`, ADR 0002, `docs/spec/decisions.md` (D-68).

## Devices needed

None.

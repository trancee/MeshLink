# Should apps get a public NodeId factory?

Status: needs-triage
Type: HITL

## Behavior

`NodeId` has only an internal constructor ([ADR 0007](../../../docs/adr/0007-public-api-shape.md) amendment "Peer shape (decision 10)"). An app gets a `NodeId` only from `peers`, `messages` or a delivery event, and can print it as lowercase hex or read its 32 bytes, but it can't turn either back into a `NodeId`. An app that stores contacts and messages them after a restart, before the peer appears in `peers` again, has no way to name them to `send`.

The lab works around this with the internal `LinkLab.nodeIdOf(hex)` (ticket 43, ADR 0007 amendment "lab line hooks"), which doesn't help apps.

## Question for the owner

Should the public API gain a factory, such as `NodeId.fromHex(hex)` or `NodeId(bytes)`, and if so, which input forms (hex, bytes or both), which errors it throws or returns, and how it reads in Swift?

## Spec and ADR references

- [ADR 0007](../../../docs/adr/0007-public-api-shape.md) amendment "Peer shape (decision 10)" and the 2026-12-08 amendment "lab line hooks".
- [Ticket 43](43-mesh-line-device-proof.md) decision Q4.

# Cap a received resolving key's not_after

Status: done
Type: AFK

## Behavior

A receiver stored any resolving key whose `not_after` had not passed and kept a node's two latest-expiring keys, so a key expiring years away stayed for good (SPEC_AUDIT 3.2). A receiver now drops a key whose `not_after` is later than now plus two `resolving-key-lifetime` plus 30 s.

## Spec and ADR references

- [D-70](../../../docs/spec/decisions.md#d-70-a-resolving-key-expires-at-most-two-lifetimes-from-now); spec [link.md](../../../docs/spec/link.md#resolving-key-update), [discovery.md](../../../docs/spec/discovery.md#resolvable-tag).

## Acceptance criteria

- [x] A `ResolvingKeysTest` case stores a key at the bound and drops one a second past it; red before the fix.

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest --tests '*ResolvingKeysTest'`

## Docs to update

`docs/spec/link.md`, `docs/spec/discovery.md`, D-70.

## Devices needed

None.

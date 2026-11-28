# Close the test gaps the mutflow prototype found

Status: ready-for-agent
Type: AFK

## Behavior

Found by the mutflow prototype (ticket 67, [ADR 0022](../../../docs/adr/0022-no-mutation-testing-tool.md)). Two behaviors have no test that fails when they change:

- **`Reassembly` size boundary:** a stream becomes large when its size exceeds `FRAME_SMALL_MAX` (8192 bytes, `Reassembly.kt`, `val large = size > FRAME_SMALL_MAX`). Changing the bound to 8193 fails no `ReassemblyTest` case: no test reaches exactly 8193 bytes. A stream of 8192 bytes stays small and uncharged; one of 8193 bytes is large and charged to the budget.
- **`RadioRegistry.release` by the holder:** `RadioRegistryTest` checks that a release by another node leaves the holder, but not that the holder's own release frees the radio. Removing the body of `release` passes `meshlink`'s own tests; only `meshlink-testing` lifecycle tests catch it.

## Spec and ADR references

- [ADR 0022](../../../docs/adr/0022-no-mutation-testing-tool.md) decision 3; [ADR 0017](../../../docs/adr/0017-testing-architecture.md) (T3).
- Prototype results: branch `prototype/mutflow`, `prototype-67/README.md`.

## Acceptance criteria

- [ ] A `ReassemblyTest` case shows that 8192 bytes stay small and uncharged and 8193 bytes are charged; it fails with the bound changed to 8193 (hand mutant, reverted).
- [ ] A `RadioRegistryTest` case shows that the holder's release frees the radio; it fails with the body of `release` removed (hand mutant, reverted).
- [ ] Kover stays at 100 %, detekt clean.

## Proof commands

- `./gradlew :meshlink-core:testAndroidHostTest --tests '*ReassemblyTest'`
- `./gradlew :meshlink:testAndroidHostTest --tests '*RadioRegistryTest'`
- `./gradlew check`

## Docs to update

None.

## Devices needed

None.

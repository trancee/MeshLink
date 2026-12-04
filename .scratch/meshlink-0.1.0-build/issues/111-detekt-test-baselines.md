# Remove unexplained detekt test baselines

Status: done
Type: AFK

## Behavior

Q2 requires a reason for every suppression. `meshlink-core/detekt-baseline-commonTestSourceSet.xml` (125 MaxLineLength) and `meshlink-crypto-sodium/detekt-baseline-commonTestSourceSet.xml` (46 MaxLineLength, 1 MatchingDeclarationName) suppress 172 findings without one. Fix the findings (mostly long vector literals: wrap or move to resources) and delete the baselines, or justify each remaining one in a detekt config with a stated reason.

## Acceptance criteria

- [x] Both baseline files gone or every entry justified.

## Proof commands

- `./gradlew check`

## Devices needed

None.

## Outcome

Both baselines were stale. Every entry named a test file that no longer exists (`RoutedFramesVectors.kt`, `LinkFramesVectors.kt`, `DerivationVectors.kt`, `InnerPlaintextVectors.kt`, `CapabilityVectors.kt`, `AdvertisementVectors.kt`, `RecordsVectors.kt` and others), replaced by the unified vector runner, so the 172 entries suppressed nothing. Deleted both files; `./gradlew :meshlink-core:detektCommonTestSourceSet :meshlink-crypto-sodium:detektCommonTestSourceSet --rerun-tasks` passes without them. No code change was needed.

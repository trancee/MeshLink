# Remove unexplained detekt test baselines

Status: ready-for-agent
Type: AFK

## Behavior

Q2 requires a reason for every suppression. `meshlink-core/detekt-baseline-commonTestSourceSet.xml` (125 MaxLineLength) and `meshlink-crypto-sodium/detekt-baseline-commonTestSourceSet.xml` (46 MaxLineLength, 1 MatchingDeclarationName) suppress 172 findings without one. Fix the findings (mostly long vector literals: wrap or move to resources) and delete the baselines, or justify each remaining one in a detekt config with a stated reason.

## Acceptance criteria

- [ ] Both baseline files gone or every entry justified.

## Proof commands

- `./gradlew check`

## Devices needed

None.

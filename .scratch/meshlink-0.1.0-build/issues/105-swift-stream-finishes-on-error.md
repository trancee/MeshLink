# Swift overlay streams finish when the Kotlin flow throws

Status: done
Type: AFK

## Behavior

`swift/Sources/MeshLink/MeshLink+MeshNode.swift` `mapped()` calls `continuation.finish()` only after a loop that ends normally. A thrown error skips it and the Swift `for await` waits forever. Finish on every exit (`defer`), so the consumer's loop ends.

## Acceptance criteria

- [x] XCTest: a throwing source flow ends the mapped stream. Red before the fix (`MappedStreamTests.testAStreamEndsWhenItsSourceThrows` failed alone), green after; `mapped` is internal so the test reaches it.

## Proof commands

- `DEVELOPER_DIR=/Applications/Xcode-27.2.0.app swift/test.sh` (`swift test` can't run: the XCFramework has only iOS slices). Exit 0.

## Devices needed

None.

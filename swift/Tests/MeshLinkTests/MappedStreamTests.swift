@testable import MeshLink
import XCTest

final class MappedStreamTests: XCTestCase {
    private struct SourceError: Error {}

    func testAStreamEndsWhenItsSourceThrows() async {
        // Arrange
        let source = AsyncThrowingStream<Int, Error> { continuation in
            continuation.yield(1)
            continuation.finish(throwing: SourceError())
        }
        let ended = expectation(description: "the mapped stream ends")

        // Act
        let collecting = Task {
            var received: [Int] = []
            for await element in mapped(source, { $0 * 10 }) { received.append(element) }
            ended.fulfill()
            return received
        }
        await fulfillment(of: [ended], timeout: 5)
        collecting.cancel()

        // Assert
        let received = await collecting.value
        XCTAssertEqual(received, [10])
    }

    func testAnUnusedReceiveStreamDoesNotOpenItsReceiver() async {
        // Arrange
        let receiver = ReceiverProbe()

        // Act
        let received = receiver.stream()
        try? await Task.sleep(nanoseconds: 200_000_000)

        // Assert
        XCTAssertEqual(receiver.opened, 0)
        withExtendedLifetime(received) {}
    }

    func testReceiveStreamDoesNotTakeTheNextMessageWhileItsConsumerIsIdle() async {
        // Arrange
        let receiver = ReceiverProbe(messages: [1, 2])
        var iterator = receiver.stream().makeAsyncIterator()

        // Act
        let first = await iterator.next()
        try? await Task.sleep(nanoseconds: 200_000_000)

        // Assert
        XCTAssertEqual(first, 10)
        XCTAssertEqual(receiver.taken, 1)
        withExtendedLifetime(iterator) {}
    }

    func testReceiveStreamKeepsItsPlaceAndClosesItsReceiverAtTheEnd() async {
        // Arrange
        let receiver = ReceiverProbe(messages: [1, 2])
        var iterator = receiver.stream().makeAsyncIterator()

        // Act
        let first = await iterator.next()
        let second = await iterator.next()
        let end = await iterator.next()

        // Assert
        XCTAssertEqual([first, second, end], [10, 20, nil])
        XCTAssertEqual(receiver.opened, 1)
        XCTAssertEqual(receiver.closed, 1)
    }

    func testAReceiveStreamThatCannotOpenItsReceiverEnds() async {
        // Arrange
        let receiver = ReceiverProbe(opens: false)
        var iterator = receiver.stream().makeAsyncIterator()

        // Act
        let message = await iterator.next()

        // Assert
        XCTAssertNil(message)
        XCTAssertEqual(receiver.closed, 0)
    }

    func testAMessageTakenAfterItsTaskWasCancelledStillReachesTheConsumer() async {
        // Arrange
        let receiver = ReceiverProbe(messages: [1], holdsFirst: true)
        let received = receiver.stream()
        let collecting = Task {
            var iterator = received.makeAsyncIterator()
            return await iterator.next()
        }
        await receiver.waitUntilHeld()

        // Act
        collecting.cancel()
        receiver.releaseHeld()
        let message = await collecting.value

        // Assert
        XCTAssertEqual(message, 10)
        XCTAssertEqual(receiver.closed, 1)
    }

    func testCancellingAPendingReceiveClosesItsReceiver() async {
        // Arrange
        let receiver = ReceiverProbe(messages: [], waitsWhenEmpty: true)
        let received = receiver.stream()
        let collecting = Task {
            var iterator = received.makeAsyncIterator()
            return await iterator.next()
        }
        await receiver.waitUntilHeld()

        // Act
        collecting.cancel()
        let message = await collecting.value

        // Assert
        XCTAssertNil(message)
        XCTAssertEqual(receiver.closed, 1)
    }

    // A Kotlin MessageReceiver stand-in: it returns each message it takes, even to a cancelled task,
    // and a take that waits for a message ends with CancellationError when its task is cancelled.
    private final class ReceiverProbe: @unchecked Sendable {
        private let lock = NSLock()
        private var messages: [Int]
        private let opens: Bool
        private let holdsFirst: Bool
        private let waitsWhenEmpty: Bool
        private var held: CheckedContinuation<Void, Never>?
        private var heldWaiters: [CheckedContinuation<Void, Never>] = []
        private var isHeld = false
        private var heldCancelled = false
        private(set) var opened = 0
        private(set) var taken = 0
        private(set) var closed = 0

        init(messages: [Int] = [], opens: Bool = true, holdsFirst: Bool = false, waitsWhenEmpty: Bool = false) {
            self.messages = messages
            self.opens = opens
            self.holdsFirst = holdsFirst
            self.waitsWhenEmpty = waitsWhenEmpty
        }

        func stream() -> AsyncStream<Int> {
            demandMapped(
                open: { try self.open() },
                next: { _ in try await self.take() },
                close: { _ in self.lock.withLock { self.closed += 1 } }
            ) { $0 * 10 }
        }

        func waitUntilHeld() async {
            await withCheckedContinuation { continuation in
                let ready = lock.withLock {
                    if isHeld { return true }
                    heldWaiters.append(continuation)
                    return false
                }
                if ready { continuation.resume() }
            }
        }

        func releaseHeld() {
            let continuation = lock.withLock {
                defer { held = nil }
                return held
            }
            continuation?.resume()
        }

        private func open() throws -> Int {
            try lock.withLock {
                guard opens else { throw SourceError() }
                opened += 1
                return opened
            }
        }

        private func take() async throws -> Int? {
            if holdsFirst && lock.withLock({ taken == 0 }) {
                await hold()
            } else if waitsWhenEmpty && lock.withLock({ messages.isEmpty }) {
                await withTaskCancellationHandler { await hold() } onCancel: { self.cancelHeld() }
                try Task.checkCancellation()
            }
            return lock.withLock {
                guard !messages.isEmpty else { return nil }
                taken += 1
                return messages.removeFirst()
            }
        }

        // Waits until releaseHeld or cancelHeld; returns at once if cancelHeld came first.
        private func hold() async {
            await withCheckedContinuation { continuation in
                let (resumeNow, waiters) = lock.withLock {
                    isHeld = true
                    defer { heldWaiters = [] }
                    if heldCancelled { return (true, heldWaiters) }
                    held = continuation
                    return (false, heldWaiters)
                }
                waiters.forEach { $0.resume() }
                if resumeNow { continuation.resume() }
            }
        }

        private func cancelHeld() {
            lock.withLock { heldCancelled = true }
            releaseHeld()
        }
    }
}

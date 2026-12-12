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

    func testAnUnusedReceiveStreamDoesNotStartItsSource() async {
        let pulled = expectation(description: "an unused stream requests a message")
        pulled.isInverted = true
        let source = AsyncStream<Int>(unfolding: {
            pulled.fulfill()
            return nil
        })

        let received = demandMapped(source) { $0 * 10 }
        await fulfillment(of: [pulled], timeout: 0.2)

        withExtendedLifetime(received) {}
    }

    func testReceiveStreamDoesNotPullTheNextMessageWhileItsConsumerIsIdle() async {
        let prefetched = expectation(description: "the next message is requested without demand")
        prefetched.isInverted = true
        let source = ReceiveProbe { requested in
            if requested == 2 { prefetched.fulfill() }
        }
        var iterator = demandMapped(source) { $0 * 10 }.makeAsyncIterator()

        let first = await iterator.next()
        await fulfillment(of: [prefetched], timeout: 0.2)

        XCTAssertEqual(first, 10)
        withExtendedLifetime(iterator) {}
    }

    func testReceiveStreamKeepsItsPlaceAndEndsWhenTheSourceThrows() async {
        var iterator = demandMapped(ReceiveProbe { _ in }) { $0 * 10 }.makeAsyncIterator()

        let first = await iterator.next()
        let second = await iterator.next()
        let end = await iterator.next()

        XCTAssertEqual(first, 10)
        XCTAssertEqual(second, 20)
        XCTAssertNil(end)
    }

    func testCancellingAPendingReceiveCancelsTheSource() async {
        let pending = expectation(description: "the receive is waiting on the source")
        let cancelled = expectation(description: "the source observes cancellation")
        let (empty, continuation) = AsyncStream<Int>.makeStream()
        continuation.onTermination = { result in
            if case .cancelled = result { cancelled.fulfill() }
        }
        let source = AsyncStream<Int>(unfolding: {
            pending.fulfill()
            var iterator = empty.makeAsyncIterator()
            return await iterator.next()
        })
        let received = demandMapped(source) { $0 * 10 }
        let collecting = Task {
            var iterator = received.makeAsyncIterator()
            return await iterator.next()
        }
        await fulfillment(of: [pending], timeout: 5)

        collecting.cancel()
        await fulfillment(of: [cancelled], timeout: 5)
        continuation.finish()
        let message = await collecting.value

        XCTAssertNil(message)
    }

    private struct ReceiveProbe: AsyncSequence {
        let requested: @Sendable (Int) -> Void

        func makeAsyncIterator() -> Iterator { Iterator(requested: requested) }

        struct Iterator: AsyncIteratorProtocol {
            let requested: @Sendable (Int) -> Void
            private var count = 0

            init(requested: @escaping @Sendable (Int) -> Void) { self.requested = requested }

            mutating func next() async throws -> Int? {
                count += 1
                requested(count)
                guard count < 3 else { throw SourceError() }
                return count
            }
        }
    }
}

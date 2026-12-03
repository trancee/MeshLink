@testable import MeshLink
import XCTest

final class MappedStreamTests: XCTestCase {
    private struct Failure: Error {}

    func testAStreamEndsWhenItsSourceThrows() async {
        // Arrange
        let source = AsyncThrowingStream<Int, Error> { continuation in
            continuation.yield(1)
            continuation.finish(throwing: Failure())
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
}

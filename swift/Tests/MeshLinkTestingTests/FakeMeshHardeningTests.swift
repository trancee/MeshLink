import Foundation
import MeshLink
import MeshLinkTesting
import XCTest

@MainActor
final class FakeMeshHardeningTests: XCTestCase {
    func testCancellingOneCapacityWaiterKeepsAnotherWaitingUntilDelivery() async throws {
        let mesh = FakeMesh()
        let config = try meshLinkConfig(
            preset: .OfflineChat.shared,
            securityProfile: SecurityProfileUnsecured.shared
        ) { $0.meshId = "Hardening" }.build()
        let sender = mesh.node("Sender", config: config)
        let receiver = mesh.node("Receiver", config: config)
        defer {
            sender.close()
            receiver.close()
        }
        mesh.connect(sender, receiver)
        try await sender.start()
        try await receiver.start()

        // Fill the 1 MiB queue with 10 x 100 KiB + 1 x 48,576 B payloads so unfinishedBytes == 1_048_576.
        let chunk = Data(repeating: 1, count: 100_000)
        for _ in 0..<10 {
            _ = try sender.send(chunk, to: receiver.id)
        }
        _ = try sender.send(Data(repeating: 1, count: 48_576), to: receiver.id)

        guard case .rejected(.queueFull) = try sender.send(Data([1]), to: receiver.id) else {
            return XCTFail("The queue must be full before either waiter starts")
        }
        let cancelledStarted = expectation(description: "cancelled waiter entered capacity wait")
        let normalStarted = expectation(description: "normal waiter entered capacity wait")
        let cancelledFinished = expectation(description: "cancelled waiter finished while the queue is full")
        let normalFinished = expectation(description: "normal waiter finished after delivery")
        var cancellation: Result<Void, Error>?
        var takingMessage = false
        // All three tasks share the main actor. Once both start signals can be observed here,
        // each waiter has either suspended in awaitSendCapacity or returned prematurely.
        let cancelled = Task {
            cancelledStarted.fulfill()
            do {
                try await sender.awaitSendCapacity()
                cancellation = .success(())
            } catch {
                cancellation = .failure(error)
            }
            cancelledFinished.fulfill()
        }
        let normal = Task {
            normalStarted.fulfill()
            try await sender.awaitSendCapacity()
            XCTAssertTrue(takingMessage, "Normal waiter returned with a full queue")
            normalFinished.fulfill()
        }
        defer {
            cancelled.cancel()
            normal.cancel()
        }
        guard await XCTWaiter.fulfillment(of: [cancelledStarted, normalStarted], timeout: 1) == .completed else {
            return XCTFail("Both waiters must start before cancellation")
        }

        cancelled.cancel()

        let finishedWhileFull = await XCTWaiter.fulfillment(of: [cancelledFinished], timeout: 1)
        XCTAssertEqual(finishedWhileFull, .completed)
        if finishedWhileFull == .completed {
            let result = try XCTUnwrap(cancellation)
            XCTAssertThrowsError(try result.get()) { XCTAssertTrue($0 is CancellationError) }
        }

        takingMessage = true
        var iterator = receiver.receivedMessages.makeAsyncIterator()
        let received = await iterator.next()
        XCTAssertNotNil(received)
        let drained = await XCTWaiter.fulfillment(of: [normalFinished], timeout: 1)
        XCTAssertEqual(drained, .completed)
    }
}

import Foundation
import MeshLink
import MeshLinkTesting
import XCTest

@MainActor
final class FakeMeshHardeningTests: XCTestCase {
    func testAwaitSendCapacityWakesOnceDeliveredMessageIsTaken() async throws {
        let mesh = FakeMesh()
        let config = try meshLinkConfig(
            preset: .OfflineChat.shared,
            securityProfile: SecurityProfileUnsecured.shared
        ) { $0.meshId = "Hardening" }.build()
        let sender = mesh.node("Sender", config: config)
        let receiver = mesh.node("Receiver", config: config)
        mesh.connect(sender, receiver)
        try await sender.start()
        try await receiver.start()

        // Fill the 1 MiB queue with 10 x 100 KiB + 1 x 48,576 B payloads so unfinishedBytes == 1_048_576.
        let chunk = Data(repeating: 1, count: 100_000)
        for _ in 0..<10 {
            _ = try sender.send(chunk, to: receiver.id)
        }
        _ = try sender.send(Data(repeating: 1, count: 48_576), to: receiver.id)

        let waiter = Task { try await sender.awaitSendCapacity() }
        await Task.yield()

        // Taking one delivered message marks its envelope ended and calls freeCapacity().
        var iterator = receiver.receivedMessages.makeAsyncIterator()
        let received = await iterator.next()
        XCTAssertNotNil(received)

        try await waiter.value
        sender.close()
        receiver.close()
    }
}

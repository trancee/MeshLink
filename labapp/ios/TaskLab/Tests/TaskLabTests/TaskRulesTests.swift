import CryptoKit
import Foundation
import TaskLab
import XCTest

final class TaskRulesTests: XCTestCase {
    func testPassesWhenEveryMessageArrivedOnceWhileTheTaskWasDismissedOften() {
        let tally = busyTally()

        XCTAssertEqual(tally.failures(), [])
    }

    func testFailsWithoutAPeer() {
        let tally = ReceiverTally()

        XCTAssertTrue(tally.failures().contains("no peer linked"))
    }

    func testNamesTheMessagesThatNeverArrived() {
        let tally = busyTally(skipping: [3, 77])

        XCTAssertEqual(tally.failures(), ["messages [3, 77] of the peer never arrived"])
    }

    func testNamesTheMessagesThatArrivedTwice() {
        let tally = busyTally()
        tally.received(numbered(5), at: 100)

        XCTAssertEqual(tally.failures(), ["messages [5] of the peer arrived more than once"])
    }

    func testCountsDamagedAndUnnumberedMessages() {
        let tally = busyTally()
        var damaged = numbered(6)
        damaged[10] ^= 0xFF
        tally.received(damaged, at: 100)
        tally.received(Data("hello".utf8), at: 100)

        XCTAssertEqual(tally.failures(), ["2 received messages were damaged or unnumbered"])
    }

    func testNamesUnexpectedMessages() {
        let tally = busyTally()
        tally.received(numbered(TaskRules.messages), at: 100)

        XCTAssertEqual(tally.failures(), ["unexpected messages [\(TaskRules.messages)] arrived"])
    }

    func testFailsWhenTooFewDismissalsFellBetweenTheFirstAndTheLastMessage() {
        let tally = ReceiverTally()
        tally.linked()
        (0..<TaskRules.messages).forEach { tally.received(numbered($0), at: 10 + Double($0)) }
        // Many dismissals, but all before the first message or after the last one.
        (0..<30).forEach { tally.dismissed(at: Double($0) / 10) }
        (0..<30).forEach { tally.dismissed(at: 200 + Double($0)) }
        tally.dismissed(at: 50)

        XCTAssertEqual(
            tally.failures(),
            ["only 1 dismissals of the collecting task while messages arrived, expected at least \(TaskRules.minimumDismissals)"]
        )
    }

    func testFailsWhenTheMessageStreamEndedWhileTheTaskStillRan() {
        let tally = busyTally()
        tally.streamEnded(cancelled: true)
        tally.streamEnded(cancelled: false)
        tally.streamEnded(cancelled: false)

        XCTAssertEqual(tally.failures(), ["the message stream ended 2 times while its task still ran"])
    }

    func testReportsWhatTheReceivedMessageCarried() {
        let tally = ReceiverTally()

        let first = tally.received(numbered(41), at: 1)
        let second = tally.received(Data("hello".utf8), at: 2)

        XCTAssertEqual(first, ReceivedPayload(sequence: 41, intact: true))
        XCTAssertEqual(second, ReceivedPayload(sequence: nil, intact: false))
    }

    /// A tally with every message, one dismissal between each two, and `skipping` never received.
    private func busyTally(skipping: Set<Int> = []) -> ReceiverTally {
        let tally = ReceiverTally()
        tally.linked()
        for sequence in 0..<TaskRules.messages where !skipping.contains(sequence) {
            tally.received(numbered(sequence), at: Double(sequence))
            tally.dismissed(at: Double(sequence) + 0.5)
        }
        return tally
    }
}

/// A numbered lab message as the Kotlin sender writes it (`Payload.numbered` in labapp/shared).
func numbered(_ sequence: Int, size: Int = 1_024) -> Data {
    let header = "seq=\(sequence)\n"
    let body = Data((header + String(repeating: ".", count: size - 32 - header.utf8.count)).utf8)
    return body + Data(SHA256.hash(data: body))
}

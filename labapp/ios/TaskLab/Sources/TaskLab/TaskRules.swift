import Foundation

/** What one received message carried: its sequence number, if numbered, and whether it arrived whole. */
public struct ReceivedPayload: Equatable, Sendable {
    public let sequence: Int?
    public let intact: Bool

    public init(sequence: Int?, intact: Bool) {
        self.sequence = sequence
        self.intact = intact
    }
}

/** The pass rules of `swift-task-collection` on the receiver (ticket 139). */
public enum TaskRules {
    /**
     * The numbered messages the sender sends: 40 bursts of 3. Kotlin has the same value in
     * `TaskCollection.MESSAGES` (labapp/shared).
     */
    public static let messages = 120

    /** The fewest dismissals of the collecting task that must fall between the first and last message. */
    public static let minimumDismissals = 20
}

/** Counts what the receiver saw and checks it against `TaskRules`. */
public final class ReceiverTally: @unchecked Sendable {
    private let lock = NSLock()
    private var peerLinked = false
    private var counts: [Int: Int] = [:]
    private var damaged = 0
    private var arrivals: [Double] = []
    private var dismissals: [Double] = []
    private var endedEarly = 0

    public init() {}

    public func linked() {
        lock.withLock { peerLinked = true }
    }

    /** Counts `payload`, received `seconds` into the run, and says what it carried. */
    @discardableResult
    public func received(_ payload: Data, at seconds: Double) -> ReceivedPayload {
        let sequence = Payload.sequence(payload)
        let intact = Payload.intact(payload)
        lock.withLock {
            arrivals.append(seconds)
            if let sequence, intact {
                counts[sequence, default: 0] += 1
            } else {
                damaged += 1
            }
        }
        return ReceivedPayload(sequence: sequence, intact: intact)
    }

    /** Counts a removal of the collecting view, which cancels its task, `seconds` into the run. */
    public func dismissed(at seconds: Double) {
        lock.withLock { dismissals.append(seconds) }
    }

    /**
     * Counts an end of `receivedMessages` in the collecting task. An end that was not `cancelled` came
     * while the task still ran: a second collector (`AlreadyCollected`) or a closed node.
     */
    public func streamEnded(cancelled: Bool) {
        if !cancelled { lock.withLock { endedEarly += 1 } }
    }

    /** The dismissals between the first and the last received message. */
    public var dismissalsWhileReceiving: Int {
        lock.withLock {
            guard let first = arrivals.min(), let last = arrivals.max() else { return 0 }
            return dismissals.filter { $0 > first && $0 < last }.count
        }
    }

    /** Why the run failed; empty if it passed. */
    public func failures() -> [String] {
        let busy = dismissalsWhileReceiving
        return lock.withLock {
            var failures: [String] = []
            if !peerLinked { failures.append("no peer linked") }
            let expected = 0..<TaskRules.messages
            let missing = expected.filter { counts[$0] == nil }
            if !missing.isEmpty { failures.append("messages \(missing) of the peer never arrived") }
            let twice = counts.filter { $0.value > 1 }.keys.sorted()
            if !twice.isEmpty { failures.append("messages \(twice) of the peer arrived more than once") }
            let unexpected = counts.keys.filter { !expected.contains($0) }.sorted()
            if !unexpected.isEmpty { failures.append("unexpected messages \(unexpected) arrived") }
            if damaged > 0 { failures.append("\(damaged) received messages were damaged or unnumbered") }
            if endedEarly > 0 {
                failures.append("the message stream ended \(endedEarly) times while its task still ran")
            }
            if busy < TaskRules.minimumDismissals {
                failures.append(
                    "only \(busy) dismissals of the collecting task while messages arrived, "
                        + "expected at least \(TaskRules.minimumDismissals)"
                )
            }
            return failures
        }
    }
}

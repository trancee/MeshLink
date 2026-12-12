import Foundation
import MeshLinkKit

extension MeshLink: MeshNode {
    /// `state.value` as a `MeshNodeState`.
    public var currentState: MeshNodeState { MeshNodeState(state.value) }

    /// `state` as `MeshNodeState`s.
    public var stateUpdates: AsyncStream<MeshNodeState> { mapped(state) { MeshNodeState($0) } }

    /// `peers.value` as `MeshPeer`s.
    public var currentPeers: [MeshPeer] { peers.value.map(MeshPeer.init) }

    /// `peers` as `MeshPeer`s.
    public var peerUpdates: AsyncStream<[MeshPeer]> { mapped(peers) { $0.map(MeshPeer.init) } }

    /// `messages` as `MeshMessage`s, one per request from the app.
    public var receivedMessages: AsyncStream<MeshMessage> {
        let node = Unchecked(self)
        return demandMapped(
            open: { Unchecked(try node.value.__messageReceiver()) },
            next: { try await $0.value.__next() },
            close: { $0.value.__close() }
        ) { MeshMessage($0) }
    }

    /// `send(to:payload:options:)` in Swift types; `.rejected(.unknownPeer)` for an ID of no peer or message.
    public func send(_ payload: Data, to peer: MeshNodeID, options: MeshSendOptions) throws -> MeshSendResult {
        guard let nodeId = peer.nodeId else { return .rejected(.unknownPeer) }
        let sendOptions = SendOptions(directOnly: options.directOnly, readReceipt: options.readReceipt)
        return MeshSendResult(try send(to: nodeId, payload: payload.kotlinByteArray, options: sendOptions))
    }

    /// `broadcast(payload:hopLimit:)` in Swift types.
    public func broadcast(_ payload: Data, hopLimit: Int) throws -> MeshSendResult {
        MeshSendResult(try broadcast(payload: payload.kotlinByteArray, hopLimit: Int32(clamping: hopLimit)))
    }

    /// `diagnostics.export()` from the main actor: the JSON report to attach to a bug report. Under
    /// Swift 6 a main-actor caller can't await `diagnostics.export()` itself ("sending risks causing
    /// data races"); the export runs off the main actor, and a Kotlin `suspend` function is safe from any thread.
    @MainActor public func exportDiagnostics() async throws -> String {
        let diagnostics = Unchecked(self.diagnostics)
        return try await Task.detached { try await diagnostics.value.export() }.value
    }
}

// Follows a SKIE flow as an AsyncStream; ending the stream cancels the Kotlin collection. Collection
// runs off the main actor and maps each Kotlin element to a Sendable Swift value there. A flow that
// fails ends the stream as a flow that completes does.
func mapped<S: AsyncSequence, T: Sendable>(_ flow: S, _ transform: @escaping @Sendable (S.Element) -> T) -> AsyncStream<T> {
    let flow = Unchecked(flow)
    return AsyncStream { continuation in
        let task = Task.detached {
            defer { continuation.finish() }
            for try await element in flow.value { continuation.yield(transform(element)) }
        }
        continuation.onTermination = { _ in task.cancel() }
    }
}

// Taking a message sends its delivery receipt, so the stream takes one only when the app asks for
// one. A receiver returns every message it took, even to a cancelled task (MessageReceiver, ADR 0007);
// iterating the SKIE flow could drop a message after its receipt went. The first request opens the
// receiver, and the stream closes it when it ends, so another collector can open one.
func demandMapped<Receiver, Element, T: Sendable>(
    open: @escaping @Sendable () throws -> Receiver,
    next: @escaping @Sendable (Receiver) async throws -> Element?,
    close: @escaping @Sendable (Receiver) -> Void,
    _ transform: @escaping @Sendable (Element) -> T
) -> AsyncStream<T> {
    let pull = MessagePull(open: open, next: next, close: close, transform: transform)
    return AsyncStream(unfolding: pull.next, onCancel: pull.end)
}

// The lock guards the receiver's state and is never held across an await.
private final class MessagePull<Receiver, Element, T: Sendable>: @unchecked Sendable {
    private enum State {
        case unopened
        case open(Receiver)
        case ended
    }

    private let lock = NSLock()
    private var state = State.unopened
    private let open: @Sendable () throws -> Receiver
    private let take: @Sendable (Receiver) async throws -> Element?
    private let close: @Sendable (Receiver) -> Void
    private let transform: @Sendable (Element) -> T

    init(
        open: @escaping @Sendable () throws -> Receiver,
        next: @escaping @Sendable (Receiver) async throws -> Element?,
        close: @escaping @Sendable (Receiver) -> Void,
        transform: @escaping @Sendable (Element) -> T
    ) {
        self.open = open
        take = next
        self.close = close
        self.transform = transform
    }

    deinit { end() }

    @Sendable
    func next() async -> T? {
        guard !Task.isCancelled, let receiver = current() else {
            end()
            return nil
        }
        guard let element = try? await take(receiver) else {
            end()
            return nil
        }
        return transform(element)
    }

    @Sendable
    func end() {
        let ended: Receiver? = lock.withLock {
            defer { state = .ended }
            if case .open(let receiver) = state { return receiver }
            return nil
        }
        if let ended { close(ended) }
    }

    private func current() -> Receiver? {
        lock.withLock {
            switch state {
            case .open(let receiver):
                return receiver
            case .ended:
                return nil
            case .unopened:
                guard let receiver = try? open() else {
                    state = .ended
                    return nil
                }
                state = .open(receiver)
                return receiver
            }
        }
    }
}

// A Kotlin object handed to another task; SKIE flows and Kotlin suspend functions are safe from any thread.
private struct Unchecked<Value>: @unchecked Sendable {
    let value: Value
    init(_ value: Value) { self.value = value }
}

private extension Date {
    init(_ instant: KotlinInstant) {
        self.init(timeIntervalSince1970: Double(instant.toEpochMilliseconds()) / 1000)
    }
}

private extension MeshNodeID {
    init(_ nodeId: NodeId) {
        self.init(bytes: Data(nodeId.toByteArray()), nodeId: nodeId)
    }
}

private extension MeshNodeState {
    init(_ state: MeshState) {
        switch onEnum(of: state) {
        case .stopped: self = .stopped
        case .starting: self = .starting
        case .running(let running):
            self = .running(limitations: Set(running.limitations.compactMap { ($0 as? Limitation).map(MeshLimitation.init) }))
        case .blocked(let blocked):
            self = .blocked(requirements: Set(blocked.requirements.compactMap { ($0 as? Requirement).map(MeshRequirement.init) }))
        case .stopping: self = .stopping
        }
    }
}

private extension MeshRequirement {
    init(_ requirement: Requirement) {
        switch onEnum(of: requirement) {
        case .bluetoothOff: self = .bluetoothOff
        case .permissionDenied(let denied): self = .permissionDenied(denied.kind)
        case .unsupported: self = .unsupported
        case .radioInUse: self = .radioInUse
        case .identityUnavailable: self = .identityUnavailable
        }
    }
}

private extension MeshLimitation {
    init(_ limitation: Limitation) {
        switch onEnum(of: limitation) {
        case .centralOnly(let centralOnly): self = .centralOnly(centralOnly.reason)
        }
    }
}

private extension MeshPeer {
    init(_ peer: Peer) {
        let reachability: MeshReachability = switch onEnum(of: peer.reachability) {
        case .direct: .direct
        case .routed(let routed): .routed(hops: Int(routed.hops))
        }
        let proximity = peer.proximity.map {
            MeshProximity(rssi: $0.rssi?.doubleValue, bucket: $0.bucket, measuredAt: $0.measuredAt.map(Date.init))
        }
        self.init(id: MeshNodeID(peer.nodeId), reachability: reachability, secured: peer.secured, lastSeen: Date(peer.lastSeen), proximity: proximity)
    }
}

private extension MeshDeliveryStatus {
    init(_ status: DeliveryStatus) {
        switch onEnum(of: status) {
        case .queued: self = .queued
        case .held: self = .held
        case .sent: self = .sent
        case .delivered: self = .delivered
        case .read: self = .read
        case .expired: self = .expired
        case .failed(let failed): self = .failed(failed.reason)
        }
    }
}

private extension MeshSendResult {
    init(_ result: SendResult) {
        switch onEnum(of: result) {
        case .accepted(let accepted):
            nonisolated(unsafe) let message = accepted.message
            self = .accepted(MeshOutgoingMessage(
                to: message.to.map(MeshNodeID.init),
                status: { MeshDeliveryStatus(message.status.value) },
                statusUpdates: { mapped(message.status) { MeshDeliveryStatus($0) } }
            ))
        case .rejected(let rejected): self = .rejected(rejected.reason)
        }
    }
}

private extension MeshMessage {
    init(_ message: ReceivedMessage) {
        nonisolated(unsafe) let message = message
        self.init(
            sender: MeshNodeID(message.sender),
            payload: Data(message.payload),
            isBroadcast: message.broadcast,
            readReceiptRequested: message.readReceiptRequested,
            markRead: { message.markRead() }
        )
    }
}

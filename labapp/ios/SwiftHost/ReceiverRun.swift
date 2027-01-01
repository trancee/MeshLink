import CoreBluetooth
import Foundation
import MeshLink
import TaskLab

/**
 * One `swift-task-collection` run on the receiving iPhone (ticket 139). It starts a node through the Swift
 * API, shows the collecting view for a random 0.5-3 s and removes it, which cancels its `.task`, for a random
 * 0.1-1 s, until the run checks; then it writes `done` with what `TaskRules` found. With `grant=1` it only
 * starts an unsecured node, so iOS asks for Bluetooth, and shows the node's state.
 */
@MainActor
final class ReceiverRun: ObservableObject {
    @Published private(set) var status = "idle"
    @Published private(set) var bluetooth = ReceiverRun.authorization()
    /** Whether the collecting view is shown; each show is a new `cycle`. */
    @Published private(set) var showing = false
    @Published private(set) var cycle = 0
    private(set) var node: (any MeshNode)?

    private let tokens: [String]
    private let started = ProcessInfo.processInfo.systemUptime
    private let tally = ReceiverTally()
    private var recorder: Recorder!
    private var linked = false
    private var cancelledTakes = 0
    private var watchers: [Task<Void, Never>] = []

    private static let grantMesh = "meshlink-lab-grant"
    private static let closingSeconds = 15.0
    private static let shown = 0.5...3.0
    private static let hidden = 0.1...1.0

    init(tokens: [String]) {
        self.tokens = tokens
        let write = LabArguments.runID(tokens).map {
            ResultsFile.writer(folder: ReceiverRun.resultsFolder(), runID: $0)
        }
        recorder = Recorder(
            write: { [weak self] line in
                write?(line)
                Task { @MainActor in self?.status = line }
            },
            elapsedMilliseconds: { [started] in Int((ProcessInfo.processInfo.systemUptime - started) * 1_000) }
        )
    }

    /** Runs the grant mode or the scenario; call once, from the root view's `.task`. */
    func run() async {
        if tokens.contains("grant=1") { await grant() } else { await scenario() }
    }

    /** Takes messages until the view disappears, then records how the stream ended. */
    func collect(from node: any MeshNode, cycle: Int) async {
        var taken = 0
        for await message in node.receivedMessages {
            let cancelled = Task.isCancelled
            let payload = tally.received(message.payload, at: elapsed)
            taken += 1
            if cancelled { cancelledTakes += 1 }
            recorder.record("received", [
                "seq": payload.sequence.map(RecordValue.int) ?? .null, "bytes": .int(message.payload.count),
                "intact": .bool(payload.intact), "cycle": .int(cycle), "cancelled": .bool(cancelled),
            ])
        }
        let cancelled = Task.isCancelled
        tally.streamEnded(cancelled: cancelled)
        recorder.record("task_end", ["cycle": .int(cycle), "taken": .int(taken), "cancelled": .bool(cancelled)])
    }

    func refreshAuthorization() {
        bluetooth = Self.authorization()
    }

    private var elapsed: Double { ProcessInfo.processInfo.systemUptime - started }

    private func scenario() async {
        var failures: [String]
        do {
            let arguments = try LabArguments.parse(tokens)
            recordStart(arguments)
            let node = MeshLink.create(config: try config(arguments)) as any MeshNode
            self.node = node
            watch(node)
            try await node.start()
            let check = max(Double(arguments.duration) - Self.closingSeconds, Double(arguments.duration) / 2)
            await dismissCycles(until: check)
            failures = tally.failures()
            recorder.record("task_check", [
                "dismissals": .int(tally.dismissalsWhileReceiving), "cancelled_takes": .int(cancelledTakes),
            ])
            try await Task.sleep(nanoseconds: UInt64(max(0, Double(arguments.duration) - elapsed) * 1e9))
        } catch let error as LabArgumentsError {
            failures = [error.message]
        } catch {
            failures = [error.meshLink?.message ?? "\(error)"]
        }
        failures.forEach { recorder.record("error", ["message": .string($0)]) }
        recorder.record("done", ["result": .string(failures.isEmpty ? "pass" : "fail"), "failures": .strings(failures)])
        await end()
    }

    private func recordStart(_ arguments: LabArguments) {
        recorder.record("start", [
            "scenario": .string(LabArguments.scenario), "run": .string(arguments.run), "role": .string("any"),
            "peer": .string(arguments.peer), "mesh": .string(arguments.mesh),
            "profile": .string(arguments.profile.rawValue), "gated": .bool(arguments.meshKey != nil),
            "bearer": .string(arguments.gattOnly ? "gatt" : "any"), "duration_s": .int(arguments.duration),
            "app": .string("swift"),
        ])
    }

    private func config(_ arguments: LabArguments) throws -> MeshLinkConfig {
        try meshLinkConfig(preset: Preset.OfflineChat.shared, securityProfile: Self.profile(arguments.profile)) {
            $0.meshId = arguments.mesh
            $0.meshKey = arguments.meshKey?.kotlinByteArray
            $0.l2capUpgrade = !arguments.gattOnly
            $0.diagnostics.debug = true
            $0.diagnostics.platformLog = true
        }.build()
    }

    /** Records the node's states and its first peer; the receiver's role is not visible to Swift. */
    private func watch(_ node: any MeshNode) {
        watchers.append(Task { [weak self] in
            for await state in node.stateUpdates { self?.recorder.record("state", ["state": .string("\(state)")]) }
        })
        watchers.append(Task { [weak self] in
            for await peers in node.peerUpdates {
                guard let self, !self.linked, let peer = peers.first else { continue }
                self.linked = true
                self.tally.linked()
                self.recorder.record("link", [
                    "peer_node": .string(String(peer.id.description.prefix(16))), "role": .null,
                ])
            }
        })
    }

    private func dismissCycles(until check: Double) async {
        while elapsed < check {
            cycle += 1
            showing = true
            await sleep(Double.random(in: Self.shown))
            showing = false
            tally.dismissed(at: elapsed)
            recorder.record("dismiss", ["cycle": .int(cycle)])
            await sleep(Double.random(in: Self.hidden))
        }
    }

    private func grant() async {
        do {
            let config = try meshLinkConfig(
                preset: Preset.OfflineChat.shared, securityProfile: SecurityProfileUnsecured.shared
            ) { $0.meshId = Self.grantMesh }.build()
            let node = MeshLink.create(config: config) as any MeshNode
            self.node = node
            watchers.append(Task { [weak self] in
                for await state in node.stateUpdates { self?.status = "state=\(state)" }
            })
            try await node.start()
        } catch {
            status = "grant failed: \(error)"
        }
    }

    private func end() async {
        showing = false
        watchers.forEach { $0.cancel() }
        try? await node?.stop()
        node?.close()
    }

    private func sleep(_ seconds: Double) async {
        try? await Task.sleep(nanoseconds: UInt64(seconds * 1e9))
    }

    private static func profile(_ profile: LabProfile) -> SecurityProfile {
        switch profile {
        case .unsecured: return SecurityProfileUnsecured.shared
        case .classical: return SecurityProfileClassical.shared
        case .postQuantum: return SecurityProfilePostQuantum.shared
        }
    }

    private static func resultsFolder() -> URL {
        FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("results")
    }

    static func authorization() -> String {
        switch CBManager.authorization {
        case .allowedAlways: return "allowed_always"
        case .denied: return "denied"
        case .restricted: return "restricted"
        case .notDetermined: return "not_determined"
        @unknown default: return "unknown"
        }
    }
}

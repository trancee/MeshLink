import MeshLink
import SwiftUI
import UIKit

/// The Swift-only lab app (ticket 139): it links the `MeshLink` Swift package as a consumer app does and
/// collects `receivedMessages` in a SwiftUI `.task` that it keeps cancelling. It shows its latest status
/// line plus the app's Bluetooth authorization, which the grant UI test watches.
@main
struct SwiftLabHostApp: App {
    @StateObject private var run = ReceiverRun(tokens: CommandLine.arguments)

    var body: some Scene {
        WindowGroup {
            VStack(alignment: .leading, spacing: 16) {
                Text("MeshLink Swift lab").font(.headline)
                Text("\(run.status)\nbt_auth=\(run.bluetooth)")
                    .font(.body.monospaced())
                    .accessibilityIdentifier("status")
                if run.showing, let node = run.node {
                    Collector(run: run, node: node, cycle: run.cycle).id(run.cycle)
                }
                Spacer()
            }
            .padding()
            .task { await run.run() }
            .onAppear { UIApplication.shared.isIdleTimerDisabled = true }
            .onReceive(Timer.publish(every: 1, on: .main, in: .common).autoconnect()) { _ in
                run.refreshAuthorization()
            }
        }
    }
}

/// The view whose `.task` collects the messages; SwiftUI cancels that task when the view goes away.
private struct Collector: View {
    let run: ReceiverRun
    let node: any MeshNode
    let cycle: Int

    var body: some View {
        Text("collecting, cycle \(cycle)")
            .font(.body.monospaced())
            .task { await run.collect(from: node, cycle: cycle) }
    }
}

package ch.trancee.lab

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * The sender of `swift-task-collection` (ticket 139): sends [MESSAGES] numbered messages to the Swift lab
 * app on the other phone, [BURST] at a time every [INTERVAL], while that app keeps cancelling the SwiftUI
 * `.task` that collects them. Passes once every message is sent and delivered; `lab.py` then checks each one the
 * sender saw delivered reached the receiving app.
 */
internal class TaskCollection(
    node: MeshLink,
    args: LabArgs,
    recorder: Recorder,
) : LinkScenario(node, args, recorder) {
    override suspend fun CoroutineScope.exercise(peer: NodeId) {
        for (burst in 0 until BURSTS) {
            repeat(BURST) { traffic.send(this, peer, burst * BURST + it, SIZE) }
            if (burst < BURSTS - 1) delay(INTERVAL)
        }
    }

    override suspend fun check(peer: NodeId) {
        if (traffic.sent < MESSAGES) failures += "only ${traffic.sent} of $MESSAGES messages were sent before the check"
        failures += traffic.failures(expected = 0)
    }

    companion object {
        private const val BURSTS = 40
        private const val BURST = 3
        private const val SIZE = 1_024
        private val INTERVAL = 3.seconds

        /** The messages sent; Swift has the same value in `TaskRules.messages` (labapp/ios/TaskLab). */
        const val MESSAGES = BURSTS * BURST
    }
}

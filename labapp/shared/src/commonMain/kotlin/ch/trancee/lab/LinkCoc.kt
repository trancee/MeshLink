package ch.trancee.lab

import ch.trancee.meshlink.LinkSnapshot
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.internal.LinkRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The `link-coc` scenario. With `expect=coc` the link must switch to L2CAP CoC; the central then
 * drops the channel once, as a lost radio would, so the link closes, opens again and switches
 * again: one switch per link. With `expect=gatt`, on a phone pair without CoC, the link must stay on
 * GATT and never switch.
 */
internal class LinkCoc(
    node: MeshLink,
    args: LabArgs,
    recorder: Recorder,
) : LinkScenario(node, args, recorder) {
    private val expectsCoc = args.expectedBearer == LabArgs.COC

    override suspend fun CoroutineScope.exercise(peer: NodeId) {
        if (expectsCoc) {
            withTimeoutOrNull(SWITCH_WAIT) { while (watch.switched == 0) delay(POLL) }
            if (role == LinkRole.CENTRAL) {
                val dropped = node.linkLab.closeCocChannel(peer)
                record("drop_channel", "dropped" to dropped)
                if (!dropped) failures += "no CoC channel to drop"
            }
        }
        awaitCancellation()
    }

    override suspend fun check(peer: NodeId) {
        val bearer =
            node.diagnostics
                .snapshot()
                .links
                .firstOrNull()
                ?.bearer
        record("bearer", "bearer" to bearer?.name, "opened" to watch.opened, "switched" to watch.switched)
        if (expectsCoc) {
            if (watch.opened != 2) failures += "the link opened ${watch.opened} times, expected 2"
            if (watch.closed != 1) failures += "the link closed ${watch.closed} times, expected 1"
            if (watch.switched != watch.opened) failures += "${watch.switched} switches on ${watch.opened} links"
            if (bearer != LinkSnapshot.Bearer.L2capCoc) failures += "the link ended on $bearer"
        } else {
            if (watch.switched != 0) failures += "the link switched ${watch.switched} times on a GATT-only pair"
            if (watch.closed != 0) failures += "the link closed ${watch.closed} times"
            if (bearer != LinkSnapshot.Bearer.Gatt) failures += "the link ended on $bearer"
        }
    }

    private companion object {
        val SWITCH_WAIT = 30.seconds
        val POLL = 200.milliseconds
    }
}

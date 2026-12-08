package ch.trancee.meshlink.internal

import ch.trancee.meshlink.NodeId
import kotlin.time.Duration

/**
 * The peers a node keeps links to, which only the lab apps set (ticket 43): `null` keeps any peer.
 * Not thread-safe: the node reads and sets it on its serial dispatcher.
 */
internal class LinkAllowlist {
    var allowed: Set<NodeId>? = null

    private val refused = mutableMapOf<NodeId, LinkRefusals>()

    /** The links this node refused, by peer, since it was created. */
    val refusals: Map<NodeId, LinkRefusals> get() = refused.toMap()

    /**
     * Whether a link to [peer], up for [after], must close once its peer is known; a refusal is
     * counted in [refusals].
     */
    fun refuses(
        peer: NodeId,
        after: Duration,
    ): Boolean {
        if (allowed?.let { peer in it } != false) return false
        val before = refused[peer] ?: LinkRefusals(0, 0)
        refused[peer] = LinkRefusals(before.count + 1, maxOf(before.slowestMillis, after.inWholeMilliseconds))
        return true
    }
}

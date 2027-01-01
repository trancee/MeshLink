@file:OptIn(ExperimentalObjCRefinement::class)

package ch.trancee.meshlink.internal

import ch.trancee.meshlink.NODE_ID_BYTES
import ch.trancee.meshlink.NodeId
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlin.experimental.ExperimentalObjCRefinement
import kotlin.native.HiddenFromObjC

/**
 * What the lab apps read and force on a node's links (ticket 33): link-layer events the public
 * diagnostics don't show. It reads the running session's [links] on the node's [port] dispatcher.
 */
@HiddenFromObjC
public class LinkLab internal constructor(
    private val port: PlatformPort,
    private val links: StateFlow<Links?>,
    private val scanner: Scanner,
    private val identity: () -> NodeId?,
    private val allowlist: LinkAllowlist,
    private val labControls: LinkLabControls,
) {
    private val dispatcher = port.dispatcher

    /** Wakes the node's resolving-key announcer after [hastenResolvingKey]. */
    internal val hastened = Channel<Unit>(Channel.CONFLATED)

    /** This node's counts now; all zero but [LinkCounts.ownRotations] while it isn't running. */
    public suspend fun counts(): LinkCounts =
        withContext(dispatcher) {
            val session = links.value
            val connections = session?.connections.orEmpty()
            val ciphers = connections.mapNotNull { (peer, link) -> link.cipher?.let { peer to it } }
            LinkCounts(
                rekeysSent = ciphers.associate { (peer, cipher) -> peer to cipher.rekeysSent },
                rekeysReceived = ciphers.associate { (peer, cipher) -> peer to cipher.rekeysReceived },
                creditsGranted = connections.mapValues { (_, link) -> link.credits.creditsGranted },
                creditedRecords = connections.mapValues { (_, link) -> link.credits.recordsReceived },
                switchWakes = connections.mapValues { (_, link) -> link.credits.switchWakes },
                bytesSent = connections.mapValues { (_, link) -> link.bytesWritten },
                bytesReceived = connections.mapValues { (_, link) -> link.bytesRead },
                ownRotations = scanner.rotated,
                resolvingKeysAnnounced = session?.keys?.announcements ?: 0,
                resolvingKeysLearned = session?.keys?.learned ?: 0,
                refusals = allowlist.refusals,
            )
        }

    /**
     * Announces this node's next resolving key now and uses it one epoch later, instead of a day after
     * the start (spec "Resolving key update"). Returns `false` unless the node runs in a gated mesh.
     */
    public suspend fun hastenResolvingKey(): Boolean =
        withContext(dispatcher) {
            val keys = links.value?.keys
            keys?.hasten(port.clock.wallClockMillis())
            hastened.trySend(Unit)
            keys != null
        }

    /** This node's NodeId, or `null` until its first start loaded the installation identity. */
    public suspend fun nodeId(): NodeId? = withContext(dispatcher) { identity() }

    /**
     * Keeps links only to the peers in [allowed] from the next link on, or to any peer if `null`
     * (ticket 43: the lab forces a line). It holds across restarts.
     */
    public suspend fun restrictLinks(allowed: Set<NodeId>?): Unit =
        withContext(dispatcher) {
            allowlist.allowed = allowed?.toSet()
        }

    /**
     * Withholds, while [withhold] is set, every credit grant this node owes beyond each link's opening
     * window, so its peers stall once they spent the window (ticket 140); it holds across restarts.
     * Clearing it sends each kept link the grants it owes; a bearer switch drops those owed for the
     * old account (spec "Flow control").
     */
    public suspend fun withholdCredits(withhold: Boolean): Unit =
        withContext(dispatcher) {
            labControls.withholdingCredits = withhold
            val current = links.value ?: return@withContext
            for (connection in current.connections.values) connection.credits.release()?.let { connection.grant(it) }
        }

    /**
     * Makes this node, as central, wait [millis] after each link opens before it opens the peer's
     * L2CAP CoC channel (ticket 140), so its records stay on GATT credits meanwhile; 0 switches at
     * once. It holds across restarts.
     *
     * @throws IllegalArgumentException if [millis] is negative.
     */
    public suspend fun delayBearerSwitch(millis: Long) {
        require(millis >= 0) { "A bearer switch delay is not negative" }
        withContext(dispatcher) { labControls.bearerSwitchDelayMillis = millis }
    }

    /**
     * The NodeId that prints as [hex], for the lab's launch arguments (ticket 43).
     *
     * @throws IllegalArgumentException unless [hex] is 64 lowercase hex digits.
     */
    public fun nodeIdOf(hex: String): NodeId {
        require(nodeIdHex.matches(hex)) { "A NodeId is ${NODE_ID_BYTES * 2} lowercase hex digits" }
        return NodeId(hex.hexToByteArray())
    }

    /**
     * Disconnects the kept link to [peer] without a `CLOSE`, as if the radio lost it, so the nodes
     * link again (ticket 43). Returns `false` if there is no such link. CoreBluetooth gives an iOS
     * peripheral no call to end a central's connection: it closes only its own end, so drop from the
     * central or from an Android node.
     */
    public suspend fun dropLink(peer: NodeId): Boolean =
        withContext(dispatcher) {
            val connection = links.value?.let { it.connections[peer] } ?: return@withContext false
            connection.bearer.disconnect()
            true
        }

    /**
     * The L2CAP CoC channels and PSMs this node's radio holds now (ticket 137), whether or not the
     * node runs; all zero on a radio that doesn't count them.
     */
    public suspend fun channels(): LinkChannels =
        withContext(dispatcher) {
            val radio = port.radio
            val channels = if (radio is CountsChannels) radio.channels else RadioChannels.NONE
            LinkChannels(channels.open, channels.published)
        }

    /**
     * Disconnects the L2CAP CoC channel of the kept link to [peer], as if the radio lost it (spec
     * "Bearer switch"). Returns `false` if there is no such link or it doesn't run on a channel.
     */
    public suspend fun closeCocChannel(peer: NodeId): Boolean =
        withContext(dispatcher) {
            val connection = links.value?.let { it.connections[peer] }
            val channel = connection?.let { it.bearer.channel }
            channel?.disconnect()
            channel != null
        }
}

/**
 * A node's link-layer counts for the lab apps. [rekeysSent] and [rekeysReceived] hold each kept
 * link's `REKEY`s, by peer, since it opened; [creditsGranted] and [creditedRecords] hold each kept
 * GATT link's record credits this node granted and the credited records it received, until it
 * switches to CoC (spec "Flow control"); [switchWakes] holds each kept link's waits for a credit
 * that its bearer switch ended instead of a grant (ticket 140); [bytesSent] and [bytesReceived] hold each kept link's
 * record bytes this node wrote and read since it connected, handshake included, on either bearer
 * (ticket 62); [ownRotations] counts
 * advertisement rotations since the node was created; the resolving-key counts are the current
 * run's next keys this node announced and the keys its peers sent, in handshakes and updates, that
 * it stored; [refusals] holds, by peer, the links [LinkLab.restrictLinks] made this node close right
 * after their hello, since the node was created (ticket 43).
 */
public data class LinkCounts(
    public val rekeysSent: Map<NodeId, Int>,
    public val rekeysReceived: Map<NodeId, Int>,
    public val creditsGranted: Map<NodeId, Int>,
    public val creditedRecords: Map<NodeId, Int>,
    public val switchWakes: Map<NodeId, Int>,
    public val bytesSent: Map<NodeId, Long>,
    public val bytesReceived: Map<NodeId, Long>,
    public val ownRotations: Int,
    public val resolvingKeysAnnounced: Int,
    public val resolvingKeysLearned: Int,
    public val refusals: Map<NodeId, LinkRefusals>,
)

/**
 * The L2CAP CoC resources a node's radio holds (ticket 137): [open] channels the platform opened or
 * accepted and nobody closed yet, and [published] PSMs it assigned and nobody withdrew.
 */
public data class LinkChannels(
    public val open: Int,
    public val published: Int,
)

/**
 * The links to one peer that a node refused (ticket 43): [count] refusals, the slowest closing
 * [slowestMillis] after its link came up.
 */
public data class LinkRefusals(
    public val count: Int,
    public val slowestMillis: Long,
)

private val nodeIdHex = Regex("[0-9a-f]{${NODE_ID_BYTES * 2}}")

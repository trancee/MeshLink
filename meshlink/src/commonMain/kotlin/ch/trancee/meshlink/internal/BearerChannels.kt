package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.NodeId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Moves links to L2CAP CoC (spec "Bearer switch", D-49): the central opens a channel to the PSM
 * the peer offered and writes `BEARER_SWITCH`; the peripheral answers with its own on the
 * channel the central opened. Each end then reads the channel once the peer's switch arrives.
 */
internal class BearerChannels(
    private val diagnostics: DiagnosticsHub,
    private val inbound: LinkInbound,
    private val isBusy: (PeerHandle) -> Boolean,
    private val isKept: (LinkConnection) -> Boolean,
    private val labControls: LinkLabControls,
) {
    // The channels peers opened that no link has claimed yet, by peer.
    private val opened = MutableStateFlow<Map<PeerHandle, RadioStream>>(emptyMap())

    /** Keeps [channel] for its peer's link to claim; disconnects it if no link or another channel waits. */
    fun accept(channel: RadioStream) {
        val handle = channel.peer
        if (!isBusy(handle) || handle in opened.value) {
            channel.disconnect()
        } else {
            opened.value += handle to channel
        }
    }

    /**
     * Opens the channel [offer] names for central [connection] and switches to it, or reports why it
     * stayed on GATT; after the delay [labControls] may set.
     */
    suspend fun upgrade(
        connection: LinkConnection,
        id: NodeId,
        offer: ChannelOffer,
    ) {
        delay(labControls.bearerSwitchDelayMillis)
        when (val result = offer.link.openChannel(offer.psm)) {
            is RadioResult.Ok -> {
                switchTo(connection, result.value)
            }

            // A radio without L2CAP CoC was never going to switch: nothing fell back.
            is RadioResult.Failed -> {
                result.reason.fallbackReason()?.let {
                    diagnostics.report(DiagnosticEvent.BearerFallback(diagnostics.peer(id), it))
                }
            }
        }
    }

    /**
     * The peer's `BEARER_SWITCH` arrived on [connection]. A central reads its channel from now on. A
     * peripheral claims the channel the central opened, within `coc-accept-timeout`, and answers
     * with its own switch. A second switch, a switch from a peripheral first, or no channel
     * close the link with `PROTOCOL_ERROR`.
     */
    suspend fun switched(
        connection: LinkConnection,
        peer: NodeId,
    ) {
        val bearer = connection.bearer
        val ready =
            when {
                bearer.moved -> false
                connection.central -> bearer.channel != null
                else -> claim(connection)
            }
        if (ready) {
            bearer.moved = true
            connection.credits.receiving()
            diagnostics.report(DiagnosticEvent.BearerSwitched(diagnostics.peer(peer)))
        } else {
            connection.close(CloseReason.PROTOCOL_ERROR)
        }
    }

    /**
     * Reads [connection]'s channel until the link closes. A channel that ends first closes the link,
     * which counts as [LinkConnection.lost] if it was the peer's kept link; a channel whose peer
     * outran its unread-chunk bound fails with [StreamOverflowException], which the caller handles.
     */
    suspend fun read(
        connection: LinkConnection,
        channel: RadioStream,
    ) {
        val reader = RecordReader()
        channel
            .incoming
            .takeWhile { connection.reading }
            .collect { inbound.read(connection, reader, it, true) }
        if (connection.reading) {
            connection.lost = isKept(connection)
            connection.close(null)
        }
    }

    /** Disconnects any channel peripheral [connection]'s peer opened that it never claimed. */
    fun release(connection: LinkConnection) {
        val handle = connection.link.peer
        if (connection.central) return
        opened.value[handle]?.disconnect()
        opened.value -= handle
    }

    // A peripheral's switch: the central wrote its BEARER_SWITCH and grants no more on GATT, so
    // this end's own records until its switch go uncredited (D-49); its switch starts the channel's
    // credits (D-85).
    private suspend fun claim(connection: LinkConnection): Boolean {
        connection.credits.waive()
        val handle = connection.link.peer
        val channel = withTimeoutOrNull(Links.COC_ACCEPT_TIMEOUT_MILLIS) { opened.first { handle in it }[handle] }
        opened.value -= handle
        return channel != null && switchTo(connection, channel)
    }

    /**
     * Writes `BEARER_SWITCH` on [connection] and moves its writes to [channel]; disconnects it if the
     * link closed.
     */
    private suspend fun switchTo(
        connection: LinkConnection,
        channel: RadioStream,
    ): Boolean {
        connection.bearer.offer(channel)
        connection.send(LinkFrame.BearerSwitch)
        val switched = connection.bearer.channel === channel
        if (!switched) channel.disconnect()
        return switched
    }
}

/** The L2CAP CoC [psm] a central's [link] can open a channel to. */
internal class ChannelOffer(
    val link: CentralLink,
    val psm: Int,
)

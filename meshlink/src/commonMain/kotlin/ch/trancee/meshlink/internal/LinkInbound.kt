package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.DiagnosticEvent.BusyReply
import ch.trancee.meshlink.NodeId

/**
 * Reads a link's records: whole frames, reassembled streams and what each asks of [host], the node's
 * [Links]. Frames report to [admission]'s diagnostics; routed frames go to [mail]; neighbor lists to
 * [neighbors]; shuffles to [passive].
 */
internal class LinkInbound(
    private val clock: Clock,
    admission: LinkAdmission,
    private val mail: Mail,
    private val neighbors: NeighborLists,
    private val passive: PassiveView<*>,
    private val host: LinkHost,
) {
    private val policy = admission.policy
    private val keys = admission.handshakes?.keys
    private val diagnostics = admission.diagnostics

    /**
     * Handles the records in [chunk], read from the channel if [onChannel], else from GATT;
     * records on GATT after the peer's `BEARER_SWITCH` are dropped. Bytes [reader] can't frame
     * close the bearer.
     */
    suspend fun read(
        connection: LinkConnection,
        reader: RecordReader,
        chunk: ByteArray,
        onChannel: Boolean,
    ) {
        connection.bytesRead += chunk.size
        when (val records = reader.read(chunk)) {
            is Decoded.Invalid -> {
                println("[DEBUG-pe62] LinkInbound.kt:38 chunk=${chunk.size} read=${connection.bytesRead} channel=$onChannel")
                connection.close(null, CloseReason.PROTOCOL_ERROR)
            }

            is Decoded.Valid -> {
                val bearer = connection.bearer
                records.value.forEach { record ->
                    if (connection.reading && bearer.moved == onChannel) receive(connection, record)
                }
            }
        }
    }

    /**
     * Handles one record [body]: a fatal one, or one that fails to decrypt, closes the bearer; a
     * peer overdue its rekey is closed with `PROTOCOL_ERROR`. A credited record on GATT counts
     * toward this end's next grant until this end writes `BEARER_SWITCH` (spec "Flow control").
     */
    suspend fun receive(
        connection: LinkConnection,
        body: ByteArray,
    ) {
        val opened = connection.cipher.let { if (it == null) LinkCipher.Opened.Frame(body) else it.open(body) }
        connection.peer?.let { connection.lastSeen = clock.now() }
        when (opened) {
            is LinkCipher.Opened.Frame -> {
                // The responder's first encrypted record confirms it kept the link (D-83).
                connection.confirming?.let { id ->
                    connection.confirming = null
                    host.open(connection, id)
                }
                val counted = connection.crediting && connection.bearer.channel == null
                if (counted && Credits.credited(opened.bytes)) {
                    connection.credits.received()?.let { connection.send(LinkFrame.Credit(it)) }
                }
                dispatch(connection, opened.bytes)
            }

            LinkCipher.Opened.Failed -> {
                println("[DEBUG-pe62] LinkInbound.kt:76 failed size=${body.size} peer=${connection.peer != null} central=${connection.central} pending=${connection.pending != null} read=${connection.bytesRead}")
                connection.close(null, CloseReason.PROTOCOL_ERROR)
            }

            LinkCipher.Opened.Overdue -> {
                println("[DEBUG-pe62] LinkInbound.kt:80")
                connection.close(CloseReason.PROTOCOL_ERROR)
            }
        }
        if (host.isKept(connection)) host.publish()
    }

    /** Handles one whole frame: a record's, or a reassembled stream's. */
    private suspend fun dispatch(
        connection: LinkConnection,
        plain: ByteArray,
    ) {
        val decoded = LinkFrame.decode(plain)
        val pending = connection.pending
        when {
            decoded is Decoded.Valid -> {
                frame(connection, decoded.value)
            }

            // Before its handshake completes, a secured link accepts only HANDSHAKE, its fragments and CLOSE.
            pending != null -> {
                host.handshake(connection, pending.receive(null))
            }

            (decoded as Decoded.Invalid).error != DecodeError.UNKNOWN_TYPE -> {
                println("[DEBUG-pe62] LinkInbound.kt:104 error=${decoded.error} type=${plain[0].toInt() and BYTE_MASK} size=${plain.size} peer=${connection.peer != null}")
                connection.close(CloseReason.PROTOCOL_ERROR)
            }

            // An unknown link-local frame is dropped; a routed one is mail's once the link is open.
            (plain[0].toInt() and BYTE_MASK) < ROUTED_FIRST -> {
                diagnostics.report(DiagnosticEvent.UnknownLinkFrameDropped(plain[0].toInt() and BYTE_MASK))
            }

            else -> {
                connection.peer?.let { mail.received(it, plain) }
            }
        }
    }

    /**
     * Adds [fragment] to its stream: a whole frame is dispatched, a refused stream answered with
     * `BUSY`. A fatal error fails a running handshake, which reassembles at most one `HANDSHAKE`
     * frame's bytes, and otherwise closes the link with `PROTOCOL_ERROR`.
     */
    private suspend fun reassemble(
        connection: LinkConnection,
        fragment: LinkFrame.Fragment,
    ) {
        val pending = connection.pending
        val limit = if (pending == null) Reassembly.FRAME_MAX else LinkFrame.Handshake.FRAME_MAX
        when (val result = connection.reassembly.accept(fragment, limit)) {
            Reassembled.Waiting -> {}

            is Reassembled.Complete -> {
                dispatch(connection, result.frame)
            }

            is Reassembled.Refused -> {
                val reason = result.busy.reason
                diagnostics.report(BusyReply(BusyReply.Direction.Sent, reason.busyReason()))
                if (reason == BusyReason.LARGE_BUDGET) {
                    diagnostics.report(DiagnosticEvent.ReassemblyBudgetExhausted())
                }
                host.post(connection, result.busy)
            }

            Reassembled.Fatal -> {
                if (pending == null) {
                    println("[DEBUG-pe62] LinkInbound.kt:147")
                    connection.close(CloseReason.PROTOCOL_ERROR)
                } else {
                    host.handshake(connection, pending.receive(null))
                }
            }
        }
    }

    private suspend fun frame(
        connection: LinkConnection,
        frame: LinkFrame,
    ) {
        val pending = connection.pending
        when {
            frame is LinkFrame.Close -> {
                connection.received = frame.reason
                connection.close(null)
            }

            frame is LinkFrame.Fragment -> {
                reassemble(connection, frame)
            }

            pending != null -> {
                host.handshake(connection, pending.receive(frame))
            }

            frame is LinkFrame.Busy -> {
                diagnostics.report(BusyReply(BusyReply.Direction.Received, frame.reason.busyReason()))
                connection.refused(frame.streamId)
            }

            // Either end grants credits, never above the window (spec "Flow control").
            frame is LinkFrame.Credit -> {
                if (!connection.credits.grant(frame.credits)) {
                    println("[DEBUG-pe62] LinkInbound.kt:181 credits=${frame.credits}")
                    connection.close(CloseReason.PROTOCOL_ERROR)
                }
            }

            // Only a gated mesh's secured links learn keys; any other drops the frame
            // (spec "Resolving key update").
            frame is LinkFrame.ResolvingKeyUpdate -> {
                connection.peer?.let { keys?.learn(it, frame.next, clock.wallClockMillis()) }
            }

            frame is LinkFrame.PlainHello && connection.peer == null -> {
                hello(connection, frame)
            }

            else -> {
                other(connection, frame)
            }
        }
    }

    // An `unsecured` peer's `HELLO`: a version this node does not support is reported and refused.
    private suspend fun hello(
        connection: LinkConnection,
        frame: LinkFrame.PlainHello,
    ) {
        val reason = policy.checkHello(frame, connection.selected)
        if (reason == CloseReason.UNSUPPORTED_VERSION) {
            diagnostics.report(DiagnosticEvent.ProtocolVersionRejected(frame.version))
        }
        if (reason != null) return connection.close(reason)
        if (connection.selected == null) connection.send(policy.hello(frame.version))
        host.open(connection, NodeId(frame.nodeId))
    }

    /**
     * A frame the rules above don't cover. `BEARER_SWITCH` on an open link moves it (spec "Bearer
     * switch"). A kept link's `NEIGHBOR_LIST` is its peer's latest (spec "Neighbor list"); an open
     * link answers a `SHUFFLE` with a `SHUFFLE_REPLY` sampled before it merges the entries, and
     * merges a `SHUFFLE_REPLY`'s (spec "Shuffle"). An open link's `IHAVE`, `GRAFT` and `PRUNE` go to
     * the broadcast tree (spec "Plumtree"). A `REKEY` was already applied by the cipher, and an
     * `Unsecured` link drops it as an unknown link-local frame (D-48); anything else closes the
     * link with `PROTOCOL_ERROR`.
     */
    private suspend fun other(
        connection: LinkConnection,
        frame: LinkFrame,
    ) {
        val peer = connection.peer
        if (peer != null && peered(connection, peer, frame)) return
        when {
            frame != LinkFrame.Rekey -> {
                println("[DEBUG-pe62] LinkInbound.kt:231 frame=${frame::class.simpleName} peer=${connection.peer != null} central=${connection.central}")
                connection.close(CloseReason.PROTOCOL_ERROR)
            }

            connection.cipher == null -> {
                diagnostics.report(DiagnosticEvent.UnknownLinkFrameDropped(frame.encode()[0].toInt()))
            }
        }
    }

    // Handles a frame only an open link to a known peer carries; false when [frame] is none of them.
    private suspend fun peered(
        connection: LinkConnection,
        peer: NodeId,
        frame: LinkFrame,
    ): Boolean {
        when (frame) {
            is LinkFrame.NeighborList -> {
                if (host.isKept(connection)) neighbors.received(peer, frame)
            }

            is LinkFrame.Shuffle -> {
                host.post(connection, LinkFrame.ShuffleReply(passive.sample()))
                passive.merge(frame.entries)
            }

            is LinkFrame.ShuffleReply -> {
                passive.merge(frame.entries)
            }

            is LinkFrame.Plumtree -> {
                mail.plumtree(peer, frame)
            }

            LinkFrame.BearerSwitch -> {
                host.switched(connection, peer)
            }

            else -> {
                return false
            }
        }
        return true
    }
}

/** What a link's [LinkInbound] asks of the node's [Links]. */
internal interface LinkHost {
    /** Whether [connection] is its peer's kept link. */
    fun isKept(connection: LinkConnection): Boolean

    /** Lists the node's linked peers again. */
    fun publish()

    /** Does what a secured handshake [step] on [connection] asks. */
    suspend fun handshake(
        connection: LinkConnection,
        step: HandshakeStep,
    )

    /** Opens [connection] to peer [id] once its hellos or handshake complete. */
    suspend fun open(
        connection: LinkConnection,
        id: NodeId,
    )

    /** Sends [frame] on [connection] apart from the caller. */
    fun post(
        connection: LinkConnection,
        frame: LinkFrame,
    )

    /** The [peer]'s `BEARER_SWITCH` arrived on [connection]. */
    suspend fun switched(
        connection: LinkConnection,
        peer: NodeId,
    )
}

/**
 * The first routed frame type: unicast `0x40`–`0x7F` and flood `0x80`–`0xBF` (spec "Routing");
 * `0xC0` and above are reserved and close the link before this check.
 */
private const val ROUTED_FIRST = 0x40

package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.DiagnosticEvent.BusyReply
import ch.trancee.meshlink.DiagnosticEvent.LinkOpened
import ch.trancee.meshlink.LinkSnapshot
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.Peer
import ch.trancee.meshlink.Proximity
import ch.trancee.meshlink.Reachability
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Instant

/**
 * A running node's links (spec "Version selection", "Unsecured link", "Link handshake", "Keep one
 * link per neighbor", "Close"): opens a link to each candidate as central, accepts the links peers
 * open, keeps one link per NodeId and lists every linked peer in [roster]. A link opens with
 * `PLAIN_HELLO`s in `unsecured`, or with a Noise handshake and encrypted records once
 * [LinkAdmission.handshakes] is set. Each kept link writes the messages [mail] has for its peer and
 * hands it the routed frames it receives. A frame larger than one record travels as `FRAGMENT`s;
 * every link reassembles within the node's shared large-stream [budget] (spec "Fragments"). With
 * [LinkAdmission.coc], each kept link this node opens to a peer that offers a PSM moves to L2CAP CoC
 * (spec "Bearer switch"). Its [Views] bound the bearers it dials and accepts to the budget
 * [links] gives, and it shuffles its [PassiveView] with its peers (spec "Shuffle").
 *
 * Every link runs in [scope] and ends with it, sending `CLOSE` `SHUTTING_DOWN`. Not thread-safe: the
 * node calls it, and runs [scope], on its serial dispatcher.
 */
internal class Links(
    port: PlatformPort,
    admission: LinkAdmission,
    private val scope: CoroutineScope,
    private val roster: Roster,
    private val mail: Mail,
    private val links: () -> Int,
) {
    private val clock = port.clock
    private val policy = admission.policy
    private val handshakes = admission.handshakes
    private val keys = handshakes?.keys
    private val diagnostics = admission.diagnostics
    private val limits = LinkLimits(port.radio, diagnostics)
    private val coc = admission.coc

    private val mutableRoles = MutableStateFlow<Map<NodeId, LinkRole>>(emptyMap())

    /** The proximity of each kept link's peer, which the scanner's sightings feed. */
    val proximities = Proximities(clock, scope, ::publish)

    /** This node's neighbor lists, sent on every kept link (spec "Neighbor list"). */
    val neighbors = NeighborLists(clock, scope) { list -> table.values.toList().forEach { post(it, list) } }

    /** The peer of each kept link, by its handle. */
    val handles: Map<PeerHandle, NodeId>
        get() = table.entries.associate { (id, connection) -> connection.link.peer to id }

    /** This node's role on each kept link; for the lab apps. */
    val roles: StateFlow<Map<NodeId, LinkRole>> = mutableRoles.asStateFlow()

    private val budget = ReassemblyBudget()
    private val inbound = Inbound()
    private val channels = Channels()
    private val table = mutableMapOf<NodeId, Link>()
    private val busy = mutableMapOf<PeerHandle, Int>()

    // Peers whose link closed with DUPLICATE_LINK while their other link was still opening.
    private val kept = mutableMapOf<NodeId, Peer>()
    private var opening = 0

    // The latest candidates and how to vet them, which a closed link's slot dials again.
    private var candidates = emptyMap<PeerHandle, Candidate>()
    private var vet: (PeerHandle, ByteArray?) -> Boolean = { _, _ -> false }
    private var dialing: PeerHandle? = null

    // The kept links, and how the node frees one to make room: a cool-down, then CLOSE NORMAL.
    private val linked: () -> Map<NodeId, Link> = { table.toMap() }
    private val free: (Link) -> Unit = { connection ->
        views.backoff.coolDown(connection.link.peer)
        scope.launch { connection.close(CloseReason.NORMAL) }
    }
    private val views = Views(clock, port.random, neighbors, linked, links, free)
    private val passive = PassiveView(port.random, neighbors, links, linked)

    init {
        scope.launch { passive.shuffle(::post) }
        scope.launch { views.diversify { connectTo(candidates, vet) } }
    }

    /**
     * Adds the identifiers of [candidates] to the passive view and, unless a dial is in flight, opens
     * a link as central to the one the [Views] pick among those that have no link and no link opening,
     * unless they refused this node for their link cap (spec "Connect retries and link caps"), and
     * tells the [Views] how the dial ended. The next dial follows once the link opens or the dial
     * fails. An identifier-less candidate, without an advertisement, links only if [vet] accepts the
     * advertisement its capability record carries, or `null` when the connect or the read fails.
     */
    fun connectTo(
        candidates: Map<PeerHandle, Candidate>,
        vet: (PeerHandle, ByteArray?) -> Boolean,
    ) {
        this.candidates = candidates
        this.vet = vet
        passive.merge(candidates.values.mapNotNull { it.advertisement?.resolvableTag })
        // A node over its budget since its density class went down frees a link like a full one.
        views.held(busy.values.sum(), scope)
        if (dialing != null) return
        val dialable = limits.dialable(candidates.keys).filter { it !in busy }
        val handle = views.dial(dialable, candidates, busy.values.sum()) ?: return
        dialing = handle
        val identified = candidates.getValue(handle).advertisement != null
        val vetting: ((ByteArray?) -> Boolean)? =
            if (identified) null else { advertisement -> vet(handle, advertisement) }
        track(handle) {
            try {
                views.dialed(handle, central(handle, vetting))
            } finally {
                if (dialing === handle) dialing = null
            }
        }
    }

    /**
     * Accepts the link a peer opened in [event] unless the node holds its link budget ([Views.accepts])
     * or the radio its peripheral link cap, and
     * the L2CAP CoC channel a peer opened to switch to; reconnects as central after a transient loss of
     * a central link. Other events need nothing.
     */
    fun accept(event: RadioEvent) {
        when (event) {
            is RadioEvent.Connected -> {
                val link = event.link
                val within = views.accepts(busy.values.sum())
                if (!within) diagnostics.report(DiagnosticEvent.LinkCapReached(links()))
                if (!within || !limits.admit()) {
                    scope.launch { limits.refuse(link) }
                } else {
                    track(link.peer) {
                        try {
                            serve(link, null, policy.versions, null)
                        } finally {
                            limits.released()
                        }
                    }
                }
            }

            is RadioEvent.Disconnected -> {
                limits.lost(event)?.let { handle -> track(handle) { central(handle) } }
            }

            is RadioEvent.ChannelOpened -> {
                channels.accept(event.channel)
            }

            else -> {}
        }
    }

    /** The kept links, each past its hellos, for a diagnostics snapshot. */
    val snapshots: List<LinkSnapshot>
        get() =
            table.map { (id, connection) ->
                val bearer =
                    if (connection.bearer.channel == null) LinkSnapshot.Bearer.Gatt else LinkSnapshot.Bearer.L2capCoc
                val role = if (connection.central) LinkOpened.Role.Central else LinkOpened.Role.Peripheral
                val link = connection.link
                LinkSnapshot(diagnostics.peer(id), bearer, link.phy?.let(::phy), link.attMtu, role)
            }

    /** Sends this node's [next] resolving key on every kept link (spec "Resolving key update"). */
    fun announce(next: ResolvingKey) {
        table.values.toList().forEach { post(it, LinkFrame.ResolvingKeyUpdate(next)) }
    }

    /**
     * Sends [frame] on [connection] apart from the caller: a peripheral's frame waits for credits, which
     * its link's reader must stay free to read (spec "Flow control").
     */
    private fun post(
        connection: Link,
        frame: LinkFrame,
    ) {
        scope.launch { connection.send(frame) }
    }

    /**
     * Runs [block] for [handle] and counts it against the link budget until it ends, which frees
     * the slot for the next dial. The [Views] free a link once the node has held its whole budget for
     * a while.
     */
    private fun track(
        handle: PeerHandle,
        block: suspend () -> Unit,
    ) {
        busy[handle] = (busy[handle] ?: 0) + 1
        views.held(busy.values.sum(), scope)
        scope.launch {
            try {
                block()
            } finally {
                busy.decrement(handle)
                views.held(busy.values.sum(), scope)
            }
            connectTo(candidates, vet)
        }
    }

    /**
     * Links as central to [handle] once [vet], if any, accepts the advertisement in its capability
     * record. Returns whether the link was kept.
     */
    private suspend fun central(
        handle: PeerHandle,
        vet: ((ByteArray?) -> Boolean)? = null,
    ): Boolean {
        val link = limits.connect(handle)
        if (link == null) {
            vet?.invoke(null)
            return false
        }
        // The selected version and the record, whose versions a secured handshake binds.
        var selection: Pair<Int, CapabilityRecord>? = null
        try {
            val record =
                (link.readCapability() as? RadioResult.Ok)
                    ?.let { CapabilityRecord.decode(it.value) as? Decoded.Valid }
                    ?.value
            val vetted = vet?.invoke(record?.advertisement) != false
            selection = record?.takeIf { vetted }?.let { policy.select(it, diagnostics) }
        } finally {
            if (selection == null) link.disconnect()
        }
        val connection =
            selection?.let { (version, record) ->
                val offer = record.l2capPsm?.takeIf { coc }?.let { ChannelOffer(link, it) }
                serve(link, version, record.versions, offer)
            }
        if (connection != null && connection.peer == null && connection.received == CloseReason.RESOURCE_LIMIT) {
            limits.refusedBy(handle)
        }
        // A kept link whose channel was lost links again, like a transient loss (spec "Bearer switch").
        if (connection?.lost == true) track(handle) { central(handle) }
        return connection?.peer != null
    }

    /**
     * Runs [link] until it closes: as central once it chose [selected] from the peripheral's
     * capability record [versions], and switches to the channel the record may [offer]; as
     * peripheral if [selected] is `null`. Returns the link.
     */
    private suspend fun serve(
        link: RadioLink,
        selected: Int?,
        versions: List<Int>,
        offer: ChannelOffer?,
    ) = coroutineScope {
        val secure = handshakes?.link(link.peer, versions)
        val connection = Link(link, selected, secure, Reassembly(budget, clock), clock, offer)
        opening++
        val timer =
            launch {
                delay(HANDSHAKE_TIMEOUT_MILLIS)
                connection.pending?.timedOut()
                connection.close(null)
            }
        // Writes mail's messages for the peer once this is its kept link. A refused write means the
        // link is closing or broken; serve cancels the pump when it ends.
        val pump =
            launch {
                val id = connection.chosen.await()
                while (connection.deliver(mail.next(id))) continue
                awaitCancellation()
            }
        // Rekeys the sending direction on time once the link is secured (spec "Rekey").
        val rekeys = launch { connection.rekeyOnTime() }
        try {
            when {
                selected == null -> Unit
                connection.secure == null -> connection.send(policy.hello(selected))
                else -> handshake(connection, connection.secure.start(selected))
            }
            val reader = RecordReader()
            // Reads GATT until the link closes or the peer's BEARER_SWITCH moves it to CoC.
            link.incoming.firstOrNull { chunk ->
                // An open link's central counts each notification and grants credits back until it
                // switches (spec "Flow control").
                val counted = connection.peer != null && connection.bearer.channel == null
                inbound.read(connection, reader, chunk, onChannel = false)
                connection.credits.notified(counted)?.let { connection.send(LinkFrame.Credit(it)) }
                if (connection.peer != null) timer.cancel()
                !connection.reading || connection.bearer.moved
            }
            val channel = connection.bearer.incoming
            if (connection.reading && channel != null) channels.read(connection, channel)
        } catch (exception: CancellationException) {
            withContext(NonCancellable) { connection.close(CloseReason.SHUTTING_DOWN) }
            throw exception
        } finally {
            timer.cancel()
            pump.cancel()
            rekeys.cancel()
            release(connection)
        }
        connection
    }

    /** Reads a link's records: whole frames, reassembled streams and what each asks of [Links]. */
    private inner class Inbound {
        /**
         * Handles the records in [chunk], read from the channel if [onChannel], else from GATT;
         * records on GATT after the peer's `BEARER_SWITCH` are dropped. Bytes [reader] can't frame
         * close the bearer.
         */
        suspend fun read(
            connection: Link,
            reader: RecordReader,
            chunk: ByteArray,
            onChannel: Boolean,
        ) {
            when (val records = reader.read(chunk)) {
                is Decoded.Invalid -> {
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
         * peer overdue its rekey is closed with `PROTOCOL_ERROR`.
         */
        suspend fun receive(
            connection: Link,
            body: ByteArray,
        ) {
            val opened = connection.cipher.let { if (it == null) LinkCipher.Opened.Frame(body) else it.open(body) }
            connection.peer?.let { connection.lastSeen = clock.now() }
            when (opened) {
                is LinkCipher.Opened.Frame -> dispatch(connection, opened.bytes)
                LinkCipher.Opened.Failed -> connection.close(null, CloseReason.PROTOCOL_ERROR)
                LinkCipher.Opened.Overdue -> connection.close(CloseReason.PROTOCOL_ERROR)
            }
            if (table[connection.peer] === connection) publish()
        }

        /** Handles one whole frame: a record's, or a reassembled stream's. */
        private suspend fun dispatch(
            connection: Link,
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
                    handshake(connection, pending.receive(null))
                }

                (decoded as Decoded.Invalid).error != DecodeError.UNKNOWN_TYPE -> {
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
            connection: Link,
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
                    post(connection, result.busy)
                }

                Reassembled.Fatal -> {
                    if (pending == null) {
                        connection.close(CloseReason.PROTOCOL_ERROR)
                    } else {
                        handshake(connection, pending.receive(null))
                    }
                }
            }
        }

        private suspend fun frame(
            connection: Link,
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
                    handshake(connection, pending.receive(frame))
                }

                frame is LinkFrame.Busy -> {
                    diagnostics.report(BusyReply(BusyReply.Direction.Received, frame.reason.busyReason()))
                    connection.refused(frame.streamId)
                }

                // Only a central grants credits, and never above the window (spec "Flow control").
                frame is LinkFrame.Credit -> {
                    if (!connection.credits.grant(frame.credits)) connection.close(CloseReason.PROTOCOL_ERROR)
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
            connection: Link,
            frame: LinkFrame.PlainHello,
        ) {
            val reason = policy.checkHello(frame, connection.selected)
            if (reason == CloseReason.UNSUPPORTED_VERSION) {
                diagnostics.report(DiagnosticEvent.ProtocolVersionRejected(frame.version))
            }
            if (reason != null) return connection.close(reason)
            if (connection.selected == null) connection.send(policy.hello(frame.version))
            open(connection, NodeId(frame.nodeId))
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
            connection: Link,
            frame: LinkFrame,
        ) {
            val peer = connection.peer
            if (peer != null && peered(connection, peer, frame)) return
            when {
                frame != LinkFrame.Rekey -> {
                    connection.close(CloseReason.PROTOCOL_ERROR)
                }

                connection.cipher == null -> {
                    diagnostics.report(DiagnosticEvent.UnknownLinkFrameDropped(frame.encode()[0].toInt()))
                }
            }
        }

        // Handles a frame only an open link to a known peer carries; false when [frame] is none of them.
        private suspend fun peered(
            connection: Link,
            peer: NodeId,
            frame: LinkFrame,
        ): Boolean {
            when (frame) {
                is LinkFrame.NeighborList -> {
                    if (table[peer] === connection) neighbors.received(peer, frame)
                }

                is LinkFrame.Shuffle -> {
                    post(connection, LinkFrame.ShuffleReply(passive.sample()))
                    passive.merge(frame.entries)
                }

                is LinkFrame.ShuffleReply -> {
                    passive.merge(frame.entries)
                }

                is LinkFrame.CatchUp, is LinkFrame.Ihave, is LinkFrame.Graft, LinkFrame.Prune -> {
                    mail.plumtree(peer, frame)
                }

                LinkFrame.BearerSwitch -> {
                    channels.switched(connection, peer)
                }

                else -> {
                    return false
                }
            }
            return true
        }
    }

    /**
     * Moves links to L2CAP CoC (spec "Bearer switch", D-49): the central opens a channel to the PSM
     * the peer offered and writes `BEARER_SWITCH`; the peripheral answers with its own on the
     * channel the central opened. Each end then reads the channel once the peer's switch arrives.
     */
    private inner class Channels {
        // The channels peers opened that no link has claimed yet, by peer.
        private val opened = MutableStateFlow<Map<PeerHandle, RadioStream>>(emptyMap())

        /** Keeps [channel] for its peer's link to claim; disconnects it if no link or another channel waits. */
        fun accept(channel: RadioStream) {
            val handle = channel.peer
            if (handle !in busy || handle in opened.value) {
                channel.disconnect()
            } else {
                opened.value += handle to channel
            }
        }

        /**
         * Opens the channel [offer] names for central [connection] and switches to it, or reports why it
         * stayed on GATT.
         */
        suspend fun upgrade(
            connection: Link,
            id: NodeId,
            offer: ChannelOffer,
        ) {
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
            connection: Link,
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
                diagnostics.report(DiagnosticEvent.BearerSwitched(diagnostics.peer(peer)))
            } else {
                connection.close(CloseReason.PROTOCOL_ERROR)
            }
        }

        /**
         * Reads [connection]'s channel until the link closes. A channel that ends first closes the link,
         * which counts as [Link.lost] if it was the peer's kept link.
         */
        suspend fun read(
            connection: Link,
            channel: RadioStream,
        ) {
            val reader = RecordReader()
            channel
                .incoming
                .takeWhile { connection.reading }
                .collect { inbound.read(connection, reader, it, true) }
            if (connection.reading) {
                connection.lost = table[connection.peer] === connection
                connection.close(null)
            }
        }

        /** Disconnects any channel peripheral [connection]'s peer opened that it never claimed. */
        fun release(connection: Link) {
            val handle = connection.link.peer
            if (connection.central) return
            opened.value[handle]?.disconnect()
            opened.value -= handle
        }

        // A peripheral's switch: the central sent its last credit-counted notification, so this
        // end's own notifications until its switch go uncredited (D-49).
        private suspend fun claim(connection: Link): Boolean {
            connection.credits.waive()
            val handle = connection.link.peer
            val channel = withTimeoutOrNull(COC_ACCEPT_TIMEOUT_MILLIS) { opened.first { handle in it }[handle] }
            opened.value -= handle
            return channel != null && switchTo(connection, channel)
        }

        /**
         * Writes `BEARER_SWITCH` on [connection] and moves its writes to [channel]; disconnects it if the
         * link closed.
         */
        private suspend fun switchTo(
            connection: Link,
            channel: RadioStream,
        ): Boolean {
            connection.bearer.offer(channel)
            connection.send(LinkFrame.BearerSwitch)
            val switched = connection.bearer.channel === channel
            if (!switched) channel.disconnect()
            return switched
        }
    }

    /** Does what a secured handshake [step] on [connection] asks. */
    private suspend fun handshake(
        connection: Link,
        step: HandshakeStep,
    ) {
        when (step) {
            is HandshakeStep.Send -> {
                connection.send(step.frame)
            }

            is HandshakeStep.Complete -> {
                step.reply?.let { connection.send(it) }
                connection.secured(LinkCipher(step.transport, clock))
                val peer = step.peer ?: return connection.close(CloseReason.HANDSHAKE_FAILED)
                // The first encrypted frame (spec "RESOLVING_KEY_UPDATE"): started here, it takes the
                // fair write lock before open's frames; it may wait there for credit this loop reads.
                keys?.next?.let { next ->
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        connection.send(LinkFrame.ResolvingKeyUpdate(next))
                    }
                }
                open(connection, peer)
            }

            HandshakeStep.Failed -> {
                connection.close(CloseReason.HANDSHAKE_FAILED)
            }

            HandshakeStep.Unsupported -> {
                connection.close(CloseReason.UNSUPPORTED_VERSION)
            }

            HandshakeStep.Dropped -> {
                connection.close(null)
            }
        }
    }

    private suspend fun open(
        connection: Link,
        id: NodeId,
    ) {
        connection.peer = id
        connection.lastSeen = clock.now()
        val role = if (connection.central) LinkOpened.Role.Central else LinkOpened.Role.Peripheral
        diagnostics.report(DiagnosticEvent.LinkOpened(diagnostics.peer(id), role, connection.link.attMtu))
        if (connection.central && dialing === connection.link.peer) {
            dialing = null
            views.kept(connection.link.peer, id, busy.values.sum())
            scope.launch { connectTo(candidates, vet) }
        }
        opening--
        kept.remove(id)
        val catchUp = mail.linked(id)
        val other = table[id]
        // Both ends keep the link whose central has the lower NodeId; same direction keeps the first.
        val ownCentral = policy.keepsOwnCentral(id.toByteArray())
        val keepNew = other == null || (other.central != connection.central && connection.central == ownCentral)
        if (keepNew) {
            table[id] = connection
            proximities.linked(id, connection.link.peer, (connection.link as? CentralLink)?.let { it::readRssi })
            connection.chosen.complete(id)
            neighbors.changed()
            // Each kept link opens with one CATCH_UP; a link closed as duplicate sends none (spec "Catch-up").
            scope.launch { connection.send(catchUp) }
        }
        // The loser's CLOSE may wait for a message write; closing it apart keeps this link reading.
        // The loser drains until the peer's CLOSE, at most DRAIN_TIMEOUT_MILLIS (spec "Duplicate links").
        val loser = if (keepNew) other else connection
        connection.offer?.takeIf { keepNew }?.let { scope.launch { channels.upgrade(connection, id, it) } }
        loser?.let {
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                it.close(CloseReason.DUPLICATE_LINK)
                delay(DRAIN_TIMEOUT_MILLIS)
                it.close(null)
            }
        }
        // A closing link sends no grant, so only a kept central link grants the window.
        if (connection.central) connection.send(LinkFrame.Credit(Credits.WINDOW))
    }

    private fun release(connection: Link) {
        connection.credits.stop()
        channels.release(connection)
        connection.secure?.end()
        connection.cipher?.destroy()
        connection.reassembly.clear()
        val id = connection.peer
        if (id == null) opening--
        id?.let {
            val lost = connection.ended == null
            val code = if (lost) connection.link.platformCode else null
            val reason = connection.ended.closedReason()
            val closed = DiagnosticEvent.LinkClosed(diagnostics.peer(it), reason, connection.byPeer, code)
            diagnostics.report(closed)
        }
        if (id != null && table[id] === connection) {
            table.remove(id)
            mail.unlinked(id)
            neighbors.unlinked(id)
            neighbors.changed()
            // A peer that closed its kept link isn't dialed again for a while, whatever the reason.
            if (connection.received != null) views.backoff.coolDown(connection.link.peer)
            if (connection.received == CloseReason.DUPLICATE_LINK) kept[id] = connection.toPeer(id, proximities.of(id))
            proximities.unlinked(id)
        }
        publish()
    }

    private fun publish() {
        if (opening == 0) kept.clear()
        val listed = table.map { (id, connection) -> connection.toPeer(id, proximities.of(id)) } + kept.values
        mutableRoles.value =
            table.mapValues { (_, connection) -> if (connection.central) LinkRole.CENTRAL else LinkRole.PERIPHERAL }
        roster.direct(listed)
    }

    /** One link and what this node knows about it. */
    private class Link(
        val link: RadioLink,
        /** The version this node chose as central, or `null` as peripheral. */
        val selected: Int?,
        /** The link's handshake in a secured profile, or `null` in `unsecured`. */
        val secure: LinkHandshake?,
        val reassembly: Reassembly,
        private val clock: Clock,
        /** The channel a central's peer offers, or `null`. */
        val offer: ChannelOffer?,
    ) {
        val central: Boolean get() = selected != null
        var peer: NodeId? = null

        /** The handshake while it runs: until the peer is known, once the link is secured. */
        val pending: LinkHandshake? get() = secure?.takeIf { peer == null }

        /** Encrypts and decrypts every record once the handshake completes. */
        var cipher: LinkCipher? = null
            private set
        private val keyed = CompletableDeferred<LinkCipher>()
        var lastSeen: Instant = Instant.fromEpochMilliseconds(0)
        var received: CloseReason? = null
        private var closing = false

        /** Why the link closed, set by its first close: the peer's reason, else this node's; `null` if lost. */
        var ended: CloseReason? = null
            private set

        /** Whether the peer closed the link, set by its first close. */
        var byPeer = false
            private set

        // Closed as a duplicate: still reading the peer's frames until its CLOSE or the timeout.
        private var draining = false

        /** Whether the peer's frames are still read: until this link closes, or ends its drain. */
        val reading: Boolean get() = !closing || draining

        /** Completes with the peer's NodeId once this is the peer's kept link. */
        val chosen = CompletableDeferred<NodeId>()

        /** The link's GATT notification credits (spec "Flow control"). */
        val credits = Credits(peripheral = !central)

        /** Where the link's records travel: GATT, then L2CAP CoC once switched (spec "Bearer switch"). */
        val bearer = Bearer(link, credits)

        /** Whether the peer's kept link ended as its channel did, without a `CLOSE`. */
        var lost = false

        // An open link's peripheral sends each frame but CLOSE as credited notifications.
        private val crediting: Boolean get() = !central && peer != null

        // Keeps each record whole on the bearer: a message's records and a CLOSE never interleave.
        private val writing = Mutex()

        // The stream being written, for a BUSY that answers it.
        private var outgoing: Outgoing? = null
        private var nextStream = 0

        /**
         * Writes control [frame] as one record, or as `FRAGMENT`s of a new stream if it is longer
         * than a record's frame: `PostQuantum` handshake messages in cleartext, and a long
         * `CATCH_UP` once secured, whose sealed records also carry the AEAD tag.
         */
        suspend fun send(frame: LinkFrame) {
            val bytes = frame.encode()
            val credited = crediting && frame !is LinkFrame.Close
            writing.withLock {
                // Nothing follows a CLOSE, not even a reply to a frame read while draining, and a
                // CLOSE never follows a record cut short.
                if (closing && (frame !is LinkFrame.Close || credits.torn)) return@withLock
                val pieces =
                    if (bytes.size <= plainMax) {
                        listOf(bytes)
                    } else {
                        val dataMax = plainMax - LinkFrame.Fragment.HEADER
                        LinkFrame.Fragment.split(stream(), bytes, dataMax).map { it.encode() }
                    }
                for (piece in pieces) if (!put(piece, credited)) break
                if (frame == LinkFrame.BearerSwitch) bearer.switched()
            }
        }

        /** Encrypts every later record with [cipher]: the handshake completed. */
        fun secured(cipher: LinkCipher) {
            this.cipher = cipher
            keyed.complete(cipher)
        }

        /**
         * Once secured, sends `REKEY` each time the sending key is due until the link closes. A
         * `REKEY` the cipher inserts at its record limit moves the due time on. A started `REKEY`
         * is written whole.
         */
        suspend fun rekeyOnTime() {
            val cipher = keyed.await()
            while (!closing) {
                val wait = cipher.rekeyDueMillis - clock.monotonicMillis()
                if (wait > 0) delay(wait) else withContext(NonCancellable) { send(LinkFrame.Rekey) }
            }
        }

        /** The longest frame one record carries: a sealed record body also carries the AEAD tag. */
        private val plainMax: Int
            get() = LinkRecord.BODY_MAX - if (cipher == null) 0 else LinkCipher.TAG_LENGTH

        /** The next stream id; ids are taken in turn, so open streams' ids stay unique. */
        private fun stream(): Int {
            val id = nextStream
            nextStream = (id + 1) and BYTE_MASK
            return id
        }

        /**
         * Writes [frame] as one record, encrypted once secured, and then after a `REKEY` record when
         * the sending key has one record left; whether it was written. A released link destroyed its
         * cipher and writes nothing. Only the writer calls it, holding [writing], so nonces follow the
         * record order.
         */
        private suspend fun put(
            frame: ByteArray,
            credited: Boolean,
        ): Boolean {
            val secured = cipher
            val record = if (secured == null) LinkRecord.encode(frame) else secured.seal(frame) ?: return false
            return bearer.write(record, credited) is RadioResult.Ok
        }

        /**
         * Writes [letter]'s frame unless the link is closing, and settles it: [Settled.SENT] once
         * every record is written, [Settled.FAILED] if a write fails, [Settled.BUSY] if the peer
         * refuses its stream. Not cancellable once started, so a record is never cut short and a
         * written frame is always settled. Returns whether the link can take the next frame.
         */
        suspend fun deliver(letter: Letter): Boolean {
            var written = Settled.FAILED
            try {
                withContext(NonCancellable) { written = write(letter) }
            } finally {
                letter.settle(written)
            }
            return written != Settled.FAILED
        }

        /**
         * One record if the frame fits, else `FRAGMENT`s of a new stream. Only the link's message
         * pump calls it, so one stream at a time is in flight and stream ids taken in turn are
         * unique among open streams. Each record takes [writing] apart, so a `CLOSE` can pass.
         */
        private suspend fun write(letter: Letter): Settled {
            val frame = letter.frame
            if (frame.size <= plainMax) return record(frame)
            val id = stream()
            val stream = Outgoing(id)
            outgoing = stream
            var written = Settled.SENT
            for (piece in LinkFrame.Fragment.split(id, frame, plainMax - LinkFrame.Fragment.HEADER)) {
                written = if (stream.refused) Settled.BUSY else record(piece.encode())
                if (written != Settled.SENT) break
            }
            outgoing = null
            return written
        }

        private suspend fun record(frame: ByteArray): Settled =
            writing.withLock {
                val written = !closing && put(frame, crediting)
                if (written) Settled.SENT else Settled.FAILED
            }

        /**
         * The peer refused stream [id] with `BUSY`: if it is still being written, it stops. One
         * already written needs nothing: its message waits for its next retry either way.
         */
        fun refused(id: Int) {
            outgoing?.takeIf { it.id == id }?.refused = true
        }

        /**
         * Sends `CLOSE` with [reason] unless it is `null`, then disconnects; once only. A
         * `DUPLICATE_LINK` close drains instead: it disconnects at the next close, which the peer's
         * `CLOSE`, a fatal frame or the drain timeout makes. The first close records why the link
         * [ended]: the peer's reason if it sent one, else [cause].
         */
        suspend fun close(
            reason: CloseReason?,
            cause: CloseReason? = reason,
        ) {
            if (closing) {
                if (draining) {
                    draining = false
                    bearer.disconnect()
                }
                return
            }
            closing = true
            byPeer = received != null
            ended = received ?: cause
            credits.stop()
            if (reason == CloseReason.DUPLICATE_LINK) {
                draining = true
                send(LinkFrame.Close(reason))
                return
            }
            try {
                reason?.let { send(LinkFrame.Close(it)) }
            } finally {
                bearer.disconnect()
            }
        }

        fun toPeer(
            id: NodeId,
            proximity: Proximity,
        ): Peer = Peer(id, Reachability.Direct, secured = secure != null, lastSeen, proximity)
    }

    /** The stream [id] this link is writing, and whether the peer refused it. */
    private class Outgoing(
        val id: Int,
    ) {
        var refused = false
    }

    /** The L2CAP CoC [psm] a central's [link] can open a channel to. */
    private class ChannelOffer(
        val link: CentralLink,
        val psm: Int,
    )

    companion object {
        /** How long a link may take to exchange hellos before the node closes the bearer (spec `handshake-timeout`). */
        const val HANDSHAKE_TIMEOUT_MILLIS: Long = 10_000

        /** How long a link closed as a duplicate waits for the peer's `CLOSE` (spec `duplicate-drain-timeout`). */
        const val DRAIN_TIMEOUT_MILLIS: Long = 10_000

        /** A peripheral's wait for the channel after the central's `BEARER_SWITCH` (spec `coc-accept-timeout`). */
        const val COC_ACCEPT_TIMEOUT_MILLIS: Long = 5_000

        /**
         * The first routed frame type: unicast `0x40`–`0x7F` and flood `0x80`–`0xBF` (spec
         * "Routing"); `0xC0` and above are reserved and close the link before this check.
         */
        private const val ROUTED_FIRST = 0x40
        private const val BYTE_MASK = 0xFF
    }
}

/**
 * How a session's links open: by [policy]'s hellos, or by [handshakes] in a secured profile; with
 * [coc], a central moves each link it opens to a peer that offers a PSM to L2CAP CoC. They report to
 * [diagnostics].
 */
internal class LinkAdmission(
    val policy: LinkPolicy,
    val handshakes: Handshakes?,
    val coc: Boolean,
    /** The hub the session's links report diagnostics to. */
    val diagnostics: DiagnosticsHub,
)

// The version selected from [record], with the record; a record offering no version this node
// supports is reported to [diagnostics].
private fun LinkPolicy.select(
    record: CapabilityRecord,
    diagnostics: DiagnosticsHub,
): Pair<Int, CapabilityRecord>? {
    val version = selectVersion(record)
    if (version == null) diagnostics.report(DiagnosticEvent.ProtocolVersionRejected(record.versions.max()))
    return version?.let { it to record }
}

private fun Clock.now(): Instant = Instant.fromEpochMilliseconds(wallClockMillis())

/** Counts one link to [handle] fewer, forgetting the handle at zero. */
private fun MutableMap<PeerHandle, Int>.decrement(handle: PeerHandle) {
    val left = getValue(handle) - 1
    if (left == 0) remove(handle) else this[handle] = left
}

private fun phy(phy: RadioPhy): LinkSnapshot.Phy =
    when (phy) {
        RadioPhy.LE_1M -> LinkSnapshot.Phy.Le1M
        RadioPhy.LE_2M -> LinkSnapshot.Phy.Le2M
        RadioPhy.LE_CODED -> LinkSnapshot.Phy.LeCoded
    }

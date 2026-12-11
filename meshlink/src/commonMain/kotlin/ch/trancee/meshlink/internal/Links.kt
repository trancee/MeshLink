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
import kotlinx.coroutines.Job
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
 * A running node's links (spec "Version selection", "Unsecured link", "LinkConnection handshake", "Keep one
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

    /** This node's resolving keys in a gated mesh, else `null`. */
    val keys = handshakes?.keys
    private val diagnostics = admission.diagnostics
    private val limits = LinkLimits(port.radio, diagnostics)
    private val coc = admission.coc
    private val allowlist = admission.allowlist

    private val mutableRoles = MutableStateFlow<Map<NodeId, LinkRole>>(emptyMap())

    /** The proximity of each kept link's peer, which the scanner's sightings feed. */
    val proximities = Proximities(clock, scope, ::publish)

    /** This node's neighbor lists, sent on every kept link (spec "Neighbor list"). */
    val neighbors = NeighborLists(clock, scope) { list -> table.values.toList().forEach { post(it, list) } }

    /** The peer of each kept link, by its handle. */
    val handles: Map<PeerHandle, NodeId>
        get() = table.entries.associate { (id, connection) -> connection.link.peer to id }

    /** Each kept link, by peer; for the lab apps. */
    val connections: Map<NodeId, LinkConnection> get() = table.toMap()

    /** This node's role on each kept link; for the lab apps. */
    val roles: StateFlow<Map<NodeId, LinkRole>> = mutableRoles.asStateFlow()

    private val budget = ReassemblyBudget()
    private val host = Host()
    private val table = mutableMapOf<NodeId, LinkConnection>()
    private val busy = mutableMapOf<PeerHandle, Int>()

    // Peers whose link closed with DUPLICATE_LINK while their other link was still opening.
    private val kept = mutableMapOf<NodeId, Peer>()
    private var opening = 0

    // The latest candidates and how to vet them, which a closed link's slot dials again.
    private var candidates = emptyMap<PeerHandle, Candidate>()
    private var vet: (PeerHandle, ByteArray?) -> Boolean = { _, _ -> false }
    private var dialing: PeerHandle? = null

    // Handles a lost link dials again, until that dial opens a link or fails.
    private val redialing = mutableSetOf<PeerHandle>()

    // The kept links, and how the node frees one to make room: a cool-down, then CLOSE NORMAL.
    private val linked: () -> Map<NodeId, LinkConnection> = { table.toMap() }
    private val free: (LinkConnection) -> Unit = { connection ->
        views.backoff.coolDown(connection.link.peer)
        scope.launch { connection.close(CloseReason.NORMAL) }
    }
    private val views = Views(clock, port.random, neighbors, linked, links, free)
    private val passive = PassiveView(port.random, neighbors, links, linked)
    private val inbound = LinkInbound(clock, admission, mail, neighbors, passive, host)
    private val channels = BearerChannels(diagnostics, inbound, { it in busy }, host::isKept)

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
        val dialable = limits.dialable(candidates).filter { it !in busy }
        val handle = views.dial(dialable, candidates, busy.values.sum()) ?: return
        dialing = handle
        val identified = candidates.getValue(handle).advertisement != null
        val vetting: ((ByteArray?) -> Boolean)? =
            if (identified) null else { advertisement -> vet(handle, advertisement) }
        track(handle) {
            try {
                views.dialed(handle, central(handle, vetting))
            } finally {
                if (dialing == handle) dialing = null
            }
        }
    }

    /**
     * Accepts the link a peer opened in [event] unless the node holds its link budget ([Views.accepts])
     * or the radio its peripheral link cap, and
     * the L2CAP CoC channel a peer opened to switch to; reconnects as central after a transient loss of
     * a central link. Other events need nothing.
     */
    fun accept(event: RadioEvent.LinkEvent) {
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
                limits.lost(event)?.let(::redial)
            }

            is RadioEvent.ChannelOpened -> {
                channels.accept(event.channel)
            }
        }
    }

    /** The kept links, each past its hellos, for a diagnostics snapshot. */
    val snapshots: List<LinkSnapshot>
        get() =
            table.map { (id, connection) -> connection.snapshot(diagnostics.peer(id)) }

    /** Sends this node's [next] resolving key on every kept link (spec "Resolving key update"). */
    fun announce(next: ResolvingKey) {
        table.values.toList().forEach { post(it, LinkFrame.ResolvingKeyUpdate(next)) }
    }

    /**
     * Sends [frame] on [connection] apart from the caller: a peripheral's frame waits for credits, which
     * its link's reader must stay free to read (spec "Flow control").
     */
    private fun post(
        connection: LinkConnection,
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
     * record. Returns how the dial ended.
     */
    private suspend fun central(
        handle: PeerHandle,
        vet: ((ByteArray?) -> Boolean)? = null,
    ): DialOutcome {
        handshakes?.let { it.neighbors.pace(handle) }
        val connected = limits.connect(handle)
        val link = (connected as? RadioResult.Ok)?.value
        if (link == null) {
            redialing -= handle
            vet?.invoke(null)
            return DialOutcome.failed(connected)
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
        if (connection?.peer == null) redialing -= handle
        // A kept link whose channel was lost links again, like a transient loss (spec "Bearer switch").
        if (connection?.lost == true) redial(handle)
        return if (connection?.peer != null) DialOutcome.KEPT else DialOutcome.FAILED
    }

    /**
     * Links as central to [handle] again after its link was lost, unless a dial for that loss is still
     * under way: a lost channel and the radio's transient disconnect report the same loss, and a second
     * dial to one peer shares the first's connection, whose peripheral drops the second handshake.
     */
    private fun redial(handle: PeerHandle) {
        if (!redialing.add(handle)) return
        track(handle) { central(handle) }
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
        val connection = LinkConnection(link, selected, secure, Reassembly(budget, clock), clock, offer)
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
                inbound.read(connection, reader, chunk, onChannel = false)
                if (connection.peer != null) timer.cancelIfActive()
                !connection.reading || connection.bearer.moved
            }
            val channel = connection.bearer.incoming
            if (connection.reading && channel != null) channels.read(connection, channel)
        } catch (_: StreamOverflowException) {
            // The peer outran the radio's unread-chunk bound, so the stream lost bytes (Constitution Q15).
            connection.close(null, CloseReason.PROTOCOL_ERROR)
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

    /** Does what a secured handshake [step] on [connection] asks. */
    private suspend fun handshake(
        connection: LinkConnection,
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
        connection: LinkConnection,
        id: NodeId,
    ) {
        // Refused by the lab's allowlist like a full peer (spec "Connect retries and link caps").
        if (allowlist.refuses(id, clock.now() - connection.created)) {
            if (connection.central) limits.refusedBy(connection.link.peer)
            return connection.close(CloseReason.RESOURCE_LIMIT)
        }
        connection.peer = id
        connection.lastSeen = clock.now()
        val role = if (connection.central) LinkOpened.Role.Central else LinkOpened.Role.Peripheral
        diagnostics.report(DiagnosticEvent.LinkOpened(diagnostics.peer(id), role, connection.link.attMtu))
        if (connection.central) redialing -= connection.link.peer
        if (connection.central && dialing == connection.link.peer) {
            dialing = null
            views.kept(connection.link.peer, id, busy.values.sum())
            scope.launch { connectTo(candidates, vet) }
        }
        opening--
        kept.remove(id)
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
            val catchUp = mail.linked(id)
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
        // Each end of a kept link grants the window; a closing link sends no grant (spec "Flow control").
        if (connection.chosen.isCompleted) connection.send(LinkFrame.Credit(connection.credits.opening()))
    }

    private fun release(connection: LinkConnection) {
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

    // What each link's reader asks of the node; private so only [inbound] calls in.
    private inner class Host : LinkHost {
        override fun isKept(connection: LinkConnection) = table[connection.peer] === connection

        override fun publish() = this@Links.publish()

        override suspend fun handshake(
            connection: LinkConnection,
            step: HandshakeStep,
        ) = this@Links.handshake(connection, step)

        override suspend fun open(
            connection: LinkConnection,
            id: NodeId,
        ) = this@Links.open(connection, id)

        override fun post(
            connection: LinkConnection,
            frame: LinkFrame,
        ) = this@Links.post(connection, frame)

        override suspend fun switched(
            connection: LinkConnection,
            peer: NodeId,
        ) = channels.switched(connection, peer)
    }

    companion object {
        /** How long a link may take to exchange hellos before the node closes the bearer (spec `handshake-timeout`). */
        const val HANDSHAKE_TIMEOUT_MILLIS: Long = 10_000

        /** How long a link closed as a duplicate waits for the peer's `CLOSE` (spec `duplicate-drain-timeout`). */
        const val DRAIN_TIMEOUT_MILLIS: Long = 10_000

        /** A peripheral's wait for the channel after the central's `BEARER_SWITCH` (spec `coc-accept-timeout`). */
        const val COC_ACCEPT_TIMEOUT_MILLIS: Long = 5_000
    }
}

/** Counts one link to [handle] fewer, forgetting the handle at zero. */
private fun MutableMap<PeerHandle, Int>.decrement(handle: PeerHandle) {
    val left = getValue(handle) - 1
    if (left == 0) remove(handle) else this[handle] = left
}

// Cancelling a finished Job still builds a JobCancellationException with a stack trace; a link's serve
// loop would build one per inbound chunk (ticket 114).
private fun Job.cancelIfActive() {
    if (isActive) cancel()
}

package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DiagnosticEvent.LinkOpened
import ch.trancee.meshlink.LinkSnapshot
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.Peer
import ch.trancee.meshlink.PeerReference
import ch.trancee.meshlink.Proximity
import ch.trancee.meshlink.Reachability
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Instant

/** One link and what this node knows about it. */
internal class LinkConnection(
    val link: RadioLink,
    /** The version this node chose as central, or `null` as peripheral. */
    val selected: Int?,
    /** The link's handshake in a secured profile, or `null` in `unsecured`. */
    val secure: LinkHandshake?,
    accounts: LinkAccounts,
    private val clock: Clock,
    /** The channel a central's peer offers, or `null`. */
    val offer: ChannelOffer?,
) {
    val reassembly: Reassembly = accounts.reassembly

    val central: Boolean get() = selected != null
    var peer: NodeId? = null

    /** When the link came up. */
    val created: Instant = clock.now()

    /**
     * The handshake until the link opens, once the link is secured: also while a central waits for
     * [confirming].
     */
    val pending: LinkHandshake? get() = secure?.takeIf { peer == null }

    /**
     * The peer a central's completed handshake names, until the responder's first encrypted record
     * confirms it kept the link and the link opens ([D-83]).
     */
    var confirming: NodeId? = null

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

    /** The link's GATT record credits (spec "Flow control"). */
    val credits: Credits = accounts.credits

    /** Where the link's records travel: GATT, then L2CAP CoC once switched (spec "Bearer switch"). */
    val bearer = Bearer(link)

    /** Whether the peer's kept link ended as its channel did, without a `CLOSE`. */
    var lost = false

    /** The record bytes this end wrote on the link, on either bearer, for the lab's rates (ticket 62). */
    var bytesWritten: Long = 0
        private set

    /** The bytes this end read on the link, on either bearer, for the lab's rates (ticket 62). */
    var bytesRead: Long = 0

    /**
     * Whether this end's records take credits: from its link opening, or from its handshake completing
     * for a frame sent just before the open, until this end waives them (spec "Flow control").
     */
    val crediting: Boolean get() = peer != null || cipher != null

    // Keeps records in the order their frames were sent: a writer holds it while it waits for its
    // record's credit, so one writer at a time waits. A CREDIT goes around it, so a reader's grant
    // never waits behind a writer out of credits.
    private val ordering = Mutex()

    // Keeps each record whole on the bearer and its nonces in record order.
    private val writing = Mutex()

    // The stream being written, for a BUSY that answers it.
    private var outgoing: OutgoingStream? = null
    private var nextStream = 0

    /**
     * Writes control [frame] as one record, or as `FRAGMENT`s of a new stream if it is longer
     * than a record's frame: `PostQuantum` handshake messages in cleartext, and a long
     * `CATCH_UP` once secured, whose sealed records also carry the AEAD tag. A record is skipped
     * once [current] is `false` when its turn to be written comes: a GATT `CREDIT` after this
     * end's own `BEARER_SWITCH` (D-85).
     */
    suspend fun send(
        frame: LinkFrame,
        current: () -> Boolean = { true },
    ) {
        val bytes = frame.encode()
        val pieces =
            if (bytes.size <= plainMax) {
                listOf(bytes)
            } else {
                val dataMax = plainMax - LinkFrame.Fragment.HEADER
                LinkFrame.Fragment.split(stream(), bytes, dataMax).map { it.encode() }
            }
        for (piece in pieces) {
            if (record(Credits.credited(piece), frame, current) { piece } != Settled.SENT) return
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
        nextStream = (id + 1) and STREAM_ID_MASK
        return id
    }

    /**
     * Writes and accounts for one record, sealed once secured. Only the writer calls this with
     * [writing] held, so nonces and a [control] frame's effects follow the write order.
     */
    private suspend fun put(
        frame: ByteArray,
        control: LinkFrame?,
    ): Settled {
        val secured = cipher
        val record = if (secured == null) LinkRecord.encode(frame) else secured.seal(frame)
        if (record == null || bearer.write(record) !is RadioResult.Ok) return Settled.FAILED
        bytesWritten += record.size
        // This end wrote BEARER_SWITCH: its later records go on the channel, on fresh credits (D-85).
        if (control == LinkFrame.BearerSwitch) {
            bearer.switched()
            credits.sending()
        }
        return Settled.SENT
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
        var fragments = emptyList<LinkFrame.Fragment>()
        // All frames from the mail lane take credits. Render only after the first record can start.
        var written =
            record(takesCredit = true) {
                val frame = letter.frame() ?: return@record null
                if (frame.size <= plainMax) {
                    frame
                } else {
                    val id = stream()
                    fragments = LinkFrame.Fragment.split(id, frame, plainMax - LinkFrame.Fragment.HEADER)
                    outgoing = OutgoingStream(id)
                    fragments[0].encode()
                }
            }
        // Once begun, finish the stream even if its message expires during the write.
        val started = outgoing ?: return written
        for (index in 1 until fragments.size) {
            if (written != Settled.SENT) break
            written =
                if (started.refused) {
                    Settled.BUSY
                } else {
                    record(takesCredit = true) { fragments[index].encode() }
                }
        }
        outgoing = null
        return written
    }

    /**
     * Writes one record unless the link is closing, of [control] if it is a link-layer frame.
     * A record waits for credit holding [ordering], so records keep their send order. A `CREDIT`
     * and this end's `BEARER_SWITCH` go around [ordering], never waiting behind a writer out of
     * credits (D-92). Nothing follows a `CLOSE`.
     */
    private suspend fun record(
        takesCredit: Boolean,
        control: LinkFrame? = null,
        current: () -> Boolean = { true },
        piece: () -> ByteArray?,
    ): Settled {
        suspend fun putUnlessClosing(credited: Boolean): Settled =
            writing.withLock {
                if (closing && control !is LinkFrame.Close) return@withLock Settled.FAILED
                if (!current()) return@withLock Settled.SKIPPED
                val bytes = piece() ?: return@withLock Settled.SKIPPED
                if (credited) credits.spend()
                put(bytes, control)
            }
        if (control is LinkFrame.Credit || control is LinkFrame.BearerSwitch) {
            return putUnlessClosing(credited = false)
        }
        return ordering.withLock {
            val credited = crediting && takesCredit
            if (credited && !credits.awaitReady()) Settled.FAILED else putUnlessClosing(credited)
        }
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
     * Shutdown gives a stalled bearer a bounded chance to carry the notice before disconnecting.
     */
    suspend fun close(
        reason: CloseReason?,
        cause: CloseReason? = reason,
    ) {
        if (closing) {
            if (draining || reason == CloseReason.SHUTTING_DOWN) {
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
            if (reason != null) {
                val frame = LinkFrame.Close(reason)
                if (reason == CloseReason.SHUTTING_DOWN) {
                    withTimeoutOrNull(SHUTDOWN_WRITE_MILLIS) { send(frame) }
                } else {
                    send(frame)
                }
            }
        } finally {
            bearer.disconnect()
        }
    }

    fun toPeer(
        id: NodeId,
        proximity: Proximity,
    ): Peer = Peer(id, Reachability.Direct, secured = secure != null, lastSeen, proximity)
}

private const val SHUTDOWN_WRITE_MILLIS = 5_000L

/**
 * Sends a `CREDIT` of [credits] earned on the current bearer; it is skipped if this end's own
 * `BEARER_SWITCH` was written before its turn, since the switch starts a fresh account (D-85).
 */
internal suspend fun LinkConnection.grant(credits: Int) {
    val onChannel = bearer.moved
    send(LinkFrame.Credit(credits)) { (bearer.channel != null) == onChannel }
}

/** The stream [id] this link is writing, and whether the peer refused it. */
internal class OutgoingStream(
    val id: Int,
) {
    var refused = false
}

/** What a link accounts for: the fragments it reassembles against the node's budget, and its GATT credits. */
internal class LinkAccounts(
    val reassembly: Reassembly,
    val credits: Credits,
)

/** The wall clock as an instant, for a link's [LinkConnection.lastSeen]. */
internal fun Clock.now(): Instant = Instant.fromEpochMilliseconds(wallClockMillis())

// Stream ids are one byte and wrap (spec "Fragments").
private const val STREAM_ID_MASK = 0xFF

/** This kept link as a diagnostics snapshot naming its [peer]. */
internal fun LinkConnection.snapshot(peer: PeerReference): LinkSnapshot {
    val bearer = if (bearer.channel == null) LinkSnapshot.Bearer.Gatt else LinkSnapshot.Bearer.L2capCoc
    val role = if (central) LinkOpened.Role.Central else LinkOpened.Role.Peripheral
    val phy =
        link.phy?.let {
            when (it) {
                RadioPhy.LE_1M -> LinkSnapshot.Phy.Le1M
                RadioPhy.LE_2M -> LinkSnapshot.Phy.Le2M
                RadioPhy.LE_CODED -> LinkSnapshot.Phy.LeCoded
            }
        }
    return LinkSnapshot(peer, bearer, phy, link.attMtu, role)
}

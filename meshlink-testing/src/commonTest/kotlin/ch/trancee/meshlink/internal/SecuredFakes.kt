package ch.trancee.meshlink.internal

import ch.trancee.meshlink.crypto.sodium.SodiumCryptoProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlin.test.assertIs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

/** How long a [FakePeer]'s certificate is valid. */
internal val VALIDITY: Duration = 24.hours

/** An empty payload or message. */
internal val EMPTY = ByteArray(0)

/** The digest of [meshId] in [wire]. */
internal fun digestOf(
    meshId: String,
    wire: WireProfile,
): ByteArray = Derivations(SodiumCryptoProvider).meshIdDigest(meshId.encodeToByteArray(), wire)

/**
 * A scripted peer of [MESH] in profile [wire]: its own identity, static key and, in
 * `PostQuantum`, X-Wing key; the prologue bound to [digest] and [versions]; gated with
 * [meshKey] if set.
 */
internal class FakePeer(
    private val wire: WireProfile,
    clock: Clock,
    private val meshKey: ByteArray? = null,
    private val digest: ByteArray = digestOf(MESH, wire),
    private val versions: List<Int> = listOf(1),
) {
    private val identity = SodiumCryptoProvider.ed25519KeyPair()
    private val static = SodiumCryptoProvider.x25519KeyPair()
    private val xWing = if (wire == WireProfile.POST_QUANTUM) SodiumCryptoProvider.xWingKeyPair() else null
    private val xWingKey = xWing?.publicKey
    private val issued = issue(clock, static, VALIDITY, xWingKey)
    private val firstMessages by lazy {
        FirstMessages(SodiumCryptoProvider, clock, SecuredKeys(nodeId, static, xWing, issued))
    }

    val nodeId: ByteArray = Derivations(SodiumCryptoProvider).nodeId(identity.publicKey)
    val certificate: ByteArray = issued.encode()

    /** The payload of this peer's message 2 or 3. */
    var payload: ByteArray = HandshakePayload.of(certificate).encode()

    /** The node's message 2 payload in the last handshake [initiate] ran. */
    var received: ByteArray = EMPTY

    /** How many chunks the node had written when [initiate] granted it the credit window. */
    var grantedAtChunk: Int = 0

    /** The frames the node wrote to this peer after [initiateGranting] linked it, opened as they arrived. */
    val opened: MutableList<ByteArray> = mutableListOf()

    /** The first message [frame] opened with this peer's keys at [nowSeconds], or null if it fails. */
    fun opened(
        frame: ByteArray,
        nowSeconds: Long,
    ): FirstDelivery? = firstMessages.accept(frame, nowSeconds)

    fun noise(role: NoiseRole): NoiseHandshake {
        val psk = meshKey?.let { Derivations(SodiumCryptoProvider).meshPsk(it, digest) }
        val pattern =
            when {
                wire == WireProfile.CLASSICAL -> if (psk == null) NoisePattern.XX else NoisePattern.XX_PSK3
                else -> if (psk == null) NoisePattern.XX_HFS else NoisePattern.XX_HFS_PSK3
            }
        val prologue = Derivations.linkPrologue(versions, 1, wire, digest)
        return NoiseHandshake(SodiumCryptoProvider, pattern, role, prologue, NoiseKeys(static, psk))
    }

    /** A payload whose certificate [clock] issued for [validity], binding [key] and [xWing]. */
    fun payloadFor(
        clock: Clock,
        validity: Duration,
        key: KeyPair = static,
        xWing: ByteArray? = xWingKey,
    ): ByteArray = HandshakePayload.of(issue(clock, key, validity, xWing).encode()).encode()

    private fun issue(
        clock: Clock,
        key: KeyPair,
        validity: Duration,
        xWing: ByteArray?,
    ): IdentityCertificate {
        val keys = StaticKeys(key.publicKey, xWing)
        return IdentityCertificate.issue(SodiumCryptoProvider, clock, identity, keys, validity)
    }
}

/**
 * Runs [fake]'s initiator side of a full handshake on [link] with the node at [end], then grants the node the credit
 * window, as a MeshLink central does once the link opens.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun TestScope.initiate(
    fake: FakePeer,
    link: RadioLink,
    end: VirtualLinkEnd,
): NoiseTransport {
    val noise = fake.noise(NoiseRole.INITIATOR)
    link.write(handshake(1, ok(noise.writeMessage(EMPTY))))
    advanceTimeBy(SETTLE_MILLIS)
    fake.received = ok(noise.readMessage(handshakeIn(clearFrames(end).single()).noiseMessage))
    link.write(handshake(3, ok(noise.writeMessage(fake.payload))))
    val transport = ok(noise.split())
    fake.grantedAtChunk = end.chunks
    link.write(seal(transport, LinkFrame.Credit(CREDIT_WINDOW).encode()))
    advanceTimeBy(SETTLE_MILLIS)
    return transport
}

/**
 * [initiate], then [keepGranting]: for a fake that reads the node's records for longer than one credit window. The
 * fake reads the node's records itself, into [FakePeer.opened]; nothing else can open them.
 */
internal suspend fun TestScope.initiateGranting(
    fake: FakePeer,
    link: RadioLink,
    end: VirtualLinkEnd,
): NoiseTransport = initiate(fake, link, end).also { keepGranting(fake, link, it) }

/**
 * Makes [fake], linked to a node by [initiate] on [link], keep granting credits as a MeshLink end does: half the
 * window again after every half-window of credited records the node writes (D-75). Opens each record across rekeys,
 * as only an opened record shows whether it was credited, into [FakePeer.opened]. Consumes [link]'s incoming stream.
 */
private fun TestScope.keepGranting(
    fake: FakePeer,
    link: RadioLink,
    transport: NoiseTransport,
) {
    val from = fake.grantedAtChunk
    val cipher = LinkCipher(transport, TestClock(testScheduler))
    backgroundScope.launch {
        val reader = RecordReader()
        var credited = 0
        link.incoming.drop(from).collect { chunk ->
            assertIs<Decoded.Valid<List<ByteArray>>>(reader.read(chunk)).value.forEach { record ->
                val frame = (cipher.open(record) as? LinkCipher.Opened.Frame)?.bytes?.copyOf() ?: return@forEach
                fake.opened += frame
                if (frame[0].toInt() !in UNCREDITED && ++credited % CREDIT_HALF == 0) {
                    link.write(seal(transport, LinkFrame.Credit(CREDIT_HALF).encode()))
                }
            }
        }
    }
}

internal fun bodies(end: VirtualLinkEnd): List<ByteArray> {
    val read = RecordReader().read(end.written)
    return assertIs<Decoded.Valid<List<ByteArray>>>(read).value
}

/**
 * The first [clear] frames [end] wrote in cleartext, each reassembled from its `FRAGMENT`s,
 * and the record bodies after them, which may be encrypted.
 */
internal fun written(
    end: VirtualLinkEnd,
    clear: Int = Int.MAX_VALUE,
): Pair<List<ByteArray>, List<ByteArray>> {
    val bodies = bodies(end)
    val frames = mutableListOf<ByteArray>()
    val streams = mutableMapOf<Int, ByteArray>()
    var used = 0
    while (frames.size < clear && used < bodies.size) {
        val body = bodies[used++]
        val fragment = (LinkFrame.decode(body) as? Decoded.Valid)?.value as? LinkFrame.Fragment
        val data = fragment?.let { streams.getOrElse(it.streamId) { EMPTY } + it.data }
        when {
            fragment == null -> frames += body
            fragment.last -> frames += data!!.also { streams -= fragment.streamId }
            else -> streams[fragment.streamId] = data!!
        }
    }
    return frames to bodies.drop(used)
}

/** Every frame [end] wrote, all in cleartext. */
internal fun clearFrames(end: VirtualLinkEnd): List<ByteArray> = written(end).first

internal fun handshakeIn(body: ByteArray): LinkFrame.Handshake =
    assertIs<LinkFrame.Handshake>(assertIs<Decoded.Valid<LinkFrame>>(LinkFrame.decode(body)).value)

/** A `HANDSHAKE` frame as one record, or as records of `FRAGMENT`s if longer than a record body. */
internal fun handshake(
    step: Int,
    message: ByteArray,
    version: Int = 1,
): ByteArray {
    val frame = LinkFrame.Handshake(version, step, message).encode()
    val dataMax = LinkRecord.BODY_MAX - LinkFrame.Fragment.HEADER
    val records =
        if (frame.size <=
            LinkRecord.BODY_MAX
        ) {
            listOf(record(frame))
        } else {
            LinkFrame.Fragment.split(0, frame, dataMax).map { record(it) }
        }
    return records.reduce(ByteArray::plus)
}

/**
 * [this] frames without those a node sends on each link unasked: its neighbor lists (spec "Neighbor list"), the
 * `CATCH_UP` that opens it (spec "Catch-up") and its credit grants (spec "Flow control").
 */
internal fun List<ByteArray>.withoutUpkeep(): List<ByteArray> =
    filter {
        it[0] != NEIGHBOR_LIST_TYPE && it[0] != CATCH_UP_TYPE && it[0] != CREDIT_TYPE
    }

/** The frames [end] wrote after its handshake, opened with [transport], without neighbor lists. */
internal fun sealedFrames(
    end: VirtualLinkEnd,
    transport: NoiseTransport,
): List<ByteArray> = written(end, 1).second.map { open(transport, it) }.withoutUpkeep()

/** These link frames in order, each stream of `FRAGMENT`s joined into the frame it carries. */
internal fun List<ByteArray>.reassembled(): List<ByteArray> {
    val streams = mutableMapOf<Int, ByteArray>()
    return mapNotNull { body ->
        val fragment = (LinkFrame.decode(body) as? Decoded.Valid)?.value as? LinkFrame.Fragment
        val data = fragment?.let { streams.getOrElse(it.streamId) { ByteArray(0) } + it.data }
        when {
            fragment == null -> body
            fragment.last -> data.also { streams -= fragment.streamId }
            else -> null.also { streams[fragment.streamId] = data!! }
        }
    }
}

internal fun seal(
    transport: NoiseTransport,
    frame: ByteArray,
): ByteArray = record(ok(transport.encrypt(frame)))

internal fun open(
    transport: NoiseTransport,
    body: ByteArray,
): ByteArray = ok(transport.decrypt(body))

internal fun <T> ok(result: NoiseResult<T>): T = assertIs<NoiseResult.Ok<T>>(result).value

private const val NEIGHBOR_LIST_TYPE: Byte = 0x07
private const val CATCH_UP_TYPE: Byte = 0x0A
private val CREDIT_TYPE: Byte = LinkFrame.Credit(1).encode()[0]

/**
 * The frames a node wrote to a fake after its cleartext message 2: those [read] returns, opened in order. A fake that
 * [keepGranting] reads opened them itself; for any other, [Sealed] opens the node's records across its rekeys.
 */
internal class Sealed private constructor(
    private val read: () -> List<ByteArray>,
) {
    constructor(transport: NoiseTransport, end: VirtualLinkEnd, clock: Clock) : this(opener(transport, end, clock))

    constructor(fake: FakePeer) : this({ fake.opened.toList() })

    /** Every frame the node wrote so far. */
    fun all(): List<LinkFrame> = read().map { assertIs<Decoded.Valid<LinkFrame>>(LinkFrame.decode(it)).value }

    /** [all] but `REKEY`, `CREDIT`, `NEIGHBOR_LIST` and `CATCH_UP`. */
    fun frames(): List<LinkFrame> =
        all().filter {
            it != LinkFrame.Rekey &&
                it !is LinkFrame.Credit &&
                it !is LinkFrame.NeighborList &&
                it !is LinkFrame.CatchUp
        }

    private companion object {
        fun opener(
            transport: NoiseTransport,
            end: VirtualLinkEnd,
            clock: Clock,
        ): () -> List<ByteArray> {
            val cipher = LinkCipher(transport, clock)
            val opened = mutableListOf<ByteArray>()
            return {
                written(end, 1).second.drop(opened.size).forEach { record ->
                    opened += assertIs<LinkCipher.Opened.Frame>(cipher.open(record)).bytes.copyOf()
                }
                opened.toList()
            }
        }
    }
}

package ch.trancee.meshlink.internal

import ch.trancee.meshlink.internal.Protocol.K_LENGTH
import ch.trancee.meshlink.internal.Protocol.MESSAGE_ID_LENGTH

/**
 * A secured node's first messages (spec "First messages", "Plaintext extensions"): seals a message
 * to a responder's certificate as `IK` message 1 (`Classical`) or `IKhfs` message 1 with an HPKE seal
 * (`PostQuantum`), tags each attempt for its epoch, and opens the first messages sent to this node's
 * [keys].
 *
 * Not thread-safe: [owns] caches this node's public tags. A node calls it from its own dispatcher.
 */
public class FirstMessages(
    private val crypto: CryptoProvider,
    clock: Clock,
    private val keys: SecuredKeys,
) {
    private val derivations = Derivations(crypto)
    private val tags = EndToEndTags(derivations)
    private val one = MessageOne(crypto, clock, keys)
    private val window = EpochWindowTags.recognized { tags.publicTag(keys.static.publicKey, it) }

    /**
     * A new first message of [payload] to the holder of [responder], with [tombstone]'s `message_id` and
     * secret, fresh ones if `null`, and a fresh conversation seed; `null` if [responder]'s keys can't be
     * sealed to.
     *
     * @param payload at most [MessageContent.PAYLOAD_MAX] bytes; above [MessageContent.PAYLOAD_SMALL_MAX] the
     *   frame is a large frame.
     * @param expiry Unix seconds; the caller adds the message lifetime to the current time.
     * @param readReceipt whether the plaintext asks for a read receipt.
     * @param tombstone the message's tombstone when it is sealed again after its session lapsed (spec
     *   "Sessions"), so its destination takes it once.
     */
    public fun draft(
        responder: IdentityCertificate,
        payload: ByteArray,
        expiry: UInt,
        readReceipt: Boolean,
        tombstone: Tombstone? = null,
    ): Draft? {
        val kept = tombstone ?: Tombstone(crypto.randomBytes(MESSAGE_ID_LENGTH), crypto.randomBytes(K_LENGTH))
        val messageId = kept.messageId
        val k = kept.k
        val seed = crypto.randomBytes(SEED)
        return try {
            val extensions =
                listOfNotNull(
                    Tlv(Content.SENDER_CERTIFICATE, keys.certificate.encode()),
                    Tlv(Content.READ_RECEIPT_REQUESTED, ByteArray(0)).takeIf { readReceipt },
                    Tlv(Content.CONVERSATION_SEED, seed),
                )
            val plaintext = MessageContent(messageId, expiry, k, extensions, payload).encode(secured = true)
            val (message, replay) = one.write(responder, plaintext) ?: return null
            val responderNodeId = derivations.nodeId(responder.ed25519Key)
            val secret = tags.conversationSecret(seed, keys.nodeId, responderNodeId)
            val opening = Opening(crypto, replay, secret, keys.certificate, responderNodeId, messageId)
            val commitment = derivations.tombstoneCommitment(k)
            Draft(responder.x25519Key, kept, expiry, commitment, Container.IkInitiator(message), opening)
        } finally {
            seed.fill(0)
        }
    }

    /**
     * The `MESSAGE` bytes of [draft], a first message of this codec's, tagged for [epoch] with [hopLimit];
     * a retry re-tags the same container. Its source tag is its [Opening]'s reply-to tag.
     */
    public fun frame(
        draft: Draft,
        epoch: UInt,
        hopLimit: Int,
    ): ByteArray {
        val opening = draft.sealedBy()
        val destination = tags.publicTag(draft.destination, epoch)
        val header = UnicastHeader(hopLimit, draft.messageId, draft.expiry, destination, opening.source(epoch))
        return MessageFrame(header, draft.commitment, draft.container).encode()
    }

    /**
     * Whether [tag] is this node's public tag for an epoch [Derivations.recognized] at
     * [nowSeconds].
     */
    public fun owns(
        tag: ByteArray,
        nowSeconds: Long,
    ): Boolean = window.contains(tag, nowSeconds)

    /**
     * The first message in [bytes] if it is for this node, or `null` to drop it. It must decode,
     * carry one of this node's public tags ([owns]), read as message 1 to this node's static key,
     * open its HPKE seal in `PostQuantum`, and hold a plaintext that keeps every MUST: aligned zero
     * padding, the header's `message_id` and `expiry`, the commitment to its `k`, an unexpired
     * `expiry`, a `CONVERSATION_SEED`, and a valid `SENDER_CERTIFICATE` whose X25519 key is the
     * Noise remote static key. Its answer, message 2, is written and the responder's session split
     * (spec "Answering"); `null` if message 2 can't be written. The answer carries [current], this node's
     * newest certificate, when the sender's copy of [keys]' is due a [refresh][IdentityCertificate.refresh].
     */
    public fun accept(
        bytes: ByteArray,
        nowSeconds: Long,
        current: IdentityCertificate = keys.certificate,
    ): FirstDelivery? {
        val frame = (MessageFrame.decode(bytes) as? Decoded.Valid)?.value
        val owned = frame?.takeIf { owns(it.header.destinationTag, nowSeconds) } ?: return null
        val opened = (owned.container as? Container.IkInitiator)?.let { one.read(it) }
        return opened?.let { message ->
            val content = (MessageContent.decode(message.plaintext, Placement.MESSAGE_FIRST) as? Decoded.Valid)?.value
            val delivery =
                content?.takeIf { derivations.bound(owned, it, nowSeconds) }?.let {
                    delivery(message, it, keys.certificate.refresh(current, nowSeconds))
                }
            // An answered handshake has split already; destroying it again is harmless.
            message.handshake.destroy()
            delivery
        }
    }

    /**
     * A fire-and-forget `READ_RECEIPT` to the holder of [responder] listing [messageIds] in the order
     * they were read, for when no session with it is open (spec "Read receipts"): sealed like a first
     * message with this node's `SENDER_CERTIFICATE` and a fresh `CONVERSATION_SEED` for its reply-to
     * tag, but answered by nothing. `null` if [responder]'s keys can't be sealed to.
     *
     * @param messageIds 1 to [ReadReceipt.IDS_MAX] message IDs.
     */
    public fun readReceipt(
        responder: IdentityCertificate,
        messageIds: List<ByteArray>,
        expiry: UInt,
    ): ReadDraft? {
        val messageId = crypto.randomBytes(MESSAGE_ID_LENGTH)
        val seed = crypto.randomBytes(SEED)
        return try {
            val extensions =
                listOf(Tlv(Content.SENDER_CERTIFICATE, keys.certificate.encode()), Tlv(Content.CONVERSATION_SEED, seed))
            val plaintext = readPlaintext(messageId, expiry, messageIds, extensions, Placement.READ_FIRST)
            val (message, replay) = one.write(responder, plaintext) ?: return null
            replay.destroy()
            val secret = tags.conversationSecret(seed, keys.nodeId, derivations.nodeId(responder.ed25519Key))
            ReadDraft(
                messageId,
                expiry,
                Container.IkInitiator(message),
                { tags.publicTag(responder.x25519Key, it) },
                { tags.conversationTag(secret, RESPONDER_TO_INITIATOR, it) },
            )
        } finally {
            seed.fill(0)
        }
    }

    /**
     * What the fire-and-forget `READ_RECEIPT` in [bytes] reports read, or `null` to ignore it. It must
     * decode, carry one of this node's public tags ([owns]), read as message 1 to this node's static
     * key like [accept], and hold an aligned, padded read receipt plaintext as [readIds] checks with a
     * `CONVERSATION_SEED` and a valid `SENDER_CERTIFICATE` whose X25519 key is the Noise remote static
     * key. Nothing answers it.
     */
    public fun read(
        bytes: ByteArray,
        nowSeconds: Long,
    ): Acknowledgement? {
        val frame = (ReadReceipt.decode(bytes) as? Decoded.Valid)?.value
        val owned = frame?.takeIf { owns(it.header.destinationTag, nowSeconds) } ?: return null
        val opened = (owned.container as? Container.IkInitiator)?.let { one.read(it) }
        return opened?.let { message ->
            message.handshake.destroy()
            val content = (ReceiptContent.decode(message.plaintext, Placement.READ_FIRST) as? Decoded.Valid)?.value
            content?.let { read ->
                sender(message, read.extensions.associateBy { it.type })?.let { sender ->
                    readIds(owned.header, read, nowSeconds)?.let {
                        Acknowledgement(derivations.nodeId(sender.ed25519Key), it)
                    }
                }
            }
        }
    }

    // The delivery of [content], opened from [opened], if it carries a seed and a valid sender
    // certificate for its static key; its answer carries [refresh] if given.
    private fun delivery(
        opened: MessageOne.Opened,
        content: MessageContent,
        refresh: IdentityCertificate?,
    ): FirstDelivery? {
        val types = content.extensions.associateBy { it.type }
        return sender(opened, types)?.let {
            val seed = types.getValue(Content.CONVERSATION_SEED).value
            answered(opened.handshake, content, it, seed, refresh)
        }
    }

    // The valid sender certificate for [opened]'s static key among [types], if they also hold a seed.
    private fun sender(
        opened: MessageOne.Opened,
        types: Map<Int, Tlv>,
    ): IdentityCertificate? =
        types[Content.SENDER_CERTIFICATE]?.takeIf { Content.CONVERSATION_SEED in types }?.let {
            one.certified(it.value, opened.remoteStatic)
        }

    // [content] from the holder of [sender] with its answer: a receipt for it as message 2, written
    // with [handshake] and carrying [refresh] if given, after which the responder's session splits.
    // `null` if message 2 can't be written.
    private fun answered(
        handshake: NoiseHandshake,
        content: MessageContent,
        sender: IdentityCertificate,
        seed: ByteArray,
        refresh: IdentityCertificate?,
    ): FirstDelivery? {
        val senderNodeId = derivations.nodeId(sender.ed25519Key)
        val tombstone = Tombstone(content.messageId, content.k)
        val receiptId = crypto.randomBytes(MESSAGE_ID_LENGTH)
        val plaintext = receiptPlaintext(receiptId, content.expiry, listOf(tombstone), secured = true, refresh)
        // A post-quantum answer encapsulates to the initiator's KEM key, which can fail.
        val written =
            when (val answer = handshake.writeMessage(plaintext)) {
                is NoiseResult.Ok -> answer.value
                is NoiseResult.Failed -> return null
            }
        val session = handshake.session().expect("a written IK answer completes the handshake")
        val secret = tags.conversationSecret(seed, senderNodeId, keys.nodeId)
        val conversation = Conversation(crypto, session, secret, keys.certificate, senderNodeId, initiator = false)
        val container = Container.IkResponder(written)
        val answer = ReceiptDraft(senderNodeId, receiptId, content.expiry, listOf(tombstone), container)
        val message = Delivery(senderNodeId, content.payload, tombstone, content.expiry, content.readReceiptRequested)
        return FirstDelivery(sender, message, conversation, answer)
    }

    public companion object {
        private const val SEED = 32
    }
}

/**
 * `IK` or `IKhfs` message 1 for a secured node's [keys] (spec "First messages"): writes it to a
 * responder, with an HPKE seal in `PostQuantum`, and reads the ones sent to this node.
 */
internal class MessageOne(
    private val crypto: CryptoProvider,
    private val clock: Clock,
    private val keys: SecuredKeys,
) {
    private val derivations = Derivations(crypto)
    private val profile = keys.certificate.profile
    private val pattern = if (profile == WireProfile.POST_QUANTUM) NoisePattern.IK_HFS else NoisePattern.IK
    private val prologue = Derivations.e2ePrologue(Protocol.VERSION, profile)

    /**
     * Message 1 to the holder of [responder] carrying [plaintext], and the [MessageOneReplay] that owns
     * its ephemeral keys; `null` if [responder]'s keys can't be sealed to, with nothing left to wipe.
     */
    fun write(
        responder: IdentityCertificate,
        plaintext: ByteArray,
    ): Pair<ByteArray, MessageOneReplay>? {
        // Fixed ephemeral keys, so the opening can replay message 1 for each message 2 it tries.
        val kem = if (pattern == NoisePattern.IK_HFS) crypto.mlKem768KeyPair() else null
        val ephemeral = crypto.x25519KeyPair()
        val noiseKeys =
            NoiseKeys(keys.static, ephemeral = ephemeral, kemKeyPair = kem, remoteStatic = responder.x25519Key)
        val secrets = listOfNotNull(ephemeral.secretKey, kem?.secretKey)
        val start = { NoiseHandshake(crypto, pattern, NoiseRole.INITIATOR, prologue, noiseKeys) }
        val sealed = seal(responder, plaintext)
        if (sealed !== plaintext) plaintext.fill(0)
        val replay = sealed?.let { MessageOneReplay(it, secrets, start) }
        val written = replay?.let { owner -> owner.probe()?.let { it to owner } }
        if (written == null) {
            sealed?.fill(0)
            secrets.forEach { it.fill(0) }
        }
        return written
    }

    /** Message 1 [message] to this node, opened; `null` if it doesn't read or its HPKE seal doesn't open. */
    fun read(message: Container.IkInitiator): Opened? {
        val handshake = NoiseHandshake(crypto, pattern, NoiseRole.RESPONDER, prologue, NoiseKeys(keys.static))
        val read = handshake.readMessage(message.noiseMessage) as? NoiseResult.Ok ?: return null
        val remoteStatic = handshake.remoteStaticKey
        val plaintext = open(remoteStatic, read.value)
        if (plaintext == null) handshake.destroy()
        return plaintext?.let { Opened(handshake, remoteStatic, it) }
    }

    /** The certificate encoded in [bytes] if it is valid and binds [remoteStatic]. */
    fun certified(
        bytes: ByteArray,
        remoteStatic: ByteArray,
    ): IdentityCertificate? {
        val decoded = IdentityCertificate.decode(bytes) as? Decoded.Valid ?: return null
        val sender = derivations.nodeId(decoded.value.ed25519Key)
        val check = IdentityCertificate.validate(crypto, bytes, profile, sender, clock) as? CertificateCheck.Valid
        return check?.let { it.certificate.takeIf { held -> held.x25519Key.contentEquals(remoteStatic) } }
    }

    // The message 1 payload to [responder] carrying [plaintext]: sealed with HPKE in PostQuantum.
    private fun seal(
        responder: IdentityCertificate,
        plaintext: ByteArray,
    ): ByteArray? {
        val xWingKey = responder.xWingKey ?: return plaintext
        val info = Derivations.hpkeInfo(keys.static.publicKey, derivations.nodeId(responder.ed25519Key))
        return (Hpke(crypto).seal(xWingKey, info, plaintext) as? CryptoResult.Ok)?.value
    }

    // The padded plaintext of a message 1 [payload] from [remoteStatic]: opened in PostQuantum.
    private fun open(
        remoteStatic: ByteArray,
        payload: ByteArray,
    ): ByteArray? {
        val xWing = keys.xWing ?: return payload
        val info = Derivations.hpkeInfo(remoteStatic, keys.nodeId)
        return (Hpke(crypto).open(xWing.secretKey, info, payload) as? CryptoResult.Ok)?.value
    }

    /**
     * A message 1 that opened: the responder's [handshake], its sender's [remoteStatic] key and its
     * padded [plaintext].
     */
    class Opened(
        val handshake: NoiseHandshake,
        val remoteStatic: ByteArray,
        val plaintext: ByteArray,
    )
}

/**
 * The initiator's side of one message 1 (spec "Adopting"): [handshake] replays message 1, carrying
 * [payload], with its fixed ephemeral keys afresh, so each message 2 an [Opening] tries starts from
 * the same state. It owns those keys' [secrets] and zeroes them when destroyed (ADR 0023).
 */
internal class MessageOneReplay(
    private val payload: ByteArray,
    private val secrets: List<ByteArray>,
    private val start: () -> NoiseHandshake,
) {
    /** Message 1, written by a probe handshake that is destroyed after; `null` if it can't be written. */
    fun probe(): ByteArray? {
        val probe = start()
        val written = probe.writeMessage(payload)
        probe.destroy()
        return when (written) {
            is NoiseResult.Ok -> written.value
            is NoiseResult.Failed -> null
        }
    }

    /** A fresh initiator handshake that wrote message 1 again, waiting for message 2. */
    fun handshake(): NoiseHandshake = start().also { it.writeMessage(payload) }

    fun destroy() {
        payload.fill(0)
        secrets.forEach { it.fill(0) }
    }
}

/**
 * A secured node's end-to-end keys for one run: its [nodeId], X25519 [static] key pair, X-Wing key
 * pair in `PostQuantum` only, and the [certificate] that binds their public keys.
 */
public class SecuredKeys(
    public val nodeId: ByteArray,
    public val static: KeyPair,
    public val xWing: KeyPair?,
    public val certificate: IdentityCertificate,
)

/**
 * An opened first message: the sender's validated [certificate], the [message] with the sender's
 * NodeId, the responder's [conversation], and its [answer]: the delivery receipt that carries
 * message 2, which [conversation] frames and which is resent unchanged for every later copy (spec
 * "Answering").
 */
public class FirstDelivery(
    public val certificate: IdentityCertificate,
    public val message: Delivery,
    public val conversation: Conversation,
    public val answer: ReceiptDraft,
)

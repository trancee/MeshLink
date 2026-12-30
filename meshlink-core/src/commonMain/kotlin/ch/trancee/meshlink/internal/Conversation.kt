package ch.trancee.meshlink.internal

import ch.trancee.meshlink.internal.Protocol.K_LENGTH
import ch.trancee.meshlink.internal.Protocol.MESSAGE_ID_LENGTH

/** What sealed a secured [Draft]: the [Opening] of a first message, or the [Conversation] of a session frame. */
public sealed interface Sealer {
    /** The source tag of the frames it seals for [epoch]: the destination tag of the peer's answers. */
    public fun source(epoch: UInt): ByteArray
}

/**
 * A first message's open handshake (spec "Sessions", "Adopting"): [replay] gives the initiator's `IK`
 * or `IKhfs` state after message 1 of [messageId] afresh, so a message 2 that fails leaves it for the
 * real one; and the conversation [secret] between this node, which sent [local] in message 1, and
 * [responderNodeId]. It adopts one message 2, after which, or once [destroy]ed, its ephemeral keys are
 * zeroed (ADR 0023). The [secret] stays: open conversations keep deriving reply-to tags from it.
 */
public class Opening internal constructor(
    private val crypto: CryptoProvider,
    private val replay: MessageOneReplay,
    internal val secret: ByteArray,
    private val local: IdentityCertificate,
    private val responderNodeId: ByteArray,
    private val messageId: ByteArray,
) : Sealer {
    private val tags = EndToEndTags(Derivations(crypto))
    private var ended = false

    override fun source(epoch: UInt): ByteArray = tags.conversationTag(secret, RESPONDER_TO_INITIATOR, epoch)

    /**
     * The initiator's session from the message 2 in [bytes], or `null` to ignore it. It must decode
     * as a `DELIVERY_RECEIPT` with an `IK_RESPONDER` container whose only tombstone is this first
     * message's, read as message 2, and hold a receipt plaintext as [receiptChecked] checks at
     * [nowSeconds]. Only the first message 2 that reads is adopted; its `SENDER_CERTIFICATE`, if any, is the
     * session's [Conversation.refreshed].
     */
    public fun adopt(
        bytes: ByteArray,
        nowSeconds: Long,
    ): Conversation? {
        val frame = (DeliveryReceipt.decode(bytes) as? Decoded.Valid)?.value
        val container = frame?.container as? Container.IkResponder
        val tombstone = frame?.let { it.tombstones.singleOrNull() }
        val mine = tombstone != null && tombstone.messageId.contentEquals(messageId)
        val read =
            container?.takeIf { mine && !ended }?.let { ik ->
                val handshake = replay.handshake()
                val plaintext = (handshake.readMessage(ik.noiseMessage) as? NoiseResult.Ok)?.value
                val content = plaintext?.let { receiptChecked(frame, it, nowSeconds) }
                if (content == null) handshake.destroy()
                content?.let { handshake to it }
            }
        val (handshake, content) = read ?: return null
        val session = handshake.session().expect("a read IK answer completes the handshake")
        destroy()
        return Conversation(crypto, session, secret, local, responderNodeId, initiator = true).also {
            it.refreshed = senderCertificate(content)
        }
    }

    /** Zeroes the ephemeral keys; no message 2 is adopted after. */
    public fun destroy() {
        ended = true
        replay.destroy()
    }
}

/**
 * One end of an end-to-end session (spec "Sessions", "Conversation tags"): seals this node's
 * messages and receipts to the [peer] as kind `0x03` frames, tags them for the conversation [secret]'s
 * direction away from this end, and opens the peer's frames to the other direction. [local] is this end's
 * certificate the peer holds: the one it sealed the first message to, or the one this end sent in it.
 * [initiator] says whether this end sent the first message; [initiatorNodeId] is that end's NodeId.
 * [sent] and [received] count its frames.
 *
 * Not thread-safe: [owns] caches the incoming tags. A node calls it from its own dispatcher.
 */
public class Conversation(
    private val crypto: CryptoProvider,
    private val session: EndToEndSession,
    private val secret: ByteArray,
    public val local: IdentityCertificate,
    public val peer: ByteArray,
    public val initiator: Boolean,
) : Sealer {
    private val derivations = Derivations(crypto)

    /** The NodeId of the end that sent the first message. */
    public val initiatorNodeId: ByteArray = if (initiator) derivations.nodeId(local.ed25519Key) else peer

    /**
     * The `SENDER_CERTIFICATE` the peer attached to the last receipt this end opened, the message 2 that opened
     * the session or a later receipt (spec "Plaintext extensions"): unvalidated, `null` if it attached none.
     */
    public var refreshed: ByteArray? = null
        internal set

    private val tags = EndToEndTags(derivations)
    private val outgoing = if (initiator) INITIATOR_TO_RESPONDER else RESPONDER_TO_INITIATOR
    private val incoming = if (initiator) RESPONDER_TO_INITIATOR else INITIATOR_TO_RESPONDER
    private val window = EpochWindowTags.recognized { source(it) }

    /** The frames this end sealed. */
    public var sent: Int = 0
        private set

    /** The frames this end opened. */
    public var received: Int = 0
        private set

    /**
     * Zeroes the session's keys: it drafts and opens nothing more. The conversation [secret] stays, so its tags
     * still name the messages it sealed (ADR 0023).
     */
    public fun destroy() {
        session.destroy()
    }

    /**
     * A new message of [payload] to [peer] with [tombstone]'s `message_id` and secret, fresh ones if
     * `null`, sealed at the next nonce; `null` once the nonces run out. [readReceipt] asks the peer for a
     * read receipt; [tombstone] is the message's when it is sealed again after another session lapsed
     * (spec "Sessions").
     */
    public fun draft(
        payload: ByteArray,
        expiry: UInt,
        readReceipt: Boolean = false,
        tombstone: Tombstone? = null,
    ): Draft? {
        val kept = tombstone ?: Tombstone(crypto.randomBytes(MESSAGE_ID_LENGTH), crypto.randomBytes(K_LENGTH))
        val messageId = kept.messageId
        val k = kept.k
        val requested = listOfNotNull(Tlv(Content.READ_RECEIPT_REQUESTED, ByteArray(0)).takeIf { readReceipt })
        val content = MessageContent(messageId, expiry, k, requested, payload).encode(secured = true)
        val sealed = session.seal(content)?.also { sent++ }
        val commitment = derivations.tombstoneCommitment(k)
        return sealed?.let { Draft(peer, kept, expiry, commitment, it, this) }
    }

    /**
     * A `DELIVERY_RECEIPT` to [peer] for [tombstones], oldest first, with a fresh `message_id`, the
     * latest [expiry] of the acknowledged messages, their IDs in `MESSAGE_IDS` and [refresh], this node's
     * current certificate, in `SENDER_CERTIFICATE` if given; `null` once the nonces run out.
     */
    public fun receipt(
        tombstones: List<Tombstone>,
        expiry: UInt,
        refresh: IdentityCertificate? = null,
    ): ReceiptDraft? {
        val messageId = crypto.randomBytes(MESSAGE_ID_LENGTH)
        val plaintext = receiptPlaintext(messageId, expiry, tombstones, secured = true, refresh)
        val sealed = session.seal(plaintext)?.also { sent++ }
        return sealed?.let { ReceiptDraft(peer, messageId, expiry, tombstones, it) }
    }

    /**
     * A [listing] to [peer] listing [messageIds], with a fresh `message_id` and the latest [expiry] of the
     * listed messages; `null` once the nonces run out. A `READ_RECEIPT` lists them in the order they were
     * read; a `NOT_TAKEN` notice lists messages this end opened in this session but its app hasn't taken
     * (spec "Not-taken notices").
     *
     * @param messageIds 1 to [Listing.idsMax] message IDs.
     */
    public fun listing(
        messageIds: List<ByteArray>,
        expiry: UInt,
        listing: Listing = Listing.READ_RECEIPT,
    ): ReadDraft? {
        val messageId = crypto.randomBytes(MESSAGE_ID_LENGTH)
        val plaintext = readPlaintext(messageId, expiry, messageIds, emptyList(), listing.placement)
        val sealed = session.seal(plaintext)?.also { sent++ }
        return sealed?.let { ReadDraft(messageId, expiry, it, ::destination, ::source, listing) }
    }

    /** The destination tag of this end's frames for [epoch]. */
    public fun destination(epoch: UInt): ByteArray = tags.conversationTag(secret, outgoing, epoch)

    /** The source tag of this end's frames for [epoch], the peer's destination tag. */
    override fun source(epoch: UInt): ByteArray = tags.conversationTag(secret, incoming, epoch)

    /**
     * Whether [tag] is the peer's destination tag for an epoch [Derivations.recognized] at
     * [nowSeconds].
     */
    public fun owns(
        tag: ByteArray,
        nowSeconds: Long,
    ): Boolean = window.contains(tag, nowSeconds)

    /**
     * The peer's message in [bytes], or `null` to drop it. It must decode, carry one of the tags
     * [owns] at [nowSeconds], open as a kind `0x03` frame (spec "Transport"), and hold a plaintext
     * bound to its header (spec "Plaintext").
     */
    public fun accept(
        bytes: ByteArray,
        nowSeconds: Long,
    ): Delivery? {
        val frame = (MessageFrame.decode(bytes) as? Decoded.Valid)?.value
        val owned = frame?.takeIf { owns(it.header.destinationTag, nowSeconds) } ?: return null
        val plaintext = open(owned.container)
        val content = plaintext?.let { MessageContent.decode(it, Placement.MESSAGE_TRANSPORT) as? Decoded.Valid }?.value
        return content?.takeIf { derivations.bound(owned, it, nowSeconds) }?.let {
            Delivery(peer, it.payload, Tombstone(it.messageId, it.k), it.expiry, it.readReceiptRequested)
        }
    }

    /**
     * The IDs the peer's [listing] in [bytes] lists, or `null` to ignore it: the messages a
     * `READ_RECEIPT` reports read, or those a `NOT_TAKEN` notice reports not taken. It must decode,
     * carry one of the tags [owns] at [nowSeconds], open as a kind `0x03` frame, and hold a receipt
     * plaintext as [readIds] checks, with at most [Listing.idsMax] IDs.
     */
    public fun listed(
        bytes: ByteArray,
        nowSeconds: Long,
        listing: Listing = Listing.READ_RECEIPT,
    ): List<ByteArray>? {
        val (header, container) =
            listing.decode(bytes)?.takeIf { owns(it.first.destinationTag, nowSeconds) } ?: return null
        val plaintext = open(container)
        val content = plaintext?.let { (ReceiptContent.decode(it, listing.placement) as? Decoded.Valid)?.value }
        return content?.let { readIds(header, it, nowSeconds, listing.idsMax) }
    }

    /**
     * The IDs the peer's `DELIVERY_RECEIPT` in [bytes] acknowledges, or `null` to ignore it. It must
     * decode, carry one of the tags [owns] at [nowSeconds], open as a kind `0x03` frame, and hold a
     * receipt plaintext as [receiptChecked] checks. Its `SENDER_CERTIFICATE`, if any, becomes [refreshed].
     */
    public fun acknowledged(
        bytes: ByteArray,
        nowSeconds: Long,
    ): List<ByteArray>? {
        val frame = (DeliveryReceipt.decode(bytes) as? Decoded.Valid)?.value
        val owned = frame?.takeIf { owns(it.header.destinationTag, nowSeconds) }
        val plaintext = owned?.let { open(it.container) }
        val content = plaintext?.let { receiptChecked(owned, it, nowSeconds) } ?: return null
        refreshed = senderCertificate(content)
        return owned.tombstones.map { it.messageId }
    }

    private fun open(container: Container): ByteArray? {
        val opened = if (container is Container.Transport) session.open(container) else null
        if (opened !is EndToEndSession.Opened.Frame) return null
        received++
        return opened.plaintext
    }
}

/** The conversation-tag direction byte for frames the initiator sends. */
internal const val INITIATOR_TO_RESPONDER = 0x01

/** The conversation-tag direction byte for frames the responder sends, its reply to a first message included. */
internal const val RESPONDER_TO_INITIATOR = 0x02

/** The `MESSAGE` bytes of [draft], tagged for [epoch] with [hopLimit]. */
public fun Conversation.frame(
    draft: Draft,
    epoch: UInt,
    hopLimit: Int,
): ByteArray {
    val header = header(draft.messageId, draft.expiry, epoch, hopLimit)
    return MessageFrame(header, draft.commitment, draft.container).encode()
}

/** The `DELIVERY_RECEIPT` bytes of [receipt], tagged for [epoch] with [hopLimit]. */
public fun Conversation.frame(
    receipt: ReceiptDraft,
    epoch: UInt,
    hopLimit: Int,
): ByteArray {
    val header = header(receipt.messageId, receipt.expiry, epoch, hopLimit)
    return DeliveryReceipt(header, receipt.tombstones, receipt.container).encode()
}

private fun Conversation.header(
    messageId: ByteArray,
    expiry: UInt,
    epoch: UInt,
    hopLimit: Int,
): UnicastHeader = UnicastHeader(hopLimit, messageId, expiry, destination(epoch), source(epoch))

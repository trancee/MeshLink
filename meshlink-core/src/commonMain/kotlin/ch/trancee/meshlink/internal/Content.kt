package ch.trancee.meshlink.internal

import ch.trancee.meshlink.internal.Protocol.K_LENGTH
import ch.trancee.meshlink.internal.Protocol.MESSAGE_ID_LENGTH

/**
 * The end-to-end plaintext's content (spec "Plaintext"; ADR 0012 decision 11): a [MessageContent]
 * or a [ReceiptContent]. [encode] frames it as `u32(content_length) ‖ content ‖ padding`, where a
 * secured plaintext pads with zeros to a multiple of 32 B and an `unsecured` one has no padding.
 */
public sealed interface Content {
    /** Equals the routing header's `message_id`. */
    public val messageId: ByteArray

    /** Equals the routing header's `expiry`. */
    public val expiry: UInt

    /** The end-to-end TLVs. */
    public val extensions: List<Tlv>

    /** The framed plaintext, padded when [secured]. */
    public fun encode(secured: Boolean): ByteArray

    public companion object {
        private const val LENGTH = 4
        private const val BLOCK = 32

        internal const val SENDER_CERTIFICATE = 0x01

        /** The zero-length plaintext TLV asking the recipient for a read receipt (spec "Plaintext"). */
        internal const val READ_RECEIPT_REQUESTED = 0x04
        internal const val CONVERSATION_SEED = 0x82
        internal const val MESSAGE_IDS = 0x83

        /** The end-to-end TLV registry: type to fixed length, or `null` when the length varies. */
        internal val EXTENSIONS: Map<Int, Int?> =
            mapOf(
                SENDER_CERTIFICATE to null,
                READ_RECEIPT_REQUESTED to 0,
                CONVERSATION_SEED to BLOCK,
                MESSAGE_IDS to null,
            )

        /** Requires valid fields, with extensions that keep the TLV rules in one of [placements]. */
        internal fun requireFields(
            content: Content,
            placements: List<Placement>,
        ) {
            require(content.messageId.size == MESSAGE_ID_LENGTH) { "message_id must be $MESSAGE_ID_LENGTH bytes" }
            require(placements.any { Tlv.violation(content.extensions, it.extensions) == null }) {
                "extensions break the TLV rules"
            }
            require(Tlv.encode(content.extensions).size <= U16_MAX) { "extensions must fit a u16 length" }
        }

        internal fun frame(
            content: ByteArray,
            secured: Boolean,
        ): ByteArray {
            val framed = u32(content.size.toUInt()) + content
            return if (secured) framed + ByteArray((BLOCK - framed.size % BLOCK) % BLOCK) else framed
        }

        /** The content inside the framed [bytes], checking the padding rule for [secured]. */
        internal fun unframe(
            bytes: ByteArray,
            secured: Boolean,
        ): Decoded<ByteArray> {
            val end = if (bytes.size >= LENGTH) LENGTH + bytes.u32(0).toLong() else Long.MAX_VALUE
            return when {
                end > bytes.size -> Decoded.Invalid(DecodeError.TRUNCATED)
                !padded(bytes, end.toInt(), secured) -> Decoded.Invalid(DecodeError.BAD_PADDING)
                else -> Decoded.Valid(bytes.copyOfRange(LENGTH, end.toInt()))
            }
        }

        private fun padded(
            bytes: ByteArray,
            end: Int,
            secured: Boolean,
        ): Boolean {
            val padding = bytes.size - end
            return if (secured) {
                bytes.size % BLOCK == 0 && padding < BLOCK && (end until bytes.size).all { bytes[it] == ZERO }
            } else {
                padding == 0
            }
        }

        /**
         * The TLVs between [start] and [end] of [content], where [placement] fixes which are known;
         * [end] must not pass the content's end.
         */
        internal fun extensions(
            content: ByteArray,
            start: Int,
            end: Int,
            placement: Placement,
        ): Decoded<List<Tlv>> = Tlv.decode(content.copyOf(end), start, placement.extensions)

        private const val ZERO: Byte = 0
    }
}

/**
 * `MESSAGE` content: the header's [messageId] and [expiry], the tombstone secret [k], the
 * [extensions] and the app [payload].
 */
public class MessageContent(
    override val messageId: ByteArray,
    override val expiry: UInt,
    public val k: ByteArray,
    override val extensions: List<Tlv>,
    public val payload: ByteArray,
) : Content {
    init {
        Content.requireFields(this, Placement.MESSAGES)
        require(k.size == K_LENGTH) { "k must be $K_LENGTH bytes" }
        require(payload.size <= PAYLOAD_MAX) { "payload must be at most $PAYLOAD_MAX bytes, not ${payload.size}" }
    }

    override fun encode(secured: Boolean): ByteArray {
        val tlvs = Tlv.encode(extensions)
        return Content.frame(messageId + u32(expiry) + k + u16(tlvs.size) + tlvs + payload, secured)
    }

    public companion object {
        /** The largest app payload, in bytes (spec "Plaintext"). */
        public const val PAYLOAD_MAX: Int = 131_072

        /** The largest payload of a small message, in bytes: `unicast-payload-small-max` (spec "Size classes"). */
        public const val PAYLOAD_SMALL_MAX: Int = 4_096

        private const val EXPIRY_AT = MESSAGE_ID_LENGTH
        private const val K_AT = EXPIRY_AT + 4
        private const val EXTENSIONS_LENGTH_AT = K_AT + K_LENGTH
        private const val EXTENSIONS_AT = EXTENSIONS_LENGTH_AT + 2

        /** Decodes a framed message plaintext that travels in [placement]; never throws. */
        public fun decode(
            bytes: ByteArray,
            placement: Placement,
        ): Decoded<MessageContent> = Content.unframe(bytes, placement.secured).then { content(it, placement) }

        private fun content(
            bytes: ByteArray,
            placement: Placement,
        ): Decoded<MessageContent> {
            val complete = bytes.size >= EXTENSIONS_AT
            val end = if (complete) EXTENSIONS_AT + bytes.u16(EXTENSIONS_LENGTH_AT) else Int.MAX_VALUE
            return when {
                end > bytes.size -> {
                    Decoded.Invalid(DecodeError.TRUNCATED)
                }

                bytes.size - end > PAYLOAD_MAX -> {
                    Decoded.Invalid(DecodeError.OUT_OF_RANGE)
                }

                else -> {
                    Content.extensions(bytes, EXTENSIONS_AT, end, placement).then {
                        Decoded.Valid(message(bytes, it, end))
                    }
                }
            }
        }

        private fun message(
            bytes: ByteArray,
            extensions: List<Tlv>,
            end: Int,
        ): MessageContent =
            MessageContent(
                bytes.copyOf(MESSAGE_ID_LENGTH),
                bytes.u32(EXPIRY_AT),
                bytes.copyOfRange(K_AT, EXTENSIONS_LENGTH_AT),
                extensions,
                bytes.copyOfRange(end, bytes.size),
            )
    }
}

/** `DELIVERY_RECEIPT` and `READ_RECEIPT` content: the header's [messageId] and [expiry] and the [extensions]. */
public class ReceiptContent(
    override val messageId: ByteArray,
    override val expiry: UInt,
    override val extensions: List<Tlv>,
) : Content {
    init {
        Content.requireFields(this, Placement.RECEIPTS)
    }

    override fun encode(secured: Boolean): ByteArray {
        val tlvs = Tlv.encode(extensions)
        return Content.frame(messageId + u32(expiry) + u16(tlvs.size) + tlvs, secured)
    }

    public companion object {
        private const val EXPIRY_AT = MESSAGE_ID_LENGTH
        private const val EXTENSIONS_LENGTH_AT = EXPIRY_AT + 4
        private const val EXTENSIONS_AT = EXTENSIONS_LENGTH_AT + 2

        /** Decodes a framed receipt plaintext that travels in [placement]; never throws. */
        public fun decode(
            bytes: ByteArray,
            placement: Placement,
        ): Decoded<ReceiptContent> = Content.unframe(bytes, placement.secured).then { content(it, placement) }

        private fun content(
            bytes: ByteArray,
            placement: Placement,
        ): Decoded<ReceiptContent> {
            val complete = bytes.size >= EXTENSIONS_AT
            val end = if (complete) EXTENSIONS_AT + bytes.u16(EXTENSIONS_LENGTH_AT) else Int.MAX_VALUE
            return when {
                end > bytes.size -> {
                    Decoded.Invalid(DecodeError.TRUNCATED)
                }

                end < bytes.size -> {
                    Decoded.Invalid(DecodeError.TRAILING_BYTES)
                }

                else -> {
                    Content.extensions(bytes, EXTENSIONS_AT, end, placement).then {
                        Decoded.Valid(receipt(bytes, it))
                    }
                }
            }
        }

        private fun receipt(
            bytes: ByteArray,
            extensions: List<Tlv>,
        ): ReceiptContent = ReceiptContent(bytes.copyOf(MESSAGE_ID_LENGTH), bytes.u32(EXPIRY_AT), extensions)
    }
}

/**
 * Where an end-to-end plaintext travels: its frame and container [kind] (spec "Plaintext
 * extensions"). A placement allows some of the end-to-end TLVs; any other counts as unknown there, so
 * a misplaced critical TLV fails the plaintext and a misplaced other one is ignored.
 */
public enum class Placement(
    public val kind: Int,
    allowed: Set<Int>,
) {
    /** A first `MESSAGE`, kind `0x01`. */
    MESSAGE_FIRST(Container.IK_INITIATOR, setOf(SENDER, READ, SEED)),

    /** A `MESSAGE` in a session, kind `0x03`. */
    MESSAGE_TRANSPORT(Container.TRANSPORT, setOf(READ)),

    /** An `unsecured` `MESSAGE`, kind `0x04`. */
    MESSAGE_UNSECURED(Container.UNSECURED, setOf(READ)),

    /** A `DELIVERY_RECEIPT` carrying `IK` message 2, kind `0x02`. */
    DELIVERY_REPLY(Container.IK_RESPONDER, setOf(SENDER, IDS)),

    /** A `DELIVERY_RECEIPT` in a session, kind `0x03`. */
    DELIVERY_TRANSPORT(Container.TRANSPORT, setOf(SENDER, IDS)),

    /** An `unsecured` `DELIVERY_RECEIPT`, kind `0x04`. */
    DELIVERY_UNSECURED(Container.UNSECURED, setOf(IDS)),

    /** A first `READ_RECEIPT`, kind `0x01`. */
    READ_FIRST(Container.IK_INITIATOR, setOf(SENDER, SEED, IDS)),

    /** A `READ_RECEIPT` in a session, kind `0x03`. */
    READ_TRANSPORT(Container.TRANSPORT, setOf(IDS)),

    /** An `unsecured` `READ_RECEIPT`, kind `0x04`. */
    READ_UNSECURED(Container.UNSECURED, setOf(IDS)),

    /** A `NOT_TAKEN` notice, kind `0x03`. */
    NOT_TAKEN_TRANSPORT(Container.TRANSPORT, setOf(IDS)),
    ;

    /** Whether the plaintext is encrypted, so padded. */
    public val secured: Boolean get() = kind != Container.UNSECURED

    /** The TLVs known here: type to fixed length, or `null` when the length varies. */
    internal val extensions: Map<Int, Int?> = Content.EXTENSIONS.filterKeys { it in allowed }

    internal companion object {
        val MESSAGES: List<Placement> = listOf(MESSAGE_FIRST, MESSAGE_TRANSPORT, MESSAGE_UNSECURED)
        val RECEIPTS: List<Placement> = entries - MESSAGES.toSet()

        /** The placement of a `DELIVERY_RECEIPT` with container [kind], one a receipt decodes with. */
        fun delivery(kind: Int): Placement =
            when (kind) {
                Container.IK_RESPONDER -> DELIVERY_REPLY
                Container.TRANSPORT -> DELIVERY_TRANSPORT
                Container.UNSECURED -> DELIVERY_UNSECURED
                else -> throw IllegalArgumentException("a DELIVERY_RECEIPT has no container kind $kind")
            }
    }
}

private const val SENDER = Content.SENDER_CERTIFICATE
private const val SEED = Content.CONVERSATION_SEED
private const val READ = Content.READ_RECEIPT_REQUESTED
private const val IDS = Content.MESSAGE_IDS

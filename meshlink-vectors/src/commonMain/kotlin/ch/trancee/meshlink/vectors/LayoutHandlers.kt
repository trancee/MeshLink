package ch.trancee.meshlink.vectors

import ch.trancee.meshlink.internal.Advertisement
import ch.trancee.meshlink.internal.BroadcastFrame
import ch.trancee.meshlink.internal.CapabilityRecord
import ch.trancee.meshlink.internal.Container
import ch.trancee.meshlink.internal.Content
import ch.trancee.meshlink.internal.Decoded
import ch.trancee.meshlink.internal.DeliveryReceipt
import ch.trancee.meshlink.internal.FloodFrame
import ch.trancee.meshlink.internal.HandshakePayload
import ch.trancee.meshlink.internal.IdentityCertificate
import ch.trancee.meshlink.internal.LinkFrame
import ch.trancee.meshlink.internal.LinkRecord
import ch.trancee.meshlink.internal.LookupReply
import ch.trancee.meshlink.internal.LookupRequest
import ch.trancee.meshlink.internal.MessageContent
import ch.trancee.meshlink.internal.MessageFrame
import ch.trancee.meshlink.internal.NotTaken
import ch.trancee.meshlink.internal.Placement
import ch.trancee.meshlink.internal.ReadReceipt
import ch.trancee.meshlink.internal.ReceiptContent
import ch.trancee.meshlink.internal.RecordReader
import ch.trancee.meshlink.internal.RouteReply
import ch.trancee.meshlink.internal.RouteRequest
import ch.trancee.meshlink.internal.UnicastFrame
import ch.trancee.meshlink.internal.WireProfile
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.fail

/**
 * A handler for a layout file (`encoded` with `decoded` or `error`). A test with `decoded` must
 * decode to those fields; one that [roundTrips], by default a `valid` one, must also re-encode to
 * `encoded`, and every decoder input derived from it ([mutationInputs]) that decodes must re-encode
 * to itself. A test with `error` must fail with that error code.
 */
private fun <T> layout(
    decode: (VectorCase, ByteArray) -> Decoded<T>,
    encode: (VectorCase, T) -> ByteArray,
    fuzz: (ByteArray) -> Unit = {},
    roundTrips: (VectorCase) -> Boolean = { it.result == "valid" },
    assertFields: (Json, T) -> Unit,
): Handler =
    Handler("encoded") { case ->
        val encoded = case.hex("encoded")
        val result = decode(case, encoded)
        if (case.test.has("decoded")) {
            if (result !is Decoded.Valid) fail("decoded to ${(result as Decoded.Invalid).error.code}")
            val value = result.value
            assertFields(case.test["decoded"], value)
            if (roundTrips(case)) {
                assertEquals(case.test["encoded"].string, encode(case, value).hex(), "re-encoded")
                mutationInputs(encoded).forEach { input ->
                    when (val mutated = decode(case, input)) {
                        is Decoded.Valid -> assertContentEquals(input, encode(case, mutated.value), input.hex())
                        is Decoded.Invalid -> Unit
                    }
                    fuzz(input)
                }
            }
        } else {
            assertEquals(case.test["error"].string, assertIs<Decoded.Invalid>(result).error.code)
        }
    }

private fun Json.code(): Int = string.removePrefix("0x").toInt(HEX)

internal val advertisement: Handler =
    layout({ _, bytes -> Advertisement.decode(bytes) }, { _, value -> value.encode() }) { decoded, value ->
        assertEquals(decoded["layout_version"].int, Advertisement.LAYOUT_VERSION, "layout_version")
        assertEquals(decoded["flags"].int, value.flags, "flags")
        assertEquals(decoded["mesh_tag"].string, value.meshTag.hex(), "mesh_tag")
        assertEquals(decoded["resolvable_tag"].string, value.resolvableTag.hex(), "resolvable_tag")
        assertEquals(decoded["random"].string, value.random.hex(), "random")
    }

internal val capability: Handler =
    layout({ _, bytes -> CapabilityRecord.decode(bytes) }, { _, value -> value.encode() }) { decoded, value ->
        assertEquals(decoded["versions"].list.map { it["version"].int }, value.versions, "versions")
        assertEquals(
            decoded["extensions"].list.map { it["type"].code() to it["value"].string },
            value.extensions.map { it.type to it.value.hex() },
            "extensions",
        )
    }

internal val certificate: Handler =
    layout({ _, bytes -> IdentityCertificate.decode(bytes) }, { _, value -> value.encode() }) { decoded, value ->
        assertEquals(decoded["version"].int, IdentityCertificate.VERSION, "version")
        assertEquals(decoded["profile"].code(), value.profile.code, "profile")
        assertEquals(decoded["ed25519_key"].string, value.ed25519Key.hex(), "ed25519_key")
        assertEquals(decoded["x25519_key"].string, value.x25519Key.hex(), "x25519_key")
        val xWingKey = if (decoded.has("xwing_key")) decoded["xwing_key"].string else null
        assertEquals(xWingKey, value.xWingKey?.hex(), "xwing_key")
        assertEquals(decoded["not_before"].uInt, value.notBefore, "not_before")
        assertEquals(decoded["not_after"].uInt, value.notAfter, "not_after")
        assertEquals(decoded["signature"].string, value.signature.hex(), "signature")
    }

internal val handshakePayload: Handler =
    layout({ _, bytes -> HandshakePayload.decode(bytes) }, { _, value -> value.encode() }) { decoded, value ->
        assertEquals(
            decoded["tlvs"].list.map { it["type"].code() to it["value"].string },
            value.tlvs.map { it.type to it.value.hex() },
            "tlvs",
        )
    }

/** Every decoder input also runs through a [RecordReader] in [READER_CHUNK]-byte writes. */
internal val record: Handler =
    layout(
        { _, bytes -> LinkRecord.decode(bytes) },
        { _, body -> LinkRecord.encode(body) },
        { input ->
            val reader = RecordReader()
            input.toList().chunked(READER_CHUNK).forEach { reader.read(it.toByteArray()) }
        },
    ) { decoded, body -> assertEquals(decoded["body"].string, body.hex(), "body") }

/** The link-local frames whose codec exists, and the frames it refuses by type. */
internal val linkFrame: Handler =
    layout({ _, bytes -> LinkFrame.decode(bytes) }, { _, frame -> frame.encode() }) { decoded, frame ->
        when (frame) {
            is LinkFrame.Handshake -> {
                assertEquals(decoded["type"].code(), HANDSHAKE, "type")
                assertEquals(decoded["version"].int, frame.version, "version")
                assertEquals(decoded["step"].int, frame.step, "step")
                assertEquals(decoded["noise_message"].string, frame.noiseMessage.hex(), "noise_message")
            }

            is LinkFrame.PlainHello -> {
                assertEquals(decoded["type"].code(), PLAIN_HELLO, "type")
                assertEquals(decoded["version"].int, frame.version, "version")
                assertEquals(decoded["profile"].int, WireProfile.UNSECURED.code, "profile")
                assertEquals(decoded["mesh_id_digest"].string, frame.meshIdDigest.hex(), "mesh_id_digest")
                assertEquals(decoded["node_id"].string, frame.nodeId.hex(), "node_id")
            }

            is LinkFrame.Close -> {
                assertEquals(decoded["type"].code(), CLOSE, "type")
                assertEquals(decoded["reason"].int, frame.code, "reason")
            }

            is LinkFrame.Fragment -> {
                assertEquals(decoded["type"].code(), FRAGMENT, "type")
                assertEquals(decoded["stream_id"].int, frame.streamId, "stream_id")
                assertEquals(decoded["index"].int, frame.number or if (frame.last) LAST_BIT else 0, "index")
                assertEquals(decoded["data"].string, frame.data.hex(), "data")
            }

            LinkFrame.Rekey -> {
                assertEquals(decoded["type"].code(), REKEY, "type")
            }

            LinkFrame.BearerSwitch -> {
                assertEquals(decoded["type"].code(), BEARER_SWITCH, "type")
            }

            is LinkFrame.Busy -> {
                assertEquals(decoded["type"].code(), BUSY, "type")
                assertEquals(decoded["stream_id"].int, frame.streamId, "stream_id")
                assertEquals(decoded["reason"].int, frame.code, "reason")
            }

            is LinkFrame.NeighborList -> {
                assertEquals(decoded["type"].code(), NEIGHBOR_LIST, "type")
                assertEquals(decoded["own_id"].string, frame.ownId.hex(), "own_id")
                assertEquals(decoded["next_id"].string, frame.nextId.hex(), "next_id")
                val neighbors = decoded["neighbors"].list.map { it["id"].string }
                assertEquals(neighbors, frame.neighbors.map { it.hex() }, "neighbors")
            }

            is LinkFrame.Shuffle -> {
                assertEquals(decoded["type"].code(), SHUFFLE, "type")
                assertEquals(decoded["entries"].list.map { it["id"].string }, frame.entries.map { it.hex() }, "entries")
            }

            is LinkFrame.ShuffleReply -> {
                assertEquals(decoded["type"].code(), SHUFFLE_REPLY, "type")
                assertEquals(decoded["entries"].list.map { it["id"].string }, frame.entries.map { it.hex() }, "entries")
            }

            is LinkFrame.CatchUp -> {
                assertEquals(decoded["type"].code(), CATCH_UP, "type")
                assertEquals(decoded["offered"].list.map { it["message_id"].string }, frame.offered.map { it.hex() })
                val held = decoded["held"].list.map { it["message_id"].string to it["destination_tag"].string }
                assertEquals(held, frame.held.map { it.messageId.hex() to it.destinationTag.hex() }, "held")
                val tombstones = decoded["tombstones"].list.map { it["message_id"].string to it["k"].string }
                assertEquals(tombstones, frame.tombstones.map { it.messageId.hex() to it.k.hex() }, "tombstones")
            }

            is LinkFrame.Ihave -> {
                assertEquals(decoded["type"].code(), IHAVE, "type")
                val ids = decoded["message_ids"].list.map { it["message_id"].string }
                assertEquals(ids, frame.messageIds.map { it.hex() }, "message_ids")
            }

            is LinkFrame.Graft -> {
                assertEquals(decoded["type"].code(), GRAFT, "type")
                assertEquals(decoded["message_id"].string, frame.messageId.hex(), "message_id")
            }

            LinkFrame.Prune -> {
                assertEquals(decoded["type"].code(), PRUNE, "type")
            }

            is LinkFrame.ResolvingKeyUpdate -> {
                assertEquals(decoded["type"].code(), RESOLVING_KEY_UPDATE, "type")
                assertEquals(decoded["resolving_key"].string, frame.next.key.hex(), "resolving_key")
                assertEquals(decoded["not_after"].uInt, frame.next.notAfter, "not_after")
            }

            is LinkFrame.Credit -> {
                assertEquals(decoded["type"].code(), CREDIT, "type")
                assertEquals(decoded["credits"].int, frame.credits, "credits")
            }
        }
    }

internal val messageFrame: Handler =
    layout({ _, bytes -> MessageFrame.decode(bytes) }, { _, frame -> frame.encode() }) { decoded, frame ->
        assertEquals(decoded["type"].code(), MessageFrame.TYPE, "type")
        assertEquals(decoded["hop_limit"].int, frame.header.hopLimit, "hop_limit")
        assertEquals(decoded["message_id"].string, frame.header.messageId.hex(), "message_id")
        assertEquals(decoded["expiry"].uInt, frame.header.expiry, "expiry")
        assertEquals(decoded["destination_tag"].string, frame.header.destinationTag.hex(), "destination_tag")
        assertEquals(decoded["source_tag"].string, frame.header.sourceTag.hex(), "source_tag")
        assertEquals(decoded["commitment"].string, frame.commitment.hex(), "commitment")
        assertContainer(decoded["container"], frame.container)
    }

internal val deliveryReceipt: Handler =
    layout({ _, bytes -> DeliveryReceipt.decode(bytes) }, { _, frame -> frame.encode() }) { decoded, frame ->
        assertEquals(decoded["type"].code(), DeliveryReceipt.TYPE, "type")
        assertEquals(decoded["hop_limit"].int, frame.header.hopLimit, "hop_limit")
        assertEquals(decoded["message_id"].string, frame.header.messageId.hex(), "message_id")
        assertEquals(decoded["expiry"].uInt, frame.header.expiry, "expiry")
        assertEquals(decoded["destination_tag"].string, frame.header.destinationTag.hex(), "destination_tag")
        assertEquals(decoded["source_tag"].string, frame.header.sourceTag.hex(), "source_tag")
        assertEquals(
            decoded["tombstones"].list.map { it["message_id"].string to it["k"].string },
            frame.tombstones.map { it.messageId.hex() to it.k.hex() },
            "tombstones",
        )
        assertContainer(decoded["container"], frame.container)
    }

internal val readReceipt: Handler =
    layout({ _, bytes -> ReadReceipt.decode(bytes) }, { _, frame -> frame.encode() }) { decoded, frame ->
        assertEquals(decoded["type"].code(), ReadReceipt.TYPE, "type")
        assertEquals(decoded["hop_limit"].int, frame.header.hopLimit, "hop_limit")
        assertEquals(decoded["message_id"].string, frame.header.messageId.hex(), "message_id")
        assertEquals(decoded["expiry"].uInt, frame.header.expiry, "expiry")
        assertEquals(decoded["destination_tag"].string, frame.header.destinationTag.hex(), "destination_tag")
        assertEquals(decoded["source_tag"].string, frame.header.sourceTag.hex(), "source_tag")
        assertContainer(decoded["container"], frame.container)
    }

internal val notTaken: Handler =
    layout({ _, bytes -> NotTaken.decode(bytes) }, { _, frame -> frame.encode() }) { decoded, frame ->
        assertEquals(decoded["type"].code(), NotTaken.TYPE, "type")
        assertEquals(decoded["hop_limit"].int, frame.header.hopLimit, "hop_limit")
        assertEquals(decoded["message_id"].string, frame.header.messageId.hex(), "message_id")
        assertEquals(decoded["expiry"].uInt, frame.header.expiry, "expiry")
        assertEquals(decoded["destination_tag"].string, frame.header.destinationTag.hex(), "destination_tag")
        assertEquals(decoded["source_tag"].string, frame.header.sourceTag.hex(), "source_tag")
        assertContainer(decoded["container"], frame.container)
    }

internal val broadcastFrame: Handler =
    layout({ _, bytes -> BroadcastFrame.decode(bytes) }, { _, frame -> frame.encode() }) { decoded, frame ->
        assertEquals(decoded["type"].code(), BroadcastFrame.TYPE, "type")
        assertEquals(decoded["hop_limit"].int, frame.header.hopLimit, "hop_limit")
        assertEquals(decoded["message_id"].string, frame.header.messageId.hex(), "message_id")
        assertEquals(decoded["expiry"].uInt, frame.header.expiry, "expiry")
        assertContainer(decoded["container"], frame.container)
    }

/** An unknown flood type: `acceptable`, relayed by its header, so it round-trips and is mutated too. */
internal val floodFrame: Handler =
    layout(
        { _, bytes -> FloodFrame.decode(bytes) },
        { _, frame -> frame.encode() },
        roundTrips = { true },
    ) { decoded, frame ->
        assertEquals(decoded["type"].code(), frame.type, "type")
        assertEquals(decoded["hop_limit"].int, frame.header.hopLimit, "hop_limit")
        assertEquals(decoded["message_id"].string, frame.header.messageId.hex(), "message_id")
        assertEquals(decoded["expiry"].uInt, frame.header.expiry, "expiry")
        assertEquals(decoded["body"].string, frame.body.hex(), "body")
    }

private fun assertContainer(
    container: Json,
    actual: Container,
) {
    assertEquals(container["kind"].code(), actual.kind, "container.kind")
    when (actual) {
        is Container.IkInitiator -> {
            assertEquals(container["noise_message"].string, actual.noiseMessage.hex(), "container.noise_message")
        }

        is Container.IkResponder -> {
            assertEquals(container["noise_message"].string, actual.noiseMessage.hex(), "container.noise_message")
        }

        is Container.Transport -> {
            assertEquals(container["nonce"].uLong, actual.nonce, "container.nonce")
            assertEquals(container["ciphertext"].string, actual.ciphertext.hex(), "container.ciphertext")
        }

        is Container.Unsecured -> {
            assertEquals(container["sender_node_id"].string, actual.senderNodeId.hex(), "container.sender_node_id")
            assertEquals(container["plaintext"].string, actual.plaintext.hex(), "container.plaintext")
        }

        is Container.SignedBroadcast -> {
            assertEquals(container["origin_key"].string, actual.originKey.hex(), "container.origin_key")
            assertEquals(container["payload"].string, actual.payload.hex(), "container.payload")
            assertEquals(container["signature"].string, actual.signature.hex(), "container.signature")
        }
    }
}

internal val routeRequest: Handler =
    layout({ _, bytes -> RouteRequest.decode(bytes) }, { _, frame -> frame.encode() }) { decoded, frame ->
        assertEquals(decoded["type"].code(), RouteRequest.TYPE, "type")
        assertEquals(decoded["hop_limit"].int, frame.header.hopLimit, "hop_limit")
        assertEquals(decoded["message_id"].string, frame.header.messageId.hex(), "message_id")
        assertEquals(decoded["expiry"].uInt, frame.header.expiry, "expiry")
        assertEquals(decoded["target_tag"].string, frame.targetTag.hex(), "target_tag")
        assertEquals(decoded["origin_tag"].string, frame.originTag.hex(), "origin_tag")
        assertEquals(decoded["origin_sequence"].uInt, frame.originSequence, "origin_sequence")
        assertEquals(decoded["target_sequence"].uInt, frame.targetSequence, "target_sequence")
        assertEquals(decoded["hop_count"].int, frame.hopCount, "hop_count")
    }

internal val routeReply: Handler =
    layout({ _, bytes -> RouteReply.decode(bytes) }, { _, frame -> frame.encode() }) { decoded, frame ->
        assertEquals(decoded["type"].code(), RouteReply.TYPE, "type")
        assertEquals(decoded["hop_limit"].int, frame.header.hopLimit, "hop_limit")
        assertEquals(decoded["message_id"].string, frame.header.messageId.hex(), "message_id")
        assertEquals(decoded["expiry"].uInt, frame.header.expiry, "expiry")
        assertEquals(decoded["destination_tag"].string, frame.header.destinationTag.hex(), "destination_tag")
        assertEquals(decoded["source_tag"].string, frame.header.sourceTag.hex(), "source_tag")
        assertEquals(decoded["target_tag"].string, frame.targetTag.hex(), "target_tag")
        assertEquals(decoded["target_sequence"].uInt, frame.targetSequence, "target_sequence")
        assertEquals(decoded["hop_count"].int, frame.hopCount, "hop_count")
    }

internal val lookupRequest: Handler =
    layout({ _, bytes -> LookupRequest.decode(bytes) }, { _, frame -> frame.encode() }) { decoded, frame ->
        assertEquals(decoded["type"].code(), LookupRequest.TYPE, "type")
        assertEquals(decoded["hop_limit"].int, frame.header.hopLimit, "hop_limit")
        assertEquals(decoded["message_id"].string, frame.header.messageId.hex(), "message_id")
        assertEquals(decoded["expiry"].uInt, frame.header.expiry, "expiry")
        assertEquals(decoded["salt"].string, frame.salt.hex(), "salt")
        assertEquals(decoded["lookup_tag"].string, frame.lookupTag.hex(), "lookup_tag")
        assertEquals(decoded["ephemeral_key"].string, frame.ephemeralKey.hex(), "ephemeral_key")
    }

internal val lookupReply: Handler =
    layout({ _, bytes -> LookupReply.decode(bytes) }, { _, frame -> frame.encode() }) { decoded, frame ->
        assertEquals(decoded["type"].code(), LookupReply.TYPE, "type")
        assertEquals(decoded["hop_limit"].int, frame.header.hopLimit, "hop_limit")
        assertEquals(decoded["message_id"].string, frame.header.messageId.hex(), "message_id")
        assertEquals(decoded["expiry"].uInt, frame.header.expiry, "expiry")
        assertEquals(decoded["destination_tag"].string, frame.header.destinationTag.hex(), "destination_tag")
        assertEquals(decoded["source_tag"].string, frame.header.sourceTag.hex(), "source_tag")
        assertEquals(decoded["ephemeral_key"].string, frame.ephemeralKey.hex(), "ephemeral_key")
        assertEquals(decoded["sealed_certificate"].string, frame.sealedCertificate.hex(), "sealed_certificate")
    }

/** An unknown unicast type: `acceptable`, relayed by its header, so it round-trips and is mutated too. */
internal val unicastFrame: Handler =
    layout(
        { _, bytes -> UnicastFrame.decode(bytes) },
        { _, frame -> frame.encode() },
        roundTrips = { true },
    ) { decoded, frame ->
        assertEquals(decoded["type"].code(), frame.type, "type")
        assertEquals(decoded["hop_limit"].int, frame.header.hopLimit, "hop_limit")
        assertEquals(decoded["message_id"].string, frame.header.messageId.hex(), "message_id")
        assertEquals(decoded["expiry"].uInt, frame.header.expiry, "expiry")
        assertEquals(decoded["destination_tag"].string, frame.header.destinationTag.hex(), "destination_tag")
        assertEquals(decoded["source_tag"].string, frame.header.sourceTag.hex(), "source_tag")
        assertEquals(decoded["body"].string, frame.body.hex(), "body")
    }

/** The placement a vector group names, such as `MESSAGE 0x01`. */
private fun placement(name: String): Placement =
    when (name) {
        "MESSAGE 0x01" -> Placement.MESSAGE_FIRST
        "MESSAGE 0x03" -> Placement.MESSAGE_TRANSPORT
        "MESSAGE 0x04" -> Placement.MESSAGE_UNSECURED
        "DELIVERY_RECEIPT 0x02" -> Placement.DELIVERY_REPLY
        "DELIVERY_RECEIPT 0x03" -> Placement.DELIVERY_TRANSPORT
        "DELIVERY_RECEIPT 0x04" -> Placement.DELIVERY_UNSECURED
        "READ_RECEIPT 0x01" -> Placement.READ_FIRST
        "READ_RECEIPT 0x03" -> Placement.READ_TRANSPORT
        "READ_RECEIPT 0x04" -> Placement.READ_UNSECURED
        "NOT_TAKEN 0x03" -> Placement.NOT_TAKEN_TRANSPORT
        else -> fail("unknown placement $name")
    }

/** `inner-plaintext.json`: [message] for the `inner-message` groups, else receipts; `placement` per group. */
internal fun innerContent(message: Boolean): Handler =
    layout<Content>(
        { case, bytes ->
            val placement = placement(case.group["placement"].string)
            if (message) MessageContent.decode(bytes, placement) else ReceiptContent.decode(bytes, placement)
        },
        { case, content -> content.encode(placement(case.group["placement"].string).secured) },
    ) { decoded, content ->
        assertEquals(decoded["message_id"].string, content.messageId.hex(), "message_id")
        assertEquals(decoded["expiry"].uInt, content.expiry, "expiry")
        assertEquals(
            decoded["extensions"].list.map { it["type"].code() to it["value"].string },
            content.extensions.map { it.type to it.value.hex() },
            "extensions",
        )
        if (content is MessageContent) {
            assertEquals(decoded["k"].string, content.k.hex(), "k")
            assertEquals(decoded["payload"].string, content.payload.hex(), "payload")
        }
    }

private const val HEX = 16
private const val READER_CHUNK = 5
private const val FRAGMENT = 0x01
private const val HANDSHAKE = 0x02
private const val PLAIN_HELLO = 0x03
private const val CLOSE = 0x04
private const val REKEY = 0x05
private const val BUSY = 0x06
private const val NEIGHBOR_LIST = 0x07
private const val SHUFFLE = 0x08
private const val SHUFFLE_REPLY = 0x09
private const val CATCH_UP = 0x0A
private const val IHAVE = 0x0B
private const val GRAFT = 0x0C
private const val PRUNE = 0x0D
private const val RESOLVING_KEY_UPDATE = 0x0E
private const val BEARER_SWITCH = 0x0F
private const val CREDIT = 0x10
private const val LAST_BIT = 0x8000

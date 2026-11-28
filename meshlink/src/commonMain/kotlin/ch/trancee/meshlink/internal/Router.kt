package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DensityClass
import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.DiagnosticEvent.RelayRateLimited.Frame
import ch.trancee.meshlink.NodeId

/** What [Router] needs from the node's end-to-end layer; called on the node's dispatcher. */
internal interface Endpoint {
    /** Whether routing [tag] is this node's at Unix second [nowSeconds]. */
    fun owns(
        tag: ByteArray,
        nowSeconds: Long,
    ): Boolean

    /** Takes a `MESSAGE` [frame] for this node; says whether it accepted it. */
    fun deliver(
        frame: ByteArray,
        nowSeconds: Long,
    ): Boolean

    /** This node's end of delivery receipts. */
    val acknowledger: Acknowledger

    /** This node's current routing tag to answer route requests from a route it knows; `null` if it has none. */
    fun tag(): ByteArray?

    /** A route discovery found a route to [tag]. */
    fun found(tag: ByteArray)

    /** Whether the mesh's profile carries end-to-end container [kind]; relays drop the others. */
    fun carries(kind: Int): Boolean
}

/**
 * This node's end of delivery and read receipts (spec "Delivery receipts", "Read receipts"); called on
 * the node's dispatcher.
 */
internal interface Acknowledger {
    /** Takes a later copy of a `MESSAGE` [frame] this node accepted: its receipt goes again. */
    fun repeated(
        frame: ByteArray,
        nowSeconds: Long,
    )

    /** Takes a `DELIVERY_RECEIPT` [frame] for this node. */
    fun acknowledged(
        frame: ByteArray,
        nowSeconds: Long,
    )

    /** Takes a `READ_RECEIPT` [frame] for this node. */
    fun read(
        frame: ByteArray,
        nowSeconds: Long,
    )
}

/**
 * Where [Router] hands what it does not handle itself: flood types other than route requests to
 * [floods], a secured node's lookup frames to its [lookups] (an `unsecured` node has none), and
 * diagnostic events to [diagnose].
 */
internal class Handoff(
    val floods: Floods,
    val lookups: Lookups? = null,
    val diagnose: (DiagnosticEvent) -> Unit = {},
    val limits: Admission = Admission.ALL,
)

/**
 * Unicast routing (spec "Unicast forwarding", "Origin behavior" and "Route discovery"): processes
 * the frames for this node, relays the others by their header alone, runs route discovery, and
 * places this node's own frames in [lanes]. Flood types other than route requests go to the
 * [handoff]'s floods.
 *
 * A secured node passes its lookups the lookup requests, each new one leaving a reverse route keyed
 * by its salt, and the replies to its own lookups. It relays each other lookup reply on the reverse
 * route of its salt only, the first per salt (spec "Certificate lookup"). An `unsecured` node has
 * no lookups, and relays lookup frames by their headers.
 *
 * [routes] are the node's routes; [random] makes message ids. It reports each frame dropped as
 * untimely and each relayed unicast of a type it does not know to the [handoff]'s diagnose. Runs on
 * the node's serial dispatcher.
 */
internal class Router(
    private val clock: Clock,
    private val lanes: Lanes,
    private val routes: Routes,
    random: (size: Int) -> ByteArray,
    private val endpoint: Endpoint,
    handoff: Handoff,
) {
    private val floods = handoff.floods
    private val lookups = handoff.lookups
    private val diagnose = handoff.diagnose
    private val limits = handoff.limits
    private val seen = MessageIds()
    private val travelled = mutableMapOf<String, Int>()
    private val attempts = Attempts()
    private val delivered = MessageIds()

    /** This node's hand-over of the unicasts it holds for others. */
    val handOver: HandOver = HandOver(clock, lanes, routes, endpoint, floods.tombstones, delivered)
    private val discovery =
        RouteDiscovery(clock, lanes, routes, random, endpoint) { tag, peer ->
            endpoint.found(tag)
            handOver.flush(tag, peer)
        }

    /** A routed frame arrived from linked [peer]. */
    fun received(
        peer: NodeId,
        bytes: ByteArray,
    ) {
        val nowSeconds = clock.wallClockMillis() / MILLIS_PER_SECOND
        val flood = bytes.isNotEmpty() && bytes[0].toInt() and FLOOD_MASK == FLOOD_TYPES
        if (flood) return flooded(peer, bytes, nowSeconds)
        val frame = admitted(bytes, nowSeconds) ?: return
        when {
            frame.type == LookupReply.TYPE && lookups?.replied(lookupReply(bytes)) == true -> {}

            endpoint.owns(frame.header.destinationTag, nowSeconds) -> {
                accept(peer, frame, bytes, nowSeconds)
            }

            else -> {
                relay(peer, frame, bytes)
            }
        }
    }

    /**
     * Places this node's [parcel] for the destination whose current tag is [tag] as [reach] says: on
     * an active route unless [search] or [Reach.FLOOD], a large message's only one found by route
     * request. Without one, a [Reach.ROUTE_OR_FLOOD] frame floods to every link within the flood
     * radius, a [Reach.FLOOD] or [Reach.ROUTE_OR_WIDE] one with the maximum hop limit, while a
     * [Reach.ROUTE] frame does not go; a route request from [origin] goes alongside unless
     * [Reach.FLOOD] or [Reach.ROUTE_OR_WIDE], and none without an [origin]. [parcel] makes the frame
     * for a hop limit; each send of a `message_id` carries the next `attempt` (D-61). Returns the hop
     * count of the route it went on, 0 for a route without one, or `null` if it did not go on a route.
     */
    fun originate(
        tag: ByteArray,
        origin: ByteArray?,
        reach: Reach,
        search: Boolean,
        parcel: (hopLimit: Int) -> Parcel,
    ): Int? {
        val now = clock.monotonicMillis()
        val flood = reach == Reach.FLOOD
        val route = if (flood || search) null else routes.use(tag, now, discovered = reach == Reach.ROUTE)
        val broadcast = flood || reach == Reach.ROUTE_OR_WIDE
        if (!broadcast && route == null && origin != null) {
            discovery.search(tag, origin, clock.wallClockMillis() / MILLIS_PER_SECOND)
        }
        if (reach == Reach.ROUTE && route == null) return null
        val slack = ProtoRetry.receiptSlack
        val hops = travelled[tag.toHexString()]
        val capped = if (slack != null && reach == Reach.ROUTE_OR_WIDE && route == null && hops != null) minOf(HOP_LIMIT_MAX, hops + slack) else null
        if (reach == Reach.ROUTE_OR_WIDE && route == null) ProtoRetry.count("receipt.wide.${if (capped != null) "capped" else "uncapped"}", 1)
        val all = ProtoRetry.receiptHops?.takeIf { reach == Reach.ROUTE_OR_WIDE }?.let { k ->
            maxOf(hops ?: 0, route?.hops ?: 0).takeIf { it > 0 }?.let { minOf(HOP_LIMIT_MAX, it + k) }
        }
        if (reach == Reach.ROUTE_OR_WIDE) ProtoRetry.count("receipt.hops.${if (all != null) "capped" else "uncapped"}", 1)
        val made = parcel(all ?: capped ?: if (broadcast || route != null) HOP_LIMIT_MAX else FLOOD_RADIUS)
        val attempt = attempts.next(made.messageId)
        seen.put(made.messageId + attempt.toByte(), now + SEEN_WINDOW_MILLIS)
        val render = { UnicastHeader.attempted(made.render(), attempt) }
        val sent = Parcel(made.messageId, made.relayed, render, made.wanted, made.kind, made.settle)
        val targets = if (route != null) listOf(route.peer) else lanes.peers
        val how = if (route != null) "route" else "flood"
        ProtoRetry.count("origin.${made.kind}.${if (attempt == 0) "first" else "again"}.$how", targets.size)
        targets.forEach { lanes.put(it, sent) }
        return route?.hops
    }

    /** The link to [peer] closed: routes through it go. */
    fun unlinked(peer: NodeId) {
        routes.unlinked(peer)
        limits.unlinked(peer)
    }

    // A frame that decodes, is timely and is carried by this mesh's profile; otherwise null.
    private fun admitted(
        bytes: ByteArray,
        nowSeconds: Long,
    ): UnicastFrame? {
        val decoded = UnicastFrame.decode(bytes)
        return when {
            decoded !is Decoded.Valid -> null

            fresh(
                decoded.value.header.expiry
                    .toLong(),
                nowSeconds,
                diagnose,
            ) && carried(decoded.value.type, bytes) -> decoded.value

            else -> null
        }
    }

    // A flood frame, dropped unless timely: route requests go to route discovery, a secured node's
    // lookup requests to its lookups, other flood types to flood forwarding.
    private fun flooded(
        peer: NodeId,
        bytes: ByteArray,
        nowSeconds: Long,
    ) {
        val decoded = FloodFrame.decode(bytes) as? Decoded.Valid ?: return
        if (!fresh(
                decoded.value.header.expiry
                    .toLong(),
                nowSeconds,
                diagnose,
            )
        ) {
            return
        }
        val type = bytes[0].toInt() and BYTE
        when {
            type == RouteRequest.TYPE -> {
                (RouteRequest.decode(bytes) as? Decoded.Valid)?.let { request ->
                    val admits = { limits.admits(peer, Frame.RouteRequest, null) }
                    discovery.requested(peer, request.value, nowSeconds, admits)
                }
            }

            type == LookupRequest.TYPE && lookups != null -> {
                val request = (LookupRequest.decode(bytes) as? Decoded.Valid)?.value
                val admits = { limits.admits(peer, Frame.LookupRequest, null) }
                if (request != null && lookups.answers.requested(peer, request, nowSeconds, admits)) {
                    routes.learn(request.salt, peer, clock.monotonicMillis())
                }
            }

            else -> {
                floods.received(peer, bytes, nowSeconds) { frame, origin -> limits.admits(peer, frame, origin) }
            }
        }
    }

    // Steps 2 to 6 of spec "Unicast forwarding". A relay does not retry: a refused write drops the frame.
    private fun relay(
        peer: NodeId,
        frame: UnicastFrame,
        bytes: ByteArray,
    ) {
        val now = clock.monotonicMillis()
        val sighting = frame.header.messageId + frame.header.attempt.toByte()
        if (seen.has(sighting, now)) return
        routes.learn(frame.header.sourceTag, peer, now)
        handOver.flush(frame.header.sourceTag, peer)
        if (frame.type == DeliveryReceipt.TYPE) {
            val receipt = receipt(bytes)
            floods.tombstones.relayed(receipt.tombstones, receipt.header.expiry.toLong(), clock.wallClockMillis())
        }
        val relayed = if (frame.header.hopLimit > 1) relayed(peer, frame, bytes) else null
        val targets = relayed?.let { targets(peer, frame, bytes.size, now) }
        if (relayed == null || targets == null) return
        seen.put(sighting, now + SEEN_WINDOW_MILLIS)
        val name =
            when (frame.type) {
                MessageFrame.TYPE -> "MESSAGE"
                DeliveryReceipt.TYPE -> "RECEIPT"
                ReadReceipt.TYPE -> "READ"
                RouteReply.TYPE -> "RREPLY"
                else -> "OTHER"
            }
        val again = if (frame.header.attempt == 0) "first" else "again"
        ProtoRetry.count("relay.$name.$again", targets.size)
        if (frame.type == DeliveryReceipt.TYPE) {
            val lapsed = routes.lapsedFor(frame.header.destinationTag, now)
            val how =
                when {
                    routes.active(frame.header.destinationTag, now) != null -> "route"
                    lapsed == null -> {
                        val key = frame.header.destinationTag.toHexString()
                        when (key) {
                            in routes.unlinkedTags -> "flood.unlinked"
                            in routes.everLearned -> "flood.evicted"
                            else -> "flood.never"
                        }
                    }
                    lapsed < 6_000 -> "flood.lapsed<6s"
                    lapsed < 30_000 -> "flood.lapsed<30s"
                    else -> "flood.lapsed>=30s"
                }
            ProtoRetry.count("relay.RECEIPT.$how", targets.size)
            ProtoRetry.count("relay.RECEIPT.$how.frames", 1)
        }
        val kind = if (frame.type == MessageFrame.TYPE) Parcel.Kind.MESSAGE else Parcel.Kind.OTHER
        targets.forEach { lanes.put(it, Parcel(frame.header.messageId, relayed = true, { relayed }, kind = kind) {}) }
        if (frame.type !in UNICAST_TYPES) diagnose(DiagnosticEvent.UnknownRoutedFrameRelayed(frame.type))
        handOver.relayed(peer, frame, relayed)
    }

    // The links a relayed frame from [peer] goes on: its active route, else every other link for a
    // small frame; null drops it. A secured node's lookup reply goes on a route only, and only the
    // first per salt.
    private fun targets(
        peer: NodeId,
        frame: UnicastFrame,
        size: Int,
        now: Long,
    ): List<NodeId>? {
        val route = routes.use(frame.header.destinationTag, now)?.peer
        return when {
            frame.type == LookupReply.TYPE && lookups != null -> {
                route
                    ?.takeIf { lookups.answers.passes(frame.header.destinationTag, frame.header.expiry.toLong()) }
                    ?.let(::listOf)
            }

            route != null -> {
                listOf(route)
            }

            size <= Reassembly.FRAME_SMALL_MAX -> {
                (lanes.peers - peer).takeIf { limits.admits(peer, Frame.Unicast, null) }
            }

            else -> {
                null
            }
        }
    }

    // A MESSAGE, DELIVERY_RECEIPT or READ_RECEIPT must decode and carry a container kind the profile allows, a
    // ROUTE_REPLY must decode, and so must a secured node's LOOKUP_REPLY; other unicast types pass by header.
    private fun carried(
        type: Int,
        bytes: ByteArray,
    ): Boolean =
        when (type) {
            MessageFrame.TYPE -> {
                val message = MessageFrame.decode(bytes)
                message is Decoded.Valid && endpoint.carries(message.value.container.kind)
            }

            DeliveryReceipt.TYPE -> {
                val receipt = DeliveryReceipt.decode(bytes)
                receipt is Decoded.Valid && endpoint.carries(receipt.value.container.kind)
            }

            ReadReceipt.TYPE -> {
                val read = ReadReceipt.decode(bytes)
                read is Decoded.Valid && endpoint.carries(read.value.container.kind)
            }

            RouteReply.TYPE -> {
                RouteReply.decode(bytes) is Decoded.Valid
            }

            LookupReply.TYPE -> {
                lookups == null || LookupReply.decode(bytes) is Decoded.Valid
            }

            else -> {
                true
            }
        }

    // A destination learns the reverse route to each frame's source, which its receipts go back on;
    // takes each MESSAGE once while it is timely and every later copy as a repeat; takes its
    // DELIVERY_RECEIPTs and READ_RECEIPTs; and learns the route each ROUTE_REPLY found. Other types come later.
    private fun accept(
        peer: NodeId,
        frame: UnicastFrame,
        bytes: ByteArray,
        nowSeconds: Long,
    ) {
        if (frame.type == RouteReply.TYPE) return discovery.replied(peer, reply(bytes))
        routes.learn(frame.header.sourceTag, peer, clock.monotonicMillis())
        handOver.flush(frame.header.sourceTag, peer)
        when (frame.type) {
            MessageFrame.TYPE -> {
                travelled[frame.header.sourceTag.toHexString()] = HOP_LIMIT_MAX - frame.header.hopLimit + 1
                message(frame, bytes, nowSeconds)
            }
            DeliveryReceipt.TYPE -> endpoint.acknowledger.acknowledged(bytes, nowSeconds)
            ReadReceipt.TYPE -> endpoint.acknowledger.read(bytes, nowSeconds)
        }
    }

    private fun message(
        frame: UnicastFrame,
        bytes: ByteArray,
        nowSeconds: Long,
    ) {
        val id = frame.header.messageId
        when {
            delivered.has(id, nowSeconds * MILLIS_PER_SECOND) -> endpoint.acknowledger.repeated(bytes, nowSeconds)
            endpoint.deliver(bytes, nowSeconds) -> delivered.put(id, remembered(frame.header.expiry.toLong()))
        }
    }

    // The frame one hop on; a ROUTE_REPLY also teaches its route and counts the hop, or is dropped
    // (null) if its hop count can't grow.
    private fun relayed(
        peer: NodeId,
        frame: UnicastFrame,
        bytes: ByteArray,
    ): ByteArray? {
        val header = frame.header
        val hopLimit = header.hopLimit - 1
        val (destination, source) = header.destinationTag to header.sourceTag
        val next = UnicastHeader(hopLimit, header.messageId, header.expiry, destination, source, header.attempt)
        if (frame.type != RouteReply.TYPE) return UnicastFrame(frame.type, next, frame.body).encode()
        return discovery.relaying(peer, reply(bytes))?.let {
            RouteReply(next, it.targetTag, it.targetSequence, it.hopCount).encode()
        }
    }

    companion object {
        /** The hop limit of a frame on a route, or flooded by a low-class origin. */
        const val HOP_LIMIT_MAX: Int = 255

        /** `u6-flood-radius`: the hop limit of a frame a medium- or high-class origin floods. */
        const val FLOOD_RADIUS: Int = 3

        /** `unicast-seen-window`: how long a `(message_id, attempt)` pair is remembered (D-61). */
        const val SEEN_WINDOW_MILLIS: Long = 30_000

        // Flood frames have types 0x80 to 0xBF (spec "Routing").
        private const val FLOOD_MASK = 0xc0
        private const val FLOOD_TYPES = 0x80
        private const val BYTE = 0xff

        // The unicast types this version knows.
        private val UNICAST_TYPES =
            setOf(MessageFrame.TYPE, DeliveryReceipt.TYPE, ReadReceipt.TYPE, RouteReply.TYPE, LookupReply.TYPE)
    }
}

// A ROUTE_REPLY that carried() admitted.
private fun reply(bytes: ByteArray): RouteReply = (RouteReply.decode(bytes) as Decoded.Valid).value

// A DELIVERY_RECEIPT that carried() admitted.
private fun receipt(bytes: ByteArray): DeliveryReceipt = (DeliveryReceipt.decode(bytes) as Decoded.Valid).value

// A secured node's LOOKUP_REPLY that carried() admitted.
private fun lookupReply(bytes: ByteArray): LookupReply = (LookupReply.decode(bytes) as Decoded.Valid).value

/** Past [expiry] plus clock skew, or more than a lifetime plus skew ahead of [nowSeconds], a frame is dropped. */
internal fun timely(
    expiry: Long,
    nowSeconds: Long,
): Boolean =
    nowSeconds <= expiry + UnsecuredMessaging.CLOCK_SKEW_SECONDS &&
        expiry <= nowSeconds + UnsecuredMessaging.LIFETIME_MAX_SECONDS + UnsecuredMessaging.CLOCK_SKEW_SECONDS

// Whether a frame of [expiry] is [timely] at Unix second [nowSeconds]; if not, [diagnose]s the least the
// sender's clock and this node's differ by: how far the expiry lies past the longest lifetime, else from now.
private fun fresh(
    expiry: Long,
    nowSeconds: Long,
    diagnose: (DiagnosticEvent) -> Unit,
): Boolean {
    val timely = timely(expiry, nowSeconds)
    if (!timely) {
        val ahead = expiry - UnsecuredMessaging.LIFETIME_MAX_SECONDS - nowSeconds
        diagnose(DiagnosticEvent.ExpiryFarFromLocalTime(if (ahead > 0) ahead else expiry - nowSeconds))
    }
    return timely
}

/** The wall-clock millisecond until which a frame of [expiry] is [timely]: the end of its last timely second. */
internal fun remembered(expiry: Long): Long = (expiry + UnsecuredMessaging.CLOCK_SKEW_SECONDS + 1) * MILLIS_PER_SECOND

private const val MILLIS_PER_SECOND = 1_000L

/** How [Router.originate] places one of this node's frames (spec "Origin behavior" and "Size classes"). */
internal enum class Reach {
    /** Flooded to every link with the maximum hop limit: the low class's small message. */
    FLOOD,

    /** On an active route, else flooded within the flood radius while a route request searches. */
    ROUTE_OR_FLOOD,

    /** Only on an active route found by route request, else a route request alone: a large message. */
    ROUTE,

    /** On an active route, else flooded to every link with the maximum hop limit; never a route request (D-61). */
    ROUTE_OR_WIDE,
    ;

    companion object {
        /** The reach of a message, [large] or not, from a node of class [density]. */
        fun of(
            density: DensityClass,
            large: Boolean = false,
        ): Reach =
            when {
                large -> ROUTE
                density == DensityClass.Low -> FLOOD
                else -> ROUTE_OR_FLOOD
            }

        /** The reach of a receipt from a node of class [density]: a low-class one never asks for a route (D-61). */
        fun receipt(density: DensityClass): Reach = if (density == DensityClass.Low) ROUTE_OR_WIDE else of(density)
    }
}

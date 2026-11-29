package ch.trancee.meshlink.internal

/**
 * The hop limit an origin sends a unicast frame with (spec "Unicast forwarding" and "Origin behavior", D-64), and the
 * hops the latest message from each source tag traveled to this node: at most [Routes.CAPACITY] tags, the least
 * recently heard forgotten first. Runs on the node's serial dispatcher.
 */
internal class HopLimits {
    private val traveled = LinkedHashMap<String, Int>()

    /** A message from [tag] arrived with [hopLimit] left of the [Router.HOP_LIMIT_MAX] it left with. */
    fun heard(
        tag: ByteArray,
        hopLimit: Int,
    ) {
        val key = tag.toHexString()
        traveled.remove(key)
        traveled[key] = Router.HOP_LIMIT_MAX - hopLimit + 1
        if (traveled.size > Routes.CAPACITY) traveled -= traveled.keys.first()
    }

    /**
     * The hop limit of a frame to [tag] sent with [reach] on a route of [routeHops], or `null` without a route. A
     * low-class receipt carries the larger of the hops [tag]'s latest message traveled and [routeHops], plus
     * [Router.RECEIPT_HOP_SLACK], at most [Router.HOP_LIMIT_MAX]; the maximum if neither is known. Other flooded
     * or routed frames carry the maximum, and a frame flooded by a medium- or high-class origin the flood radius.
     */
    fun of(
        tag: ByteArray,
        reach: Reach,
        routeHops: Int?,
    ): Int {
        val hops = maxOf(traveled[tag.toHexString()] ?: 0, routeHops ?: 0)
        val slack = ProtoRetry.messageSlack
        if (reach == Reach.FLOOD) ProtoRetry.count("origin.flood.traveled.${if (hops > 0) "known" else "unknown"}", 1)
        if (slack != null && reach == Reach.FLOOD && hops > 0) return minOf(Router.HOP_LIMIT_MAX, hops + slack)
        return when {
            reach == Reach.ROUTE_OR_WIDE && hops > 0 -> minOf(Router.HOP_LIMIT_MAX, hops + Router.RECEIPT_HOP_SLACK)
            reach == Reach.FLOOD || reach == Reach.ROUTE_OR_WIDE || routeHops != null -> Router.HOP_LIMIT_MAX
            else -> Router.FLOOD_RADIUS
        }
    }
}

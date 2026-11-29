package ch.trancee.meshlink.internal

/**
 * PROTOTYPE (tickets 73, 77, 81), never merged: picks the low-class retry rule and counts frames written per
 * kind. Rules: d61 (main), route (a low-class resend goes on an active route, else wide flood),
 * slow (low class uses the high-class retry schedule, 5 s to 60 s), cap3 (at most 3 timed retries in
 * the low class), nolink (no new-link retries in the low class), routeslow (route + slow).
 */
public object ProtoRetry {
    public var rule: String = "d61"
    /** Where counts go; the density test keeps one map per seed thread. */
    public var sink: (String, Int) -> Unit = { _, _ -> }

    public fun count(
        key: String,
        n: Int,
    ) {
        sink(key, n)
    }

    /** rcapK: a low-class receipt flood without a route carries the message's travelled hops + K. */
    public val receiptSlack: Int? get() = rule.removePrefix("rcap").takeIf { rule.startsWith("rcap") }?.toInt()

    /** rhopK: every low-class receipt carries the message's travelled hops (or its route's) + K. */
    public val receiptHops: Int? get() = rule.removePrefix("rhop").takeIf { rule.startsWith("rhop") }?.toInt()

    public val rev30: Boolean get() = rule == "rev30"
    public val route: Boolean get() = rule == "route" || rule == "routeslow"
    public val slow: Boolean get() = rule == "slow" || rule == "routeslow"
    public val cap: Boolean get() = rule == "cap3"
    public val noLink: Boolean get() = rule == "nolink"

    /** mhopK (ticket 81): a low-class message flood carries the hops the destination's latest message traveled + K. */
    public val messageSlack: Int? get() = rule.removePrefix("mhop").takeIf { rule.startsWith("mhop") }?.toInt()

    /** lostK (ticket 81): a relay whose route to the destination went with a closed link floods a message with at most K hops left. */
    public val relayCap: Int? get() = rule.removePrefix("lost").takeIf { rule.startsWith("lost") }?.toInt()
}

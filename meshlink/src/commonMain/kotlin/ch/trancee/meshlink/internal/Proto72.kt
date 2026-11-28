package ch.trancee.meshlink.internal

// PROTOTYPE (ticket 72), never merged: a route-error frame for dropped large frames.
public object Proto72 {
    public const val TYPE: Int = 0x44
    public var enabled: Boolean = false
    public var replace: Boolean = false
    public var searches: Long = 0
    public var errorsSent: Long = 0
    public var errorsHeard: Long = 0
    public var errorResends: Long = 0
    public val resends: MutableMap<String, () -> Unit> = mutableMapOf()

    public fun reset() {
        searches = 0
        errorsSent = 0
        errorsHeard = 0
        errorResends = 0
        resends.clear()
    }
}

package ch.trancee.meshlink.internal

/**
 * What the lab apps force on a node's links through [LinkLab] (ticket 140), which hold across
 * restarts. Not thread-safe: the node reads and sets them on its serial dispatcher.
 */
internal class LinkLabControls {
    /** Whether the node withholds the grants it owes beyond each link's opening window. */
    var withholdingCredits: Boolean = false

    /** How long a central waits after its link opens before it opens the peer's L2CAP CoC channel. */
    var bearerSwitchDelayMillis: Long = 0
}

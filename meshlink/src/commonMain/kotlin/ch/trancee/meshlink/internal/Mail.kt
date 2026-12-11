package ch.trancee.meshlink.internal

import ch.trancee.meshlink.NodeId

/** What [Links] needs from the node's messaging; called on the node's dispatcher. */
internal interface Mail {
    /** A link to [peer] completed its hello: returns the `CATCH_UP` it opens with if kept (spec "Catch-up"). */
    fun linked(peer: NodeId): LinkFrame

    /** The last link to [peer] closed. */
    fun unlinked(peer: NodeId)

    /** The next frame for [peer], waiting for one. */
    suspend fun next(peer: NodeId): Letter

    /** A link-local `CATCH_UP`, `IHAVE`, `GRAFT` or `PRUNE` arrived from [peer] on a link whose hello completed. */
    fun plumtree(
        peer: NodeId,
        frame: LinkFrame.Plumtree,
    )

    /** A routed frame arrived from [peer] on a link whose hello completed. */
    fun received(
        peer: NodeId,
        frame: ByteArray,
    )
}

/** A [frame] prepared when its first record can start, if it is still [wanted]; [settle] reports its outcome. */
internal class Letter(
    val frame: () -> ByteArray,
    val wanted: () -> Boolean,
    val settle: (Settled) -> Unit,
)

/** How a frame's write ended. */
internal enum class Settled {
    /** Every record was written. */
    SENT,

    /** The peer refused the frame's stream with `BUSY`. */
    BUSY,

    /** A record could not be written: the link is closing or broken. */
    FAILED,

    /** The frame was no longer wanted before starting its first record. */
    SKIPPED,
}

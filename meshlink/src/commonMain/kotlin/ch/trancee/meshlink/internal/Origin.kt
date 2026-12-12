package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DensityClass

/** What [Post] needs to send its own messages: the [Endpoint] of the mesh's profile. */
internal interface Origin : Endpoint {
    /** [entry]'s message drafted for its first send, or `null` while it can't be yet. */
    fun draft(entry: Outbox.Entry): Draft?

    /** [draft]'s destination tag for the current epoch. */
    fun destination(draft: Draft): ByteArray

    /** The tag [draft]'s route requests come from for the current epoch, which their replies go to. */
    fun origin(draft: Draft): ByteArray

    /** [draft]'s frame for the current epoch with [hopLimit]. */
    fun frame(
        draft: Draft,
        hopLimit: Int,
    ): ByteArray
}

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

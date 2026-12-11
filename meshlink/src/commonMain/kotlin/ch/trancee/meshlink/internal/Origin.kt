package ch.trancee.meshlink.internal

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

package ch.trancee.meshlink.internal

/**
 * The tags of a window of epochs around the current one, derived again only when the epoch changes.
 * [window] lists the epochs around a given one; [tagFor] derives the tag of one epoch.
 *
 * Not thread-safe: an owner calls it from its own dispatcher.
 */
public class EpochWindowTags(
    private val window: (UInt) -> List<UInt>,
    private val tagFor: (UInt) -> ByteArray,
) {
    private var cachedEpoch: UInt? = null
    private var tags: List<ByteArray> = emptyList()

    /** Whether [tag] is the tag of an epoch in the window around [epoch]. */
    public fun contains(
        tag: ByteArray,
        epoch: UInt,
    ): Boolean {
        if (epoch != cachedEpoch) {
            tags = window(epoch).map(tagFor)
            cachedEpoch = epoch
        }
        return tags.any { it.contentEquals(tag) }
    }

    /** Whether [tag] is the tag of an epoch in the window around the epoch of Unix second [nowSeconds]. */
    public fun contains(
        tag: ByteArray,
        nowSeconds: Long,
    ): Boolean = contains(tag, Derivations.epoch(nowSeconds))

    public companion object {
        /** The tags of the epochs a node [Derivations.recognized], [tagFor] deriving each. */
        public fun recognized(tagFor: (UInt) -> ByteArray): EpochWindowTags =
            EpochWindowTags(window = Derivations::recognized, tagFor = tagFor)
    }
}

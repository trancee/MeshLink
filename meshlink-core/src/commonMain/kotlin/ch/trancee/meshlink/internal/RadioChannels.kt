package ch.trancee.meshlink.internal

/**
 * The L2CAP CoC resources a radio holds now, for the device lab (ticket 137): [open] channels the
 * platform handed over and nobody closed yet, and [published] PSMs it assigned and nobody withdrew.
 */
public data class RadioChannels(
    public val open: Int,
    public val published: Int,
) {
    public companion object {
        /** No channel and no PSM. */
        public val NONE: RadioChannels = RadioChannels(open = 0, published = 0)
    }
}

/**
 * A [RadioPort] that counts its [RadioChannels], so the lab can prove an interrupted bearer switch
 * leaves nothing behind. Optional: a radio that doesn't implement it reports [RadioChannels.NONE].
 */
public interface CountsChannels {
    /** The radio's channels now; read it on the node's dispatcher. */
    public val channels: RadioChannels
}

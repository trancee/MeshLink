package ch.trancee.meshlink.internal

import kotlinx.coroutines.delay

/**
 * This node's static keys for first messages (spec "Static-key rotation"): the current keys, and earlier
 * keys until their certificate's `not_after` plus the grace, at most `static-key-sets-held` sets. Keys are
 * deleted, their secret bytes overwritten with zeros, at the first use at or after that second, when [prune]
 * runs then, or when newer keys push them past the bound.
 */
internal class KeyRing(
    private val crypto: CryptoProvider,
    private val clock: Clock,
) {
    private val keys = mutableListOf<Held>()

    /** The current keys' first messages. */
    val codec: FirstMessages get() = keys.first().codec

    /**
     * This node's [keys] for a new session; those of earlier sessions stay while their grace lasts, at most
     * [HELD_MAX] in all: past it, the oldest are deleted first.
     */
    fun certify(keys: SecuredKeys) {
        prune(clock.wallClockSeconds())
        this.keys.add(0, Held(keys, keys.certificate.notAfter.toLong() + GRACE_SECONDS))
        while (this.keys.size > HELD_MAX) this.keys.removeAt(this.keys.lastIndex).wipe()
    }

    /** The current keys' certificate. */
    val certificate: IdentityCertificate get() = keys.first().keys.certificate

    /** The current keys' first messages, or `null` before the first keys. */
    fun current(): FirstMessages? = keys.firstOrNull()?.codec

    /** Whether [tag] is the public tag of any keys held at Unix second [nowSeconds]. */
    fun owns(
        tag: ByteArray,
        nowSeconds: Long,
    ): Boolean {
        prune(nowSeconds)
        return keys.any { it.codec.owns(tag, nowSeconds) }
    }

    /**
     * The first message for this node in [frame], opened with any keys held; its answer carries the current
     * certificate when the sender's copy is due a refresh.
     */
    fun accept(
        frame: ByteArray,
        nowSeconds: Long,
    ): FirstDelivery? {
        prune(nowSeconds)
        return keys.firstNotNullOfOrNull { it.codec.accept(frame, nowSeconds, certificate) }
    }

    /** What the read receipt sent as a first message for this node in [frame] reports, opened with any keys held. */
    fun read(
        frame: ByteArray,
        nowSeconds: Long,
    ): Acknowledgement? {
        prune(nowSeconds)
        return keys.firstNotNullOfOrNull { it.codec.read(frame, nowSeconds) }
    }

    /**
     * Rotates this node's keys until cancelled: once the current certificate's `not_before` is
     * `certificate-renewal-interval` old, [issue] certifies new keys here; each held key is deleted at
     * the end of its grace. Needs certified keys.
     */
    suspend fun rotate(issue: () -> Unit): Nothing {
        while (true) {
            val now = clock.wallClockSeconds()
            if (now >= renewal()) issue()
            prune(now)
            val wake = (keys.map { it.until } + renewal()).min()
            delay(wake * Clock.MILLIS_PER_SECOND - clock.wallClockMillis())
        }
    }

    private fun renewal(): Long =
        keys
            .first()
            .keys.certificate.notBefore
            .toLong() + RENEWAL_SECONDS

    /** Deletes the keys whose grace ended by Unix second [nowSeconds]. */
    fun prune(nowSeconds: Long) {
        val ended = keys.filter { it.until <= nowSeconds }
        keys -= ended.toSet()
        ended.forEach { it.wipe() }
    }

    /** Wipes and removes every held static key set, on identity reset or node close (ADR 0023). */
    fun clear() {
        keys.forEach { it.wipe() }
        keys.clear()
    }

    // The first-message [codec] of [keys], which are kept until Unix second [until].
    private inner class Held(
        val keys: SecuredKeys,
        val until: Long,
    ) {
        val codec = FirstMessages(crypto, clock, keys)

        fun wipe() {
            keys.static.secretKey.fill(0)
            keys.xWing?.let { it.secretKey.fill(0) }
        }
    }

    private companion object {
        /** `static-key-grace`: how long after its certificate's `not_after` a node keeps a static key. */
        const val GRACE_SECONDS = 3_630L

        /** `certificate-renewal-interval`. */
        const val RENEWAL_SECONDS = 43_200L

        /**
         * `static-key-sets-held`: the three a rotating node can hold at once (current, the earlier one
         * still valid, and one in its grace), and one a restart certified.
         */
        const val HELD_MAX = 4
    }
}

/** The routing-tag epoch of the wall clock's second. */
internal fun Clock.epoch(): UInt = Derivations.epoch(wallClockSeconds())

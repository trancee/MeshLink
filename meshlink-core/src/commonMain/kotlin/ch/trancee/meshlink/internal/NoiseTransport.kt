package ch.trancee.meshlink.internal

/**
 * A Noise cipher state: a 32-byte key and the implicit 64-bit nonce, starting at [nonce]. The nonce
 * `2^64 − 1` is never used; at it, encrypting and decrypting fail with [NoiseFailure.NONCE_EXHAUSTED].
 * Once [destroy]ed, its key is zero and every call fails with [NoiseFailure.CLOSED] (ADR 0023).
 */
public class CipherState(
    private val crypto: CryptoProvider,
    key: ByteArray,
    private var nonce: ULong = 0u,
) {
    private var key = key.copyOf()
    private var destroyed = false

    init {
        require(key.size == Noise.KEY_LENGTH) { "A Noise cipher key is ${Noise.KEY_LENGTH} bytes" }
    }

    /** `EncryptWithAd`: [plaintext] encrypted at the next nonce, with its tag, authenticating [associatedData]. */
    public fun encrypt(
        plaintext: ByteArray,
        associatedData: ByteArray = Noise.EMPTY,
    ): NoiseResult<ByteArray> =
        when {
            destroyed -> NoiseResult.Failed(NoiseFailure.CLOSED)
            nonce == MAX_NONCE -> NoiseResult.Failed(NoiseFailure.NONCE_EXHAUSTED)
            else -> NoiseResult.Ok(seal(associatedData, plaintext))
        }

    /** `DecryptWithAd`: the plaintext of [ciphertext] at the next nonce; the nonce advances only on success. */
    public fun decrypt(
        ciphertext: ByteArray,
        associatedData: ByteArray = Noise.EMPTY,
    ): NoiseResult<ByteArray> =
        when {
            destroyed -> NoiseResult.Failed(NoiseFailure.CLOSED)
            nonce == MAX_NONCE -> NoiseResult.Failed(NoiseFailure.NONCE_EXHAUSTED)
            else -> open(associatedData, ciphertext)?.let { NoiseResult.Ok(it) } ?: Noise.AUTHENTICATION_FAILED
        }

    /**
     * `Rekey()`: the key becomes the first 32 bytes of `ENCRYPT(k, 2^64 − 1, empty, 32 zeros)`; the nonce stays.
     * A destroyed state stays destroyed.
     */
    public fun rekey() {
        if (destroyed) return
        val next = crypto.chaCha20Poly1305Seal(key, nonceBytes(MAX_NONCE), ByteArray(Noise.KEY_LENGTH), Noise.EMPTY)
        key.fill(0)
        key = next.copyOf(Noise.KEY_LENGTH)
        next.fill(0)
    }

    internal fun seal(
        associatedData: ByteArray,
        plaintext: ByteArray,
    ): ByteArray = crypto.chaCha20Poly1305Seal(key, nonceBytes(nonce), plaintext, associatedData).also { nonce++ }

    internal fun open(
        associatedData: ByteArray,
        ciphertext: ByteArray,
    ): ByteArray? = openAt(nonce, associatedData, ciphertext)?.also { nonce++ }

    /** The next nonce [encrypt] uses: the count of messages sealed so far, from the starting nonce. */
    internal val next: ULong get() = nonce

    /**
     * `SetNonce(n)` then `DecryptWithAd`, without moving the implicit nonce: the plaintext of
     * [ciphertext] at [n], or `null` if it doesn't open, [n] is the reserved `2^64 − 1` or the state is destroyed.
     */
    internal fun openAt(
        n: ULong,
        associatedData: ByteArray,
        ciphertext: ByteArray,
    ): ByteArray? =
        if (destroyed || n == MAX_NONCE) {
            null
        } else {
            (crypto.chaCha20Poly1305Open(key, nonceBytes(n), ciphertext, associatedData) as? CryptoResult.Ok)?.value
        }

    /** Zeroes the key; from now on every call fails. */
    public fun destroy() {
        destroyed = true
        key.fill(0)
    }

    /** ChaChaPoly's 96-bit nonce: 32 zero bits, then [n] little-endian. */
    private fun nonceBytes(n: ULong): ByteArray =
        ByteArray(NONCE_LENGTH) {
            if (it < NONCE_PREFIX) 0 else (n shr (Byte.SIZE_BITS * (it - NONCE_PREFIX))).toByte()
        }
}

/**
 * The two cipher states of a finished handshake, with its [handshakeHash] and the peer's
 * [remoteStatic] key. Transport messages carry no associated data. A failure or [destroy] closes both
 * directions, zeroing their keys; every later call fails with [NoiseFailure.CLOSED].
 */
public class NoiseTransport(
    public val handshakeHash: ByteArray,
    public val remoteStatic: ByteArray,
    internal val sending: CipherState,
    internal val receiving: CipherState,
) {
    private var closed = false

    /** [plaintext] as the next transport message. */
    public fun encrypt(plaintext: ByteArray): NoiseResult<ByteArray> = guard { sending.encrypt(plaintext) }

    /** The plaintext of the peer's next transport message. */
    public fun decrypt(ciphertext: ByteArray): NoiseResult<ByteArray> = guard { receiving.decrypt(ciphertext) }

    /** `Rekey()` on the sending cipher state, after sending the record that announces it. */
    public fun rekeySending(): NoiseResult<Unit> = guard { NoiseResult.Ok(sending.rekey()) }

    /** `Rekey()` on the receiving cipher state, after processing the record that announces it. */
    public fun rekeyReceiving(): NoiseResult<Unit> = guard { NoiseResult.Ok(receiving.rekey()) }

    /** Closes both directions and zeroes their keys. */
    public fun destroy() {
        closed = true
        sending.destroy()
        receiving.destroy()
    }

    private fun <T> guard(step: () -> NoiseResult<T>): NoiseResult<T> =
        if (closed) {
            NoiseResult.Failed(NoiseFailure.CLOSED)
        } else {
            step().also {
                if (it is NoiseResult.Failed) destroy()
            }
        }
}

private const val NONCE_LENGTH = 12
private const val NONCE_PREFIX = 4
private const val MAX_NONCE = ULong.MAX_VALUE

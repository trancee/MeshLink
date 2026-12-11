package ch.trancee.meshlink.internal

import ch.trancee.meshlink.internal.CryptoProvider.Companion.SHA256_LENGTH

/** Noise's `SymmetricState`: the chaining key, the handshake hash and the current cipher state. */
private class SymmetricState(
    private val crypto: CryptoProvider,
    protocolName: String,
) {
    var hash: ByteArray
    private var chainingKey: ByteArray
    private var cipher: CipherState? = null

    /** Whether a key is mixed in, so `EncryptAndHash` encrypts. */
    val hasKey: Boolean get() = cipher != null

    init {
        val name = protocolName.encodeToByteArray()
        hash = if (name.size <= SHA256_LENGTH) name.copyOf(SHA256_LENGTH) else crypto.sha256(name)
        chainingKey = hash.copyOf()
    }

    fun mixHash(data: ByteArray) {
        hash = crypto.sha256(hash + data)
    }

    fun mixKey(input: ByteArray) {
        val (chaining, key) = hkdf(input, 2)
        replaceChainingKey(chaining)
        replaceCipher(key)
    }

    fun mixKeyAndHash(input: ByteArray) {
        val (chaining, hashInput, key) = hkdf(input, THREE_OUTPUTS)
        replaceChainingKey(chaining)
        mixHash(hashInput)
        hashInput.fill(0)
        replaceCipher(key)
    }

    fun encryptAndHash(plaintext: ByteArray): ByteArray =
        cipher.let { if (it == null) plaintext else it.seal(hash, plaintext) }.also(::mixHash)

    /** The plaintext, or `null` if the tag doesn't verify. */
    fun decryptAndHash(ciphertext: ByteArray): ByteArray? {
        val plaintext = cipher.let { if (it == null) ciphertext else it.open(hash, ciphertext) }
        plaintext?.let { mixHash(ciphertext) }
        return plaintext
    }

    /** The initiator's sending and receiving cipher states. */
    fun split(): Pair<CipherState, CipherState> {
        val (first, second) = hkdf(Noise.EMPTY, 2)
        val states = CipherState(crypto, first) to CipherState(crypto, second)
        first.fill(0)
        second.fill(0)
        return states
    }

    fun destroy() {
        cipher?.destroy()
        chainingKey.fill(0)
    }

    private fun replaceChainingKey(next: ByteArray) {
        chainingKey.fill(0)
        chainingKey = next
    }

    // The cipher state keeps its own copy of the key, so the caller's is zeroed.
    private fun replaceCipher(key: ByteArray) {
        cipher?.destroy()
        cipher = CipherState(crypto, key)
        key.fill(0)
    }

    /** Noise's `HKDF(ck, input, outputs)`: HKDF-SHA-256 with salt `ck` and empty `info`, split in 32-byte outputs. */
    private fun hkdf(
        input: ByteArray,
        outputs: Int,
    ): List<ByteArray> {
        val prk = crypto.hkdfSha256Extract(chainingKey, input)
        val okm = crypto.hkdfSha256Expand(prk, Noise.EMPTY, SHA256_LENGTH * outputs)
        prk.fill(0)
        return List(
            outputs,
        ) { okm.copyOfRange(SHA256_LENGTH * it, SHA256_LENGTH * (it + 1)) }.also { okm.fill(0) }
    }
}

/**
 * One side of a Noise handshake (`HandshakeState`). Call [writeMessage] and [readMessage] in pattern
 * order, then [split] once [isComplete]. Any failure, [split] or [destroy] closes the handshake: its
 * keys and the key pairs it drew itself are zeroed (never the caller's [NoiseKeys], ADR 0023) and every
 * later call fails with [NoiseFailure.CLOSED].
 *
 * @param prologue bytes both sides must agree on; they are hashed before the first message.
 */
public class NoiseHandshake(
    private val crypto: CryptoProvider,
    private val pattern: NoisePattern,
    role: NoiseRole,
    prologue: ByteArray,
    keys: NoiseKeys,
) {
    private val initiator = role == NoiseRole.INITIATOR
    private val static = keys.static
    private val ownEphemeral = keys.ephemeral == null
    private val ephemeral = keys.ephemeral ?: crypto.x25519KeyPair()
    private val psk = keys.psk ?: Noise.EMPTY
    private val givenKem = keys.kemKeyPair
    private var drawnKem: KeyPair? = null
    private val kem: KeyPair get() = givenKem ?: drawnKem ?: crypto.mlKem768KeyPair().also { drawnKem = it }
    private val encapsulationSeed = keys.encapsulationSeed
    private val symmetric = SymmetricState(crypto, pattern.protocolName)
    private var remoteEphemeral = Noise.EMPTY
    private var remoteStatic = keys.remoteStatic ?: Noise.EMPTY
    private var remoteKem = Noise.EMPTY
    private var index = 0
    private var closed = false

    init {
        require(pattern.usesPsk == (keys.psk != null)) { "${pattern.protocolName} needs a psk exactly if it has one" }
        require((initiator && pattern.knowsResponder) == (keys.remoteStatic != null)) {
            "Only an initiator of ${pattern.protocolName} gives the responder's static key if the pattern knows it"
        }
        symmetric.mixHash(prologue)
        if (pattern.knowsResponder) symmetric.mixHash(if (initiator) remoteStatic else static.publicKey)
    }

    /** Whether every handshake message has been written or read, so [split] may follow. */
    public val isComplete: Boolean get() = !closed && index == pattern.messages.size

    /**
     * The peer's static key as far as the handshake knows it: given, or read from a message; empty
     * before then. An `IK` responder learns it from message 1.
     */
    public val remoteStaticKey: ByteArray get() = remoteStatic.copyOf()

    /** The next handshake message, carrying [payload]: encrypted once the pattern has mixed in a key. */
    public fun writeMessage(payload: ByteArray): NoiseResult<ByteArray> =
        turn(writing = true) {
            val parts = mutableListOf<ByteArray>()
            val failure = pattern.messages[index].firstNotNullOfOrNull { write(it, parts) }
            if (failure == null) {
                parts += symmetric.encryptAndHash(payload)
                index++
                NoiseResult.Ok(parts.reduce(ByteArray::plus))
            } else {
                NoiseResult.Failed(failure)
            }
        }

    /** The payload of the peer's next handshake [message]. */
    public fun readMessage(message: ByteArray): NoiseResult<ByteArray> =
        turn(writing = false) {
            val reader = Reader(message, symmetric)
            val failure = pattern.messages[index].firstNotNullOfOrNull { read(it, reader) }
            val payload = if (failure == null) symmetric.decryptAndHash(reader.rest()) else null
            when {
                failure != null -> NoiseResult.Failed(failure)
                payload == null -> NoiseResult.Failed(NoiseFailure.AUTHENTICATION_FAILED)
                else -> NoiseResult.Ok(payload).also { index++ }
            }
        }

    /** The transport cipher states of a complete handshake (`Split()`); the handshake closes. */
    public fun split(): NoiseResult<NoiseTransport> =
        when {
            closed -> {
                NoiseResult.Failed(NoiseFailure.CLOSED)
            }

            !isComplete -> {
                destroy()
                NoiseResult.Failed(NoiseFailure.OUT_OF_ORDER)
            }

            else -> {
                val (first, second) = symmetric.split()
                val (sending, receiving) = if (initiator) first to second else second to first
                val transport = NoiseTransport(symmetric.hash.copyOf(), remoteStatic, sending, receiving)
                destroy()
                NoiseResult.Ok(transport)
            }
        }

    private fun <T> turn(
        writing: Boolean,
        step: () -> NoiseResult<T>,
    ): NoiseResult<T> =
        when {
            closed -> {
                NoiseResult.Failed(NoiseFailure.CLOSED)
            }

            index == pattern.messages.size || (index % 2 == 0) != (writing == initiator) -> {
                destroy()
                NoiseResult.Failed(NoiseFailure.OUT_OF_ORDER)
            }

            else -> {
                step().also { if (it is NoiseResult.Failed) destroy() }
            }
        }

    private fun write(
        token: NoiseToken,
        parts: MutableList<ByteArray>,
    ): NoiseFailure? =
        when (token) {
            NoiseToken.E -> {
                parts += ephemeral.publicKey
                mixEphemeral(ephemeral.publicKey)
            }

            NoiseToken.S -> {
                parts += symmetric.encryptAndHash(static.publicKey)
                null
            }

            NoiseToken.E1 -> {
                parts += symmetric.encryptAndHash(kem.publicKey)
                null
            }

            NoiseToken.EKEM1 -> {
                encapsulate(parts)
            }

            NoiseToken.PSK -> {
                mixPsk()
            }

            NoiseToken.EE -> {
                dh(ephemeral, remoteEphemeral)
            }

            NoiseToken.ES -> {
                if (initiator) dh(ephemeral, remoteStatic) else dh(static, remoteEphemeral)
            }

            NoiseToken.SE -> {
                if (initiator) dh(static, remoteEphemeral) else dh(ephemeral, remoteStatic)
            }

            NoiseToken.SS -> {
                dh(static, remoteStatic)
            }
        }

    /** `ekem1`: encapsulate to the peer's `e1`, send the ciphertext with `EncryptAndHash`, then `MixKey` the secret. */
    private fun encapsulate(parts: MutableList<ByteArray>): NoiseFailure? {
        val result =
            if (encapsulationSeed == null) {
                crypto.mlKem768Encapsulate(remoteKem)
            } else {
                crypto.mlKem768Encapsulate(remoteKem, encapsulationSeed)
            }
        return when (result) {
            is CryptoResult.Ok -> {
                parts += symmetric.encryptAndHash(result.value.ciphertext)
                symmetric.mixKey(result.value.sharedSecret)
                result.value.sharedSecret.fill(0)
                null
            }

            is CryptoResult.Failed -> {
                NoiseFailure.INVALID_PUBLIC_KEY
            }
        }
    }

    private fun read(
        token: NoiseToken,
        reader: Reader,
    ): NoiseFailure? =
        when (token) {
            NoiseToken.E -> {
                val key = reader.take(Noise.KEY_LENGTH)
                if (key == null) {
                    NoiseFailure.MESSAGE_TOO_SHORT
                } else {
                    remoteEphemeral = key
                    mixEphemeral(key)
                }
            }

            NoiseToken.S -> {
                reader.takeHashed(Noise.KEY_LENGTH) { remoteStatic = it }
            }

            NoiseToken.E1 -> {
                reader.takeHashed(CryptoProvider.ML_KEM_768_PUBLIC_KEY_LENGTH) { remoteKem = it }
            }

            NoiseToken.EKEM1 -> {
                // The tag is checked before decapsulation, so a changed ciphertext never reaches the KEM.
                reader.takeHashed(CryptoProvider.ML_KEM_768_CIPHERTEXT_LENGTH) {
                    val shared = crypto.mlKem768Decapsulate(kem.secretKey, it)
                    symmetric.mixKey(shared)
                    shared.fill(0)
                }
            }

            NoiseToken.PSK -> {
                mixPsk()
            }

            NoiseToken.EE -> {
                dh(ephemeral, remoteEphemeral)
            }

            NoiseToken.ES -> {
                if (initiator) dh(ephemeral, remoteStatic) else dh(static, remoteEphemeral)
            }

            NoiseToken.SE -> {
                if (initiator) dh(static, remoteEphemeral) else dh(ephemeral, remoteStatic)
            }

            NoiseToken.SS -> {
                dh(static, remoteStatic)
            }
        }

    /** The `e` token's hashing; with a psk in the pattern, `e` is also mixed into the key. */
    private fun mixEphemeral(publicKey: ByteArray): NoiseFailure? {
        symmetric.mixHash(publicKey)
        if (pattern.usesPsk) symmetric.mixKey(publicKey)
        return null
    }

    private fun mixPsk(): NoiseFailure? {
        symmetric.mixKeyAndHash(psk)
        return null
    }

    private fun dh(
        local: KeyPair,
        remote: ByteArray,
    ): NoiseFailure? =
        when (val shared = crypto.x25519(local.secretKey, remote)) {
            is CryptoResult.Ok -> {
                symmetric.mixKey(shared.value)
                shared.value.fill(0)
                null
            }

            is CryptoResult.Failed -> {
                NoiseFailure.INVALID_PUBLIC_KEY
            }
        }

    /** Closes the handshake, zeroing its keys and the key pairs it drew; closing it again changes nothing. */
    public fun destroy() {
        closed = true
        symmetric.destroy()
        if (ownEphemeral) ephemeral.secretKey.fill(0)
        drawnKem?.let { it.secretKey.fill(0) }
    }

    private class Reader(
        private val message: ByteArray,
        private val symmetric: SymmetricState,
    ) {
        private var at = 0

        fun take(count: Int): ByteArray? {
            val end = at + count
            return if (end > message.size) null else message.copyOfRange(at, end).also { at = end }
        }

        fun rest(): ByteArray = message.copyOfRange(at, message.size)

        /** A [length]-byte field sent with `EncryptAndHash`, so with a tag once a key is mixed in, passed to [use]. */
        fun takeHashed(
            length: Int,
            use: (ByteArray) -> Unit,
        ): NoiseFailure? {
            val field = take(length + if (symmetric.hasKey) CryptoProvider.AEAD_TAG_LENGTH else 0)
            val plaintext = field?.let(symmetric::decryptAndHash)
            return when {
                field == null -> NoiseFailure.MESSAGE_TOO_SHORT
                plaintext == null -> NoiseFailure.AUTHENTICATION_FAILED
                else -> null.also { use(plaintext) }
            }
        }
    }
}

private const val THREE_OUTPUTS = 3

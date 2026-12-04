package ch.trancee.meshlink.internal

/**
 * The Noise Protocol Framework (revision 34) for MeshLink's link handshakes, written once over
 * [CryptoProvider] (ADR 0002, ADR 0004): DH 25519, cipher ChaChaPoly, hash SHA-256, and `HKDF` as
 * HKDF-SHA-256 with empty `info`. The `hfs` patterns add ML-KEM-768 as the Noise HFS specification
 * (revision 1) defines it. The state machine knows nothing of links, frames or the radio.
 */
public enum class NoisePattern(
    /** The Noise protocol name, which the handshake hashes first. */
    public val protocolName: String,
    internal val messages: List<List<NoiseToken>>,
    /** Whether the initiator knows the responder's static key before message 1 (the `<- s` pre-message). */
    internal val knowsResponder: Boolean = false,
) {
    /** `XX`: the open mesh's link handshake in the `Classical` profile. */
    XX("Noise_XX_25519_ChaChaPoly_SHA256", xx()),

    /** `XXpsk3`: the gated mesh's, with the mesh psk mixed in after `se` of message 3. */
    XX_PSK3("Noise_XXpsk3_25519_ChaChaPoly_SHA256", xx(NoiseToken.PSK)),

    /** `XXhfs`: the open mesh's in the `PostQuantum` profile, with `e1` after `e` and `ekem1` after `ee`. */
    XX_HFS("Noise_XXhfs_25519+MLKEM768_ChaChaPoly_SHA256", xxHfs()),

    /** `XXhfs+psk3`: the gated mesh's in the `PostQuantum` profile. */
    XX_HFS_PSK3("Noise_XXhfs+psk3_25519+MLKEM768_ChaChaPoly_SHA256", xxHfs(NoiseToken.PSK)),

    /** `IK`: the end-to-end layer in the `Classical` profile, to a responder whose static key the initiator knows. */
    IK("Noise_IK_25519_ChaChaPoly_SHA256", ik(), knowsResponder = true),

    /** `IKhfs`: the end-to-end layer in the `PostQuantum` profile, with `e1` after `es` and `ekem1` after `ee`. */
    IK_HFS("Noise_IKhfs_25519+MLKEM768_ChaChaPoly_SHA256", ikHfs(), knowsResponder = true),
    ;

    internal val usesPsk: Boolean get() = messages.any { NoiseToken.PSK in it }
}

internal enum class NoiseToken { E, S, EE, ES, SE, SS, PSK, E1, EKEM1 }

private fun xx(vararg last: NoiseToken): List<List<NoiseToken>> =
    listOf(
        listOf(NoiseToken.E),
        listOf(NoiseToken.E, NoiseToken.EE, NoiseToken.S, NoiseToken.ES),
        listOf(NoiseToken.S, NoiseToken.SE, *last),
    )

private fun xxHfs(vararg last: NoiseToken): List<List<NoiseToken>> =
    listOf(
        listOf(NoiseToken.E, NoiseToken.E1),
        listOf(NoiseToken.E, NoiseToken.EE, NoiseToken.EKEM1, NoiseToken.S, NoiseToken.ES),
        listOf(NoiseToken.S, NoiseToken.SE, *last),
    )

private fun ik(): List<List<NoiseToken>> =
    listOf(
        listOf(NoiseToken.E, NoiseToken.ES, NoiseToken.S, NoiseToken.SS),
        listOf(NoiseToken.E, NoiseToken.EE, NoiseToken.SE),
    )

private fun ikHfs(): List<List<NoiseToken>> =
    listOf(
        listOf(NoiseToken.E, NoiseToken.ES, NoiseToken.E1, NoiseToken.S, NoiseToken.SS),
        listOf(NoiseToken.E, NoiseToken.EE, NoiseToken.EKEM1, NoiseToken.SE),
    )

/** Which side of a handshake this node is; the initiator writes the first message. */
public enum class NoiseRole { INITIATOR, RESPONDER }

/**
 * One side's keys: its X25519 [static] key pair, the 32-byte [psk] if the pattern has one, the
 * [ephemeral] key pair, and for the `hfs` patterns the initiator's ML-KEM-768 [kemKeyPair] and the
 * responder's 32-byte [encapsulationSeed]. Each `null` input is drawn fresh from the provider; only
 * tests fix them. An `IK` initiator also gives the responder's [remoteStatic] key, which no other
 * side has.
 */
public class NoiseKeys(
    internal val static: KeyPair,
    psk: ByteArray? = null,
    internal val ephemeral: KeyPair? = null,
    internal val kemKeyPair: KeyPair? = null,
    encapsulationSeed: ByteArray? = null,
    remoteStatic: ByteArray? = null,
) {
    internal val psk: ByteArray? = psk?.copyOf()
    internal val remoteStatic: ByteArray? = remoteStatic?.copyOf()
    internal val encapsulationSeed: ByteArray? = encapsulationSeed?.copyOf()

    init {
        psk?.let { require(it.size == Noise.KEY_LENGTH) { "A Noise psk is ${Noise.KEY_LENGTH} bytes" } }
        encapsulationSeed?.let {
            require(it.size == CryptoProvider.ML_KEM_768_ENCAPSULATION_SEED_LENGTH) {
                "An ML-KEM encapsulation seed is ${CryptoProvider.ML_KEM_768_ENCAPSULATION_SEED_LENGTH} bytes"
            }
        }
    }
}

/** The outcome of a Noise step: [Ok] or [Failed]. A failed state accepts no further call. */
public sealed interface NoiseResult<out T> {
    /** The step succeeded with [value]. */
    public class Ok<out T>(
        public val value: T,
    ) : NoiseResult<T>

    /** The step failed for [failure]; the handshake or transport is closed. */
    public class Failed(
        public val failure: NoiseFailure,
    ) : NoiseResult<Nothing>
}

/**
 * The value of a step that cannot fail by construction, such as splitting a complete handshake. A failure
 * breaks [invariant], a bug: it throws [IllegalStateException] naming it. Steps that can fail, such as
 * reading a peer's message, handle [NoiseResult.Failed] instead.
 */
public fun <T> NoiseResult<T>.expect(invariant: String): T =
    when (this) {
        is NoiseResult.Ok -> value
        is NoiseResult.Failed -> error("$invariant, but the step failed: $failure")
    }

/** Why a Noise step failed. Each closes the handshake or transport it happened in. */
public enum class NoiseFailure {
    /** A message ends before a public key it must carry. */
    MESSAGE_TOO_SHORT,

    /** A ciphertext's tag didn't verify: a changed, truncated, extended, replayed or wrong-psk message. */
    AUTHENTICATION_FAILED,

    /** A peer's public key gives an all-zero X25519 result, or its ML-KEM key fails the modulus check. */
    INVALID_PUBLIC_KEY,

    /** The call doesn't fit the pattern: writing on the peer's turn, reading on ours, or splitting early. */
    OUT_OF_ORDER,

    /** The cipher state's nonce reached `2^64 − 1`, which Noise reserves. */
    NONCE_EXHAUSTED,

    /** The handshake or transport already failed, or the handshake already split. */
    CLOSED,
}

/** The values the Noise state machine's files share. */
internal object Noise {
    /** A Noise key, X25519 public key and psk: 32 bytes. */
    const val KEY_LENGTH = CryptoProvider.X25519_KEY_LENGTH

    /** The failure of a ciphertext whose tag didn't verify. */
    val AUTHENTICATION_FAILED = NoiseResult.Failed(NoiseFailure.AUTHENTICATION_FAILED)

    /** No bytes: an empty key, associated data or payload. */
    val EMPTY = ByteArray(0)
}

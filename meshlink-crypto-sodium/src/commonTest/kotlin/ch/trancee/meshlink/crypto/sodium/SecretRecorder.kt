package ch.trancee.meshlink.crypto.sodium

import ch.trancee.meshlink.internal.CryptoProvider
import ch.trancee.meshlink.internal.CryptoResult
import ch.trancee.meshlink.internal.KemEncapsulation
import ch.trancee.meshlink.internal.KeyPair

/**
 * [crypto] keeping every secret it hands to a handshake, HPKE or a lookup: DH and KEM shared secrets, HKDF outputs, the
 * rekey output and the key pairs it draws, whose owners must zero them.
 */
internal class SecretRecorder(
    private val crypto: CryptoProvider,
) : CryptoProvider by crypto {
    val secrets = mutableListOf<ByteArray>()

    // The key arrays each AEAD seal or open was given.
    val keys = mutableListOf<ByteArray>()

    // The secret keys of the X25519 and ML-KEM key pairs it drew.
    val drawn = mutableListOf<ByteArray>()

    private fun kept(secret: ByteArray): ByteArray = secret.also { secrets += it }

    override fun x25519KeyPair(): KeyPair = crypto.x25519KeyPair().also { drawn += kept(it.secretKey) }

    override fun mlKem768KeyPair(): KeyPair = crypto.mlKem768KeyPair().also { drawn += kept(it.secretKey) }

    override fun x25519(
        secretKey: ByteArray,
        publicKey: ByteArray,
    ): CryptoResult<ByteArray> = crypto.x25519(secretKey, publicKey).also { if (it is CryptoResult.Ok) kept(it.value) }

    override fun mlKem768Encapsulate(publicKey: ByteArray): CryptoResult<KemEncapsulation> =
        crypto.mlKem768Encapsulate(publicKey).also { if (it is CryptoResult.Ok) kept(it.value.sharedSecret) }

    override fun mlKem768Encapsulate(
        publicKey: ByteArray,
        seed: ByteArray,
    ): CryptoResult<KemEncapsulation> =
        crypto.mlKem768Encapsulate(publicKey, seed).also { if (it is CryptoResult.Ok) kept(it.value.sharedSecret) }

    override fun xWingEncapsulate(publicKey: ByteArray): CryptoResult<KemEncapsulation> =
        crypto.xWingEncapsulate(publicKey).also { if (it is CryptoResult.Ok) kept(it.value.sharedSecret) }

    override fun xWingEncapsulate(
        publicKey: ByteArray,
        seed: ByteArray,
    ): CryptoResult<KemEncapsulation> =
        crypto.xWingEncapsulate(publicKey, seed).also { if (it is CryptoResult.Ok) kept(it.value.sharedSecret) }

    override fun xWingDecapsulate(
        secretKey: ByteArray,
        ciphertext: ByteArray,
    ): CryptoResult<ByteArray> {
        val result = crypto.xWingDecapsulate(secretKey, ciphertext)
        if (result is CryptoResult.Ok) kept(result.value)
        return result
    }

    override fun mlKem768Decapsulate(
        secretKey: ByteArray,
        ciphertext: ByteArray,
    ): ByteArray = kept(crypto.mlKem768Decapsulate(secretKey, ciphertext))

    override fun hkdfSha256Extract(
        salt: ByteArray,
        ikm: ByteArray,
    ): ByteArray = kept(crypto.hkdfSha256Extract(kept(salt), ikm))

    override fun hkdfSha256Expand(
        prk: ByteArray,
        info: ByteArray,
        length: Int,
    ): ByteArray = kept(crypto.hkdfSha256Expand(prk, info, length))

    // Rekey() encrypts 32 zero bytes with empty associated data; nothing else in Noise does.
    override fun chaCha20Poly1305Seal(
        key: ByteArray,
        nonce: ByteArray,
        plaintext: ByteArray,
        associatedData: ByteArray,
    ): ByteArray {
        keys += key
        val sealed = crypto.chaCha20Poly1305Seal(key, nonce, plaintext, associatedData)
        val rekey = associatedData.isEmpty() && plaintext.size == REKEY_INPUT && plaintext.all { it == 0.toByte() }
        return if (rekey) kept(sealed) else sealed
    }

    override fun chaCha20Poly1305Open(
        key: ByteArray,
        nonce: ByteArray,
        ciphertext: ByteArray,
        associatedData: ByteArray,
    ): CryptoResult<ByteArray> = crypto.chaCha20Poly1305Open(key.also { keys += it }, nonce, ciphertext, associatedData)

    private companion object {
        const val REKEY_INPUT = 32
    }
}

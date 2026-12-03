package ch.trancee.meshlink.internal

/**
 * The seal of a `LOOKUP_REPLY` (spec "Certificate lookup", ADR 0018): ChaCha20-Poly1305 of one
 * certificate, nonce 12 zero bytes and empty associated data, under the [key] of the two ephemeral
 * keys' X25519 shared secret. A low-order peer key, whose shared secret would be all zero, gives no
 * key: either side refuses it before the AEAD. The shared secret and key are zeroed after the AEAD
 * (ADR 0023); the ephemeral key pairs stay the caller's.
 */
public class LookupSeal(
    private val crypto: CryptoProvider,
) {
    private val derivations = Derivations(crypto)

    /**
     * The responder's side: [certificate] sealed with [responder] to [requesterEphemeral], or `null`
     * for a low-order key.
     */
    public fun seal(
        responder: KeyPair,
        requesterEphemeral: ByteArray,
        salt: ByteArray,
        lookupTag: ByteArray,
        certificate: ByteArray,
    ): ByteArray? =
        withSharedSecret(responder.secretKey, requesterEphemeral) { shared ->
            val key = key(shared, salt, lookupTag, requesterEphemeral, responder.publicKey)
            crypto.chaCha20Poly1305Seal(key, NONCE, certificate, EMPTY).also { key.fill(0) }
        }

    /**
     * The requester's side: the certificate in [sealed] from [responderEphemeral], or `null` for a
     * low-order key or a failed tag.
     */
    public fun open(
        requester: KeyPair,
        responderEphemeral: ByteArray,
        salt: ByteArray,
        lookupTag: ByteArray,
        sealed: ByteArray,
    ): ByteArray? =
        withSharedSecret(requester.secretKey, responderEphemeral) { shared ->
            val key = key(shared, salt, lookupTag, requester.publicKey, responderEphemeral)
            val opened = crypto.chaCha20Poly1305Open(key, NONCE, sealed, EMPTY)
            key.fill(0)
            (opened as? CryptoResult.Ok)?.value
        }

    /**
     * The key that seals a `LOOKUP_REPLY`:
     * `KDF(shared, salt ‖ lookup_tag, "lookup-reply", requester_ephemeral ‖ responder_ephemeral, 32)`.
     */
    public fun key(
        shared: ByteArray,
        salt: ByteArray,
        lookupTag: ByteArray,
        requesterEphemeral: ByteArray,
        responderEphemeral: ByteArray,
    ): ByteArray {
        val ephemerals = requesterEphemeral + responderEphemeral
        val saltAndTag = salt + lookupTag
        return derivations.kdf(shared, saltAndTag, Domain.LOOKUP_REPLY, ephemerals).also { saltAndTag.fill(0) }
    }

    // [step] with the X25519 shared secret of [secretKey] and [peer], zeroed after; null for a low-order key.
    private fun withSharedSecret(
        secretKey: ByteArray,
        peer: ByteArray,
        step: (ByteArray) -> ByteArray?,
    ): ByteArray? =
        when (val shared = crypto.x25519(secretKey, peer)) {
            is CryptoResult.Ok -> step(shared.value).also { shared.value.fill(0) }
            is CryptoResult.Failed -> null
        }
}

private val NONCE = ByteArray(12)
private val EMPTY = ByteArray(0)

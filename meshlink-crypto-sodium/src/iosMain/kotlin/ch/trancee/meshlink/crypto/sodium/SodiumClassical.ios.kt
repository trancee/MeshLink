package ch.trancee.meshlink.crypto.sodium

import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_aead_chacha20poly1305_ietf_decrypt
import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_aead_chacha20poly1305_ietf_encrypt
import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_scalarmult_curve25519
import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_scalarmult_curve25519_base
import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_sign_ed25519_detached
import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_sign_ed25519_seed_keypair
import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_sign_ed25519_verify_detached
import ch.trancee.meshlink.crypto.sodium.cinterop.sodium_memzero
import ch.trancee.meshlink.internal.CryptoProvider.Companion.AEAD_TAG_LENGTH
import ch.trancee.meshlink.internal.CryptoProvider.Companion.ED25519_PUBLIC_KEY_LENGTH
import ch.trancee.meshlink.internal.CryptoProvider.Companion.ED25519_SIGNATURE_LENGTH
import ch.trancee.meshlink.internal.CryptoProvider.Companion.X25519_KEY_LENGTH
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped

// cinterop bindings to the static libsodium linked into the framework. A thin adapter (ADR 0005
// "Coverage"): it only pins arrays and calls libsodium; the common tests prove it on the simulator.

private const val ED25519_SECRET_KEY_LENGTH = 64

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumEd25519PublicKey(seed: ByteArray): ByteArray =
    memScoped {
        val secretKey = allocArray<UByteVar>(ED25519_SECRET_KEY_LENGTH)
        val publicKey =
            output(ED25519_PUBLIC_KEY_LENGTH) { outputPointer ->
                seed.pinned { seedPointer -> crypto_sign_ed25519_seed_keypair(outputPointer, secretKey, seedPointer) }
            }
        sodium_memzero(secretKey, ED25519_SECRET_KEY_LENGTH.convert())
        publicKey.checked("crypto_sign_ed25519_seed_keypair")
    }

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumEd25519Sign(
    seed: ByteArray,
    message: ByteArray,
): ByteArray =
    memScoped {
        val publicKey = allocArray<UByteVar>(ED25519_PUBLIC_KEY_LENGTH)
        val secretKey = allocArray<UByteVar>(ED25519_SECRET_KEY_LENGTH)
        val signature =
            output(ED25519_SIGNATURE_LENGTH) { outputPointer ->
                seed.pinned { seedPointer ->
                    message.pinned { messagePointer ->
                        val derived = crypto_sign_ed25519_seed_keypair(publicKey, secretKey, seedPointer)
                        if (derived != 0) {
                            derived
                        } else {
                            crypto_sign_ed25519_detached(
                                outputPointer,
                                null,
                                messagePointer,
                                message.size.convert(),
                                secretKey,
                            )
                        }
                    }
                }
            }
        sodium_memzero(secretKey, ED25519_SECRET_KEY_LENGTH.convert())
        signature.checked("crypto_sign_ed25519_detached")
    }

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumEd25519Verify(
    publicKey: ByteArray,
    message: ByteArray,
    signature: ByteArray,
): Boolean {
    Sodium.initialized()
    return signature.pinned { signaturePointer ->
        message.pinned { messagePointer ->
            publicKey.pinned { publicKeyPointer ->
                crypto_sign_ed25519_verify_detached(
                    signaturePointer,
                    messagePointer,
                    message.size.convert(),
                    publicKeyPointer,
                )
            }
        }
    } == 0
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumX25519PublicKey(key: ByteArray): ByteArray =
    output(X25519_KEY_LENGTH) { outputPointer ->
        key.pinned { crypto_scalarmult_curve25519_base(outputPointer, it) }
    }.checked("crypto_scalarmult_curve25519_base")

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumX25519(
    secretKey: ByteArray,
    publicKey: ByteArray,
): ByteArray? =
    output(X25519_KEY_LENGTH) { outputPointer ->
        secretKey.pinned { secretKeyPointer ->
            publicKey.pinned { publicKeyPointer ->
                crypto_scalarmult_curve25519(outputPointer, secretKeyPointer, publicKeyPointer)
            }
        }
    }

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumChaCha20Poly1305Seal(
    key: ByteArray,
    nonce: ByteArray,
    plaintext: ByteArray,
    associatedData: ByteArray,
): ByteArray =
    output(plaintext.size + AEAD_TAG_LENGTH) { outputPointer ->
        key.pinned { keyPointer ->
            nonce.pinned { noncePointer ->
                plaintext.pinned { plaintextPointer ->
                    associatedData.pinned { associatedDataPointer ->
                        crypto_aead_chacha20poly1305_ietf_encrypt(
                            outputPointer,
                            null,
                            plaintextPointer,
                            plaintext.size.convert(),
                            associatedDataPointer,
                            associatedData.size.convert(),
                            null,
                            noncePointer,
                            keyPointer,
                        )
                    }
                }
            }
        }
    }.checked("crypto_aead_chacha20poly1305_ietf_encrypt")

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumChaCha20Poly1305Open(
    key: ByteArray,
    nonce: ByteArray,
    ciphertext: ByteArray,
    associatedData: ByteArray,
): ByteArray? =
    output(ciphertext.size - AEAD_TAG_LENGTH) { outputPointer ->
        key.pinned { keyPointer ->
            nonce.pinned { noncePointer ->
                ciphertext.pinned { ciphertextPointer ->
                    associatedData.pinned { associatedDataPointer ->
                        crypto_aead_chacha20poly1305_ietf_decrypt(
                            outputPointer,
                            null,
                            null,
                            ciphertextPointer,
                            ciphertext.size.convert(),
                            associatedDataPointer,
                            associatedData.size.convert(),
                            noncePointer,
                            keyPointer,
                        )
                    }
                }
            }
        }
    }

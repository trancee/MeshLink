package ch.trancee.meshlink.crypto.sodium

import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_kem_mlkem768_dec
import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_kem_mlkem768_enc_deterministic
import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_kem_mlkem768_seed_keypair
import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_kem_xwing_dec
import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_kem_xwing_enc_deterministic
import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_kem_xwing_seed_keypair
import ch.trancee.meshlink.crypto.sodium.cinterop.sodium_memzero
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.plus

// cinterop bindings to the static libsodium linked into the framework. A thin adapter (ADR 0005
// "Coverage"): it only pins arrays and calls libsodium; the common tests prove it on the simulator.

private const val ML_KEM_768_PUBLIC_KEY_LENGTH = 1184
private const val ML_KEM_768_KEY_PAIR_LENGTH = ML_KEM_768_PUBLIC_KEY_LENGTH + 2400
private const val ML_KEM_768_CIPHERTEXT_LENGTH = 1088
private const val X_WING_PUBLIC_KEY_LENGTH = 1216
private const val X_WING_SECRET_KEY_LENGTH = 32
private const val X_WING_CIPHERTEXT_LENGTH = 1120
private const val SHARED_SECRET_LENGTH = 32

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumMlKem768KeyPair(seed: ByteArray): ByteArray =
    output(ML_KEM_768_KEY_PAIR_LENGTH) { outputPointer ->
        seed.pinned { seedPointer ->
            crypto_kem_mlkem768_seed_keypair(
                outputPointer,
                (outputPointer + ML_KEM_768_PUBLIC_KEY_LENGTH)!!,
                seedPointer,
            )
        }
    }.checked("crypto_kem_mlkem768_seed_keypair")

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumMlKem768Encapsulate(
    publicKey: ByteArray,
    seed: ByteArray,
): ByteArray? =
    output(ML_KEM_768_CIPHERTEXT_LENGTH + SHARED_SECRET_LENGTH) { outputPointer ->
        publicKey.pinned { publicKeyPointer ->
            seed.pinned { seedPointer ->
                crypto_kem_mlkem768_enc_deterministic(
                    outputPointer,
                    (outputPointer + ML_KEM_768_CIPHERTEXT_LENGTH)!!,
                    publicKeyPointer,
                    seedPointer,
                )
            }
        }
    }

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumMlKem768Decapsulate(
    secretKey: ByteArray,
    ciphertext: ByteArray,
): ByteArray =
    output(SHARED_SECRET_LENGTH) { outputPointer ->
        secretKey.pinned { secretKeyPointer ->
            ciphertext.pinned { ciphertextPointer ->
                crypto_kem_mlkem768_dec(outputPointer, ciphertextPointer, secretKeyPointer)
            }
        }
    }.checked("crypto_kem_mlkem768_dec")

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumXWingPublicKey(seed: ByteArray): ByteArray =
    memScoped {
        val secretKey = allocArray<UByteVar>(X_WING_SECRET_KEY_LENGTH)
        val publicKey =
            output(X_WING_PUBLIC_KEY_LENGTH) { outputPointer ->
                seed.pinned { seedPointer -> crypto_kem_xwing_seed_keypair(outputPointer, secretKey, seedPointer) }
            }
        sodium_memzero(secretKey, X_WING_SECRET_KEY_LENGTH.convert())
        publicKey.checked("crypto_kem_xwing_seed_keypair")
    }

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumXWingEncapsulate(
    publicKey: ByteArray,
    seed: ByteArray,
): ByteArray? =
    output(X_WING_CIPHERTEXT_LENGTH + SHARED_SECRET_LENGTH) { outputPointer ->
        publicKey.pinned { publicKeyPointer ->
            seed.pinned { seedPointer ->
                crypto_kem_xwing_enc_deterministic(
                    outputPointer,
                    (outputPointer + X_WING_CIPHERTEXT_LENGTH)!!,
                    publicKeyPointer,
                    seedPointer,
                )
            }
        }
    }

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumXWingDecapsulate(
    secretKey: ByteArray,
    ciphertext: ByteArray,
): ByteArray? =
    output(SHARED_SECRET_LENGTH) { outputPointer ->
        secretKey.pinned { secretKeyPointer ->
            ciphertext.pinned { ciphertextPointer ->
                crypto_kem_xwing_dec(outputPointer, ciphertextPointer, secretKeyPointer)
            }
        }
    }

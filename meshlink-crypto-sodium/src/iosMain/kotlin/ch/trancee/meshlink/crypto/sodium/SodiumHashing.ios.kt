package ch.trancee.meshlink.crypto.sodium

import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_generichash_blake2b
import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_hash_sha256
import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_kdf_hkdf_sha256_expand
import ch.trancee.meshlink.crypto.sodium.cinterop.crypto_kdf_hkdf_sha256_extract
import ch.trancee.meshlink.internal.CryptoProvider.Companion.SHA256_LENGTH
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.convert
import kotlinx.cinterop.reinterpret

// cinterop bindings to the static libsodium linked into the framework. A thin adapter (ADR 0005
// "Coverage"): it only pins arrays and calls libsodium; the common tests prove it on the simulator.

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumBlake2b(
    outLength: Int,
    input: ByteArray,
    key: ByteArray?,
): ByteArray =
    output(outLength) { outputPointer ->
        input.pinned { inputPointer ->
            // An absent key must be NULL, as libsodium requires for an unkeyed hash.
            (key ?: byteArrayOf(0)).pinned { keyPointer ->
                crypto_generichash_blake2b(
                    outputPointer,
                    outLength.convert(),
                    inputPointer,
                    input.size.convert(),
                    if (key == null) null else keyPointer,
                    (key?.size ?: 0).convert(),
                )
            }
        }
    }.checked("crypto_generichash_blake2b")

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumSha256(input: ByteArray): ByteArray =
    output(SHA256_LENGTH) { outputPointer ->
        input.pinned { crypto_hash_sha256(outputPointer, it, input.size.convert()) }
    }.checked("crypto_hash_sha256")

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumHkdfSha256Extract(
    salt: ByteArray,
    ikm: ByteArray,
): ByteArray =
    output(SHA256_LENGTH) { outputPointer ->
        salt.pinned { saltPointer ->
            ikm.pinned { ikmPointer ->
                crypto_kdf_hkdf_sha256_extract(
                    outputPointer,
                    saltPointer,
                    salt.size.convert(),
                    ikmPointer,
                    ikm.size.convert(),
                )
            }
        }
    }.checked("crypto_kdf_hkdf_sha256_extract")

@OptIn(ExperimentalForeignApi::class)
internal actual fun sodiumHkdfSha256Expand(
    prk: ByteArray,
    info: ByteArray,
    length: Int,
): ByteArray =
    output(length) { outputPointer ->
        prk.pinned { prkPointer ->
            info.pinned { infoPointer ->
                crypto_kdf_hkdf_sha256_expand(
                    outputPointer,
                    length.convert(),
                    infoPointer.reinterpret(),
                    info.size.convert(),
                    prkPointer,
                )
            }
        }
    }.checked("crypto_kdf_hkdf_sha256_expand")

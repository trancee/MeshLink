package ch.trancee.meshlink.vectors

import ch.trancee.meshlink.internal.CryptoFailure
import ch.trancee.meshlink.internal.CryptoResult
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The value of a [CryptoResult.Ok]; any other result fails the assertion. */
public fun <T> CryptoResult<T>.ok(): T = assertIs<CryptoResult.Ok<T>>(this).value

/** Asserts that this result failed for [reason]. */
public fun CryptoResult<*>.assertFailed(reason: CryptoFailure) {
    assertEquals(reason, assertIs<CryptoResult.Failed>(this).reason)
}

/** A copy of these bytes with the lowest bit of byte [index] flipped. */
public fun ByteArray.flipped(index: Int): ByteArray = copyOf().also { it[index] = (it[index].toInt() xor 1).toByte() }

package ch.trancee.meshlink.vectors

private const val RADIX = 16
private const val DIGITS_PER_BYTE = 2
private const val BYTE_MASK = 0xff

/** The bytes of this lowercase or uppercase hex string, two digits per byte. */
public fun String.hex(): ByteArray = chunked(DIGITS_PER_BYTE).map { it.toInt(RADIX).toByte() }.toByteArray()

/** These bytes as lowercase hex, two digits per byte. */
public fun ByteArray.hex(): String = joinToString("") { it.hexDigits() }

private fun Byte.hexDigits(): String = (toInt() and BYTE_MASK).toString(RADIX).padStart(DIGITS_PER_BYTE, '0')

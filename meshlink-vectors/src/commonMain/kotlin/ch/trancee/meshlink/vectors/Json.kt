package ch.trancee.meshlink.vectors

/**
 * A parsed JSON value, read by [Json.parse]. Test-only: it reads the embedded vector files, so the
 * runner needs no JSON library (ticket 19, ADR 0005).
 */
internal sealed interface Json {
    class Object(
        val members: Map<String, Json>,
    ) : Json

    class Array(
        val items: List<Json>,
    ) : Json

    class Text(
        val value: String,
    ) : Json

    /** A number kept as its source text, so a u64 such as a nonce stays exact. */
    class Number(
        val text: String,
    ) : Json

    class Bool(
        val value: Boolean,
    ) : Json

    object Null : Json

    operator fun get(key: String): Json {
        val member = (this as? Object)?.members?.get(key)
        return member ?: throw AssertionError("JSON has no member \"$key\"")
    }

    fun has(key: String): Boolean = (this as? Object)?.members?.containsKey(key) == true

    val string: String get() = (this as? Text)?.value ?: throw AssertionError("JSON value is not a string")

    val list: List<Json> get() = (this as? Array)?.items ?: throw AssertionError("JSON value is not an array")

    val bool: Boolean get() = (this as? Bool)?.value ?: throw AssertionError("JSON value is not a boolean")

    val int: Int get() = number.toInt()

    val uInt: UInt get() = number.toUInt()

    val long: Long get() = number.toLong()

    val uLong: ULong get() = number.toULong()

    private val number: String get() = (this as? Number)?.text ?: throw AssertionError("JSON value is not a number")

    companion object {
        fun parse(text: String): Json = Parser(text).document()
    }
}

private class Parser(
    text: String,
) {
    private val cursor = Cursor(text)

    fun document(): Json {
        val value = value()
        cursor.skipWhitespace()
        if (!cursor.atEnd) cursor.fail("trailing characters")
        return value
    }

    private fun value(): Json {
        cursor.skipWhitespace()
        return when (cursor.peek()) {
            '{' -> jsonObject()
            '[' -> array()
            '"' -> Json.Text(string())
            't' -> literal("true", Json.Bool(true))
            'f' -> literal("false", Json.Bool(false))
            'n' -> literal("null", Json.Null)
            else -> Json.Number(cursor.number())
        }
    }

    private fun jsonObject(): Json {
        cursor.expect('{')
        val members = LinkedHashMap<String, Json>()
        cursor.skipWhitespace()
        if (cursor.peek() == '}') {
            cursor.next()
            return Json.Object(members)
        }
        do {
            cursor.skipWhitespace()
            val key = string()
            cursor.skipWhitespace()
            cursor.expect(':')
            if (members.put(key, value()) != null) cursor.fail("duplicate member \"$key\"")
            cursor.skipWhitespace()
        } while (cursor.next() == ',')
        if (cursor.previous() != '}') cursor.fail("expected '}'")
        return Json.Object(members)
    }

    private fun array(): Json {
        cursor.expect('[')
        val items = ArrayList<Json>()
        cursor.skipWhitespace()
        if (cursor.peek() == ']') {
            cursor.next()
            return Json.Array(items)
        }
        do {
            items += value()
            cursor.skipWhitespace()
        } while (cursor.next() == ',')
        if (cursor.previous() != ']') cursor.fail("expected ']'")
        return Json.Array(items)
    }

    private fun string(): String {
        cursor.expect('"')
        return buildString {
            while (true) {
                when (val character = cursor.next()) {
                    '"' -> return@buildString
                    '\\' -> append(escape())
                    else -> if (character < ' ') cursor.fail("control character in string") else append(character)
                }
            }
        }
    }

    private fun escape(): Char =
        when (val character = cursor.next()) {
            '"', '\\', '/' -> character
            'b' -> '\b'
            'f' -> '\u000c'
            'n' -> '\n'
            'r' -> '\r'
            't' -> '\t'
            'u' -> cursor.take(HEX_DIGITS, "short \\u escape").toInt(HEX).toChar()
            else -> cursor.fail("bad escape \\$character")
        }

    private fun literal(
        word: String,
        value: Json,
    ): Json {
        if (cursor.take(word.length, "bad literal") != word) cursor.fail("bad literal")
        return value
    }

    private companion object {
        const val HEX = 16
        const val HEX_DIGITS = 4
    }
}

/** A read position in JSON [text]; every failure names the position. */
private class Cursor(
    private val text: String,
) {
    private var at = 0

    val atEnd: Boolean get() = at == text.length

    fun peek(): Char = if (at < text.length) text[at] else fail("unexpected end")

    fun next(): Char = peek().also { at++ }

    fun previous(): Char = text[at - 1]

    fun expect(expected: Char) {
        if (next() != expected) fail("expected '$expected'")
    }

    /** The next [length] characters; fails with [reason] if fewer are left. */
    fun take(
        length: Int,
        reason: String,
    ): String {
        if (at + length > text.length) fail(reason)
        return text.substring(at, at + length).also { at += length }
    }

    fun number(): String {
        val start = at
        while (at < text.length && text[at] in NUMBER_CHARACTERS) at++
        val number = text.substring(start, at)
        if (number.isEmpty() || number.toDoubleOrNull() == null) fail("bad value")
        return number
    }

    fun skipWhitespace() {
        while (at < text.length && text[at] in " \t\r\n") at++
    }

    fun fail(reason: String): Nothing = throw IllegalArgumentException("JSON at $at: $reason")

    private companion object {
        const val NUMBER_CHARACTERS = "+-0123456789.eE"
    }
}

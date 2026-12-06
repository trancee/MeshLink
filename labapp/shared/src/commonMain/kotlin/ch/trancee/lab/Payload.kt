package ch.trancee.lab

/** The SHA-256 digest of [bytes]. */
internal expect fun sha256(bytes: ByteArray): ByteArray

/**
 * Writes [line] and a newline to the file [name] in [directory], creating both if needed; appends
 * when [append], otherwise replaces the file.
 */
internal expect fun writeLine(
    directory: String,
    name: String,
    line: String,
    append: Boolean,
)

/**
 * Writes the lines of run [runId] to `<runId>.jsonl` in [directory]. The first line replaces the file
 * an earlier run with the same id left, so the host never reads that run's `done` record as this one's.
 */
internal fun resultsFile(
    directory: String,
    runId: String,
): (String) -> Unit {
    var append = false
    return { line ->
        writeLine(directory, "$runId.jsonl", line, append)
        append = true
    }
}

/** The lab message: a text body followed by its SHA-256, so the receiver checks it arrived intact. */
internal object Payload {
    private const val DIGEST_BYTES = 32
    private const val HEADER_BYTES = 16
    private const val SEQUENCE = "seq="
    private const val FILLER = "."

    fun create(body: String): ByteArray {
        val bytes = body.encodeToByteArray()
        return bytes + sha256(bytes)
    }

    /**
     * A message of [size] bytes in all: the line `seq=<sequence>`, filler, then the digest, so the
     * receiver tells the numbered messages of a link scenario apart.
     */
    fun numbered(
        sequence: Int,
        size: Int,
    ): ByteArray {
        val header = "$SEQUENCE$sequence\n"
        val smallest = header.length + DIGEST_BYTES
        require(size >= smallest) { "a numbered message needs at least $smallest bytes" }
        return create(header + FILLER.repeat(size - DIGEST_BYTES - header.length))
    }

    /** The sequence number of a [numbered] message, or `null` if [payload] isn't one. */
    fun sequence(payload: ByteArray): Int? {
        val prefix = payload.copyOfRange(0, minOf(payload.size, HEADER_BYTES)).decodeToString()
        if (!prefix.startsWith(SEQUENCE)) return null
        return prefix.removePrefix(SEQUENCE).substringBefore('\n', missingDelimiterValue = "").toIntOrNull()
    }

    fun intact(payload: ByteArray): Boolean {
        val split = payload.size - DIGEST_BYTES
        if (split < 0) return false
        return sha256(payload.copyOfRange(0, split)).contentEquals(payload.copyOfRange(split, payload.size))
    }

    fun hex(bytes: ByteArray): String = bytes.toHexString()
}

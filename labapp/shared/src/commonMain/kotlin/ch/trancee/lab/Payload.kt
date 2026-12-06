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

    fun create(body: String): ByteArray {
        val bytes = body.encodeToByteArray()
        return bytes + sha256(bytes)
    }

    fun intact(payload: ByteArray): Boolean {
        val split = payload.size - DIGEST_BYTES
        if (split < 0) return false
        return sha256(payload.copyOfRange(0, split)).contentEquals(payload.copyOfRange(split, payload.size))
    }

    fun hex(bytes: ByteArray): String = bytes.toHexString()
}

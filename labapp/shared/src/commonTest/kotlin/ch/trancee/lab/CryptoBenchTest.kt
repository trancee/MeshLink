package ch.trancee.lab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class CryptoBenchTest {
    private val repetitions = Repetitions(warmUp = 1, timed = 3)
    private val vectorFile = setOf("vectors/handshake-hfs.json")

    @Test
    fun recordsEveryOperationEveryHandshakeSideAndTheVectorsAndPasses() {
        val lines = mutableListOf<String>()
        // A frozen clock: every step takes 0 ns, so the bars pass however busy the host is.
        val frozen = TestTimeSource()

        val failures =
            CryptoBench(Recorder(lines::add, frozen.markNow()), frozen::markNow, repetitions, vectorFile).run()

        assertEquals(emptyList(), failures)
        val operations = lines.filter { "\"event\":\"bench\"" in it }.map { it.field("operation") }
        assertEquals(
            listOf(
                "x25519-keypair",
                "x25519-scalarmult",
                "ed25519-sign",
                "ed25519-verify",
                "chacha20poly1305-seal-244",
                "chacha20poly1305-seal-2048",
                "sha256-2048",
                "blake2b-2048",
                "hkdf-sha256",
                "mlkem768-keypair",
                "mlkem768-encapsulate",
                "mlkem768-decapsulate",
                "xwing-keypair",
                "xwing-encapsulate",
                "xwing-decapsulate",
            ),
            operations,
        )
        val sides =
            lines.filter { "\"event\":\"handshake\"" in it }.map { it.field("pattern") + " " + it.field("side") }
        val patterns = listOf("xx", "xx+psk3", "xxhfs", "xxhfs+psk3")
        assertEquals(patterns.flatMap { listOf("$it initiator", "$it responder") }, sides)
        assertTrue(lines.single { "\"event\":\"vectors\"" in it }.contains("\"result\":\"pass\""))
    }

    @Test
    fun aHandshakeSideOrSealOverItsBarFails() {
        val time = TestTimeSource()
        val slow = { time.markNow().also { time += 60.milliseconds } }

        val failures = CryptoBench(Recorder({}, time.markNow()), slow, repetitions, vectorFile).run()

        assertEquals(
            listOf(
                "C3 chacha20poly1305-seal-244: median 60000000 ns over 500000 ns",
                "C3 chacha20poly1305-seal-2048: median 60000000 ns over 500000 ns",
            ),
            failures.take(2),
        )
        assertEquals(
            listOf("C1 xxhfs initiator", "C1 xxhfs responder", "C1 xxhfs+psk3 initiator", "C1 xxhfs+psk3 responder"),
            failures.drop(2).map { it.substringBefore(':') },
        )
    }

    @Test
    fun aBenchPastItsDeadlineStopsAndFails() {
        val lines = mutableListOf<String>()
        val time = TestTimeSource()
        val slow = { time.markNow().also { time += 60.milliseconds } }

        val failures =
            CryptoBench(Recorder(lines::add, time.markNow()), slow, repetitions, vectorFile, deadline = 1.seconds).run()

        assertTrue(failures.last().startsWith("deadline: stopped after 1s at "), failures.toString())
        assertTrue(lines.count { "\"event\":\"bench\"" in it } < 15)
        assertEquals(0, lines.count { "\"event\":\"handshake\"" in it })
    }

    @Test
    fun aMissingVectorFileFailsTheRunNamingIt() {
        val lines = mutableListOf<String>()
        val frozen = TestTimeSource()
        val absent = setOf("vectors/absent.json")

        val failures = CryptoBench(Recorder(lines::add, frozen.markNow()), frozen::markNow, repetitions, absent).run()

        assertEquals(listOf("vectors: not embedded: [vectors/absent.json]"), failures)
        assertTrue(lines.single { "\"event\":\"vectors\"" in it }.contains("\"result\":\"fail\""))
    }

    private fun String.field(name: String): String = substringAfter("\"$name\":\"").substringBefore('"')
}

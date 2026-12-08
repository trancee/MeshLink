package ch.trancee.lab

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.meshLinkConfig
import ch.trancee.meshlink.testing.VirtualMesh
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Four nodes all in reach of each other run a `mesh-line-*` scenario, which forces them into a line. */
class MeshLineTest {
    @Test
    fun everyPhoneOfALineDeliversItsUnicastsToEveryOtherOverItsNeighbors() =
        runTest(timeout = TIMEOUT) {
            val records = line(LabArgs.MESH_LINE_UNICAST, 120.seconds)

            assertEquals(List(PHONES) { "pass" }, records.map { it.result() })
            assertTrue(
                records[0].any {
                    "\"event\":\"status\"" in it && "\"status\":\"Delivered\"" in it && "\"hops\":3" in it
                },
            )
            // The ends are in reach of each other, so they link up and refuse each other after the hello.
            val refusals = listOf(records[0] to 3, records[PHONES - 1] to 0)
            assertTrue(refusals.any { (ends, other) -> ends.any { "\"event\":\"refusal\",\"position\":$other" in it } })
        }

    @Test
    fun everyPhoneOfALineReceivesTheBroadcastsOfBothEnds() =
        runTest(timeout = TIMEOUT) {
            val records = line(LabArgs.MESH_LINE_BROADCAST, 120.seconds)

            assertEquals(List(PHONES) { "pass" }, records.map { it.result() })
        }

    @Test
    fun theEndsOfALineKeepTalkingWhileTheLastLinkDropsTwice() =
        runTest(timeout = TIMEOUT) {
            val records = line(LabArgs.MESH_LINE_CHURN, 600.seconds)

            assertEquals(List(PHONES) { "pass" }, records.map { it.result() })
            val dropper = records[LineRules.dropper(PHONES)]
            val drops = dropper.count { "\"event\":\"drop\"" in it && "\"dropped\":true" in it }
            assertEquals(2, drops)
        }

    @Test
    fun theEndsOfALineDeliverEveryMessageOnceWhileARelayIsStopped() =
        runTest(timeout = TIMEOUT) {
            val records = line(LabArgs.MESH_LINE_STORE, 900.seconds)

            assertEquals(List(PHONES) { "pass" }, records.map { it.result() })
            val outage = records[LineRules.STOPPER].single { "\"event\":\"outage\"" in it }
            assertTrue("\"restarted\":true" in outage && "\"relinked\":true" in outage, outage)
            // A message sent while the relay was stopped waited for it: its receipt took longer than a minute.
            val waited = { record: String -> latency(record) > 60_000 }
            listOf(records[0], records[PHONES - 1]).forEach { end ->
                assertTrue(end.any { "\"status\":\"Delivered\"" in it && waited(it) }, end.joinToString("\n"))
            }
        }

    /** Runs [scenario] for [duration] on four nodes in one reach, each recording like a phone; returns the records. */
    private suspend fun TestScope.line(
        scenario: String,
        duration: Duration,
    ): List<List<String>> {
        val mesh = VirtualMesh(this)
        val nodes = List(PHONES) { mesh.node(config()) }
        nodes.forEachIndexed { index, node -> nodes.drop(index + 1).forEach { mesh.connect(node, it) } }
        val ids = nodes.map { node -> whoamiOf(node) }
        val records = List(PHONES) { mutableListOf<String>() }
        val failures =
            nodes
                .mapIndexed { position, node ->
                    val args =
                        LabArgs.parse(
                            listOf(
                                "scenario=$scenario",
                                "run=r",
                                "line=${ids.joinToString("-")}",
                                "position=$position",
                                "duration=${duration.inWholeSeconds}",
                            ),
                        )
                    val recorder = Recorder(records[position]::add, testScheduler.timeSource.markNow())
                    async { MeshLine(node, args, recorder).run().also { recorder.done(it) } }
                }.awaitAll()
        nodes.forEach {
            it.stop()
            it.close()
        }
        assertEquals(List(PHONES) { emptyList() }, failures)
        return records
    }

    private suspend fun TestScope.whoamiOf(node: MeshLink): String {
        val records = mutableListOf<String>()
        val failures = whoami(node, 10.seconds, Recorder(records::add, testScheduler.timeSource.markNow()))
        node.stop()
        assertEquals(emptyList(), failures)
        return records.single().substringAfter("\"node_id\":\"").substringBefore('"')
    }

    private fun Recorder.done(failures: List<String>) {
        record("done", "result" to if (failures.isEmpty()) "pass" else "fail")
    }

    private fun latency(record: String): Long {
        val digits = record.substringAfter("\"latency_ms\":", "0").takeWhile(Char::isDigit)
        return digits.toLong()
    }

    private fun List<String>.result() = last().substringAfter("\"result\":\"").substringBefore('"')

    private fun config() = meshLinkConfig(Preset.OfflineChat, SecurityProfile.Unsecured) { meshId = "lab-line" }.build()

    private companion object {
        const val PHONES = 4
        val TIMEOUT = 5.minutes
    }
}

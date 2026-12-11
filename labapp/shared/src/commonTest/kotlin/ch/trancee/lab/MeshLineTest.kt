package ch.trancee.lab

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.meshLinkConfig
import ch.trancee.meshlink.testing.VirtualMesh
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
            val records = line(LabArgs.MESH_LINE_UNICAST, 300.seconds)

            assertEquals(List(PHONES) { "pass" }, records.map { it.result() })
            assertTrue(
                records[0].any {
                    "\"event\":\"status\"" in it && "\"status\":\"Delivered\"" in it && "\"hops\":3" in it
                },
            )
            // The ends are in reach of each other, so they link up and refuse each other after the hello.
            val refusals = listOf(records[0] to 3, records[PHONES - 1] to 0)
            assertTrue(refusals.any { (ends, other) -> ends.any { "\"event\":\"refusal\",\"position\":$other" in it } })
            // Every few seconds a relay samples the bytes on each link to a neighbor, and its queues.
            val samples = records[1].filter { "\"event\":\"link_sample\"" in it }
            listOf(0, 2).forEach { neighbor ->
                val last = samples.last { "\"position\":$neighbor," in it }
                assertTrue(sampled(last, "bytes_sent") > 0 && sampled(last, "bytes_received") > 0, last)
            }
            assertTrue(records[1].any { "\"event\":\"node_sample\"" in it && "\"frames_relayed\":0," !in it })
            // Each phone paces its sends, so the line measures delivery rather than one burst's airtime.
            val sends = records[0].filter { "\"event\":\"send\"" in it }.map { sampled(it, "t_ms") }
            assertEquals(LineRules.UNICASTS * (PHONES - 1), sends.size)
            val gap = LineRules.UNICAST_GAP.inWholeMilliseconds
            assertTrue(sends.zipWithNext().all { (first, next) -> next - first >= gap }, "$sends")
            // A line records every diagnostic, not only the link events: here its scan windows.
            assertTrue(records[0].any { "\"event\":\"diagnostic\",\"code\":\"ML2001\"" in it })
        }

    @Test
    fun aLineWhoseLastNeighborsComeIntoReachAfterNinetySecondsStillLinksUpInTime() =
        runTest(timeout = TIMEOUT) {
            val records = line(LabArgs.MESH_LINE_UNICAST, 300.seconds, lateNeighbors = 2 to 3)

            assertEquals(List(PHONES) { "pass" }, records.map { it.result() })
        }

    @Test
    fun everyPhoneOfALineReceivesTheBroadcastsOfBothEnds() =
        runTest(timeout = TIMEOUT) {
            val records = line(LabArgs.MESH_LINE_BROADCAST, 300.seconds)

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

    /**
     * Runs [scenario] for [duration] on four nodes in one reach, each recording like a phone, and
     * returns the records. The [lateNeighbors] come into reach of each other only after [LATE] of it.
     */
    private suspend fun TestScope.line(
        scenario: String,
        duration: Duration,
        lateNeighbors: Pair<Int, Int>? = null,
    ): List<List<String>> {
        val mesh = VirtualMesh(this)
        val nodes = List(PHONES) { mesh.node(config()) }
        val late = lateNeighbors?.let { (first, second) -> nodes[first] to nodes[second] }
        nodes.forEachIndexed { index, node ->
            nodes.drop(index + 1).filter { node to it != late }.forEach { mesh.connect(node, it) }
        }
        val ids = nodes.map { node -> whoamiOf(node) }
        late?.let { (first, second) ->
            launch {
                delay(LATE)
                mesh.connect(first, second)
            }
        }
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

    private fun latency(record: String): Long = sampled(record, "latency_ms")

    private fun sampled(
        record: String,
        field: String,
    ): Long = record.substringAfter("\"$field\":", "0").takeWhile(Char::isDigit).toLong()

    private fun List<String>.result() = last().substringAfter("\"result\":\"").substringBefore('"')

    private fun config() =
        meshLinkConfig(Preset.OfflineChat, SecurityProfile.Unsecured) {
            meshId = "lab-line"
            // As LabSession sets it for every line run.
            diagnostics.debug = true
        }.build()

    private companion object {
        const val PHONES = 4
        val TIMEOUT = 5.minutes
        val LATE = 90.seconds
    }
}

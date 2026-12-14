package ch.trancee.lab

import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.meshLinkConfig
import ch.trancee.meshlink.testing.VirtualMesh
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/** Two nodes in reach run `link-stop`: the one launched with `leaves=1` stops and restarts under load. */
class LinkStopTest {
    @Test
    fun theStopperStopsAndRelinksTwentyTimesWhileBothSidesSend() =
        runTest(timeout = 5.minutes) {
            val mesh = VirtualMesh(this)
            val nodes = List(2) { mesh.node(config()) }
            mesh.connect(nodes[0], nodes[1])
            val records = List(2) { mutableListOf<String>() }

            val failures =
                nodes
                    .mapIndexed { index, node ->
                        val arguments = listOf("scenario=link-stop", "run=r", "duration=1200", "leaves=$index")
                        val args = LabArgs.parse(arguments)
                        val recorder = Recorder(records[index]::add, testScheduler.timeSource.markNow())
                        // The host app stops the node once the scenario returns.
                        async { LinkStop(node, args, recorder).run().also { node.stop() } }
                    }.awaitAll()
            nodes.forEach {
                it.stop()
                it.close()
            }

            assertEquals(listOf(emptyList(), emptyList()), failures)
            val cycles = records[1].filter { "\"event\":\"stop_cycle\"" in it }
            assertEquals(StopRules.CYCLES, cycles.size)
            assertEquals(5, cycles.count { "\"cancelled\":true" in it })
            assertTrue(cycles.all { "\"running\":true" in it }, cycles.joinToString("\n"))
            // Each stop came with this phone's own burst still being written, and the peer's load.
            assertTrue(records[1].count { "\"event\":\"load\"" in it } >= StopRules.CYCLES)
            records.forEach { phone -> assertTrue(phone.any { "\"event\":\"received\"" in it }) }
        }

    private fun config() =
        meshLinkConfig(Preset.OfflineChat, SecurityProfile.Unsecured) {
            meshId = "lab-stop"
        }.build()
}

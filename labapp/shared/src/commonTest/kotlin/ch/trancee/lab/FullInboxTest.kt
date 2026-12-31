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

/** Two nodes in reach run `inbox-full`: the one launched with `leaves=1` drains its full inbox only at refusals. */
class FullInboxTest {
    @Test
    fun classicalDeliversEveryRefusedMessageByTheRetryAfterAnEarlyOrALateDrain() = run(LabProfile.CLASSICAL)

    @Test
    fun postQuantumDeliversEveryRefusedMessageByTheRetryAfterAnEarlyOrALateDrain() = run(LabProfile.POST_QUANTUM)

    private fun run(profile: LabProfile) =
        runTest(timeout = 5.minutes) {
            val mesh = VirtualMesh(this)
            val nodes = List(2) { mesh.node(config(profile.securityProfile)) }
            mesh.connect(nodes[0], nodes[1])
            val records = List(2) { mutableListOf<String>() }

            val failures =
                nodes
                    .mapIndexed { index, node ->
                        val arguments = listOf("scenario=inbox-full", "run=r", "duration=1200", "profile=${profile.label}", "leaves=$index")
                        val args = LabArgs.parse(arguments)
                        val recorder = Recorder(records[index]::add, testScheduler.timeSource.markNow())
                        // The host app stops the node once the scenario returns.
                        async { FullInbox(node, args, recorder).run().also { node.stop() } }
                    }.awaitAll()
            nodes.forEach {
                it.stop()
                it.close()
            }

            assertEquals(listOf(emptyList(), emptyList()), failures)
            val drains = records[1].filter { "\"event\":\"drain_cycle\"" in it }
            assertEquals(InboxRules.CYCLES, drains.size, drains.joinToString("\n"))
            // Each late drain waited for the coalescing window to close after its first refusal.
            val waits = drains.filter { "\"early\":false" in it }.map { Regex("\"waited_ms\":(\\d+)").find(it)!!.groupValues[1].toLong() }
            assertTrue(waits.all { it >= InboxRules.WINDOW.inWholeMilliseconds }, drains.joinToString("\n"))
            // The fills and the warm-up message.
            assertEquals(InboxRules.CYCLES * InboxRules.MESSAGES + 1, records[1].count { "\"event\":\"received\"" in it })
        }

    private fun config(profile: SecurityProfile) =
        meshLinkConfig(Preset.OfflineChat, profile) {
            meshId = "lab-inbox"
        }.build()
}

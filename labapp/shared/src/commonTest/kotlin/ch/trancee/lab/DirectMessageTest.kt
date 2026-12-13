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

/** Two nodes in reach of each other run the `direct-message` scenario, each like a phone. */
class DirectMessageTest {
    @Test
    fun eachPhoneMarksThePeersMessageReadAndSeesItsOwnMessageRead() =
        runTest(timeout = 5.minutes) {
            val mesh = VirtualMesh(this)
            val config = meshLinkConfig(Preset.OfflineChat, SecurityProfile.Unsecured) { meshId = "lab-r" }.build()
            val nodes = List(2) { mesh.node(config) }
            mesh.connect(nodes[0], nodes[1])
            val records = List(2) { mutableListOf<String>() }

            val failures =
                nodes
                    .mapIndexed { index, node ->
                        val recorder = Recorder(records[index]::add, testScheduler.timeSource.markNow())
                        async { DirectMessage(node, argsFor(index), recorder).run() }
                    }.awaitAll()
            nodes.forEach { it.close() }

            assertEquals(List(2) { emptyList() }, failures)
            records.forEach { phone ->
                assertTrue(phone.any { "\"event\":\"status\"" in it && "\"status\":\"Read\"" in it }, "$phone")
            }
        }

    @Test
    fun eachPhoneRecordsItsDiagnostics() =
        runTest(timeout = 5.minutes) {
            val mesh = VirtualMesh(this)
            val config = meshLinkConfig(Preset.OfflineChat, SecurityProfile.Unsecured) { meshId = "lab-r" }.build()
            val nodes = List(2) { mesh.node(config) }
            mesh.connect(nodes[0], nodes[1])
            val records = List(2) { mutableListOf<String>() }

            nodes
                .mapIndexed { index, node ->
                    val recorder = Recorder(records[index]::add, testScheduler.timeSource.markNow())
                    async { DirectMessage(node, argsFor(index), recorder).run() }
                }.awaitAll()
            nodes.forEach { it.close() }

            records.forEach { phone ->
                assertTrue(phone.any { "\"event\":\"diagnostic\"" in it && "\"code\":\"ML3001\"" in it }, "$phone")
            }
        }

    private fun argsFor(index: Int): LabArgs {
        val tokens = listOf("scenario=direct-message", "run=r", "peer=p$index", "mesh=lab-r", "duration=60")
        return LabArgs.parse(tokens)
    }
}

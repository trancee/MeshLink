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
import kotlin.time.Duration.Companion.minutes

/** PROTOTYPE [DEBUG-r62]: link-fragments on two VirtualMesh nodes, as on pixel6 + se2016. */
class PrototypeFragmentsTest {
    @Test
    fun fragments() =
        runTest(timeout = 10.minutes) {
            val mesh = VirtualMesh(this)
            mesh.prototypeAirtime(System.getenv("PROTO_AIRTIME")?.toInt() ?: 2500)
            mesh.prototypeCoc = System.getenv("PROTO_COC") == "1"
            mesh.prototypeChannelWindow = System.getenv("PROTO_WINDOW")?.toInt() ?: 8
            val profile = if (System.getenv("PROTO_UNSECURED") == "1") SecurityProfile.Unsecured else SecurityProfile.Classical
            val config = meshLinkConfig(Preset.OfflineChat, profile) { meshId = "lab-f"; diagnostics.debug = true }.build()
            val nodes = List(2) { mesh.node(config) }
            mesh.connect(nodes[0], nodes[1])
            val records = List(2) { mutableListOf<String>() }
            val failures =
                nodes.mapIndexed { index, node ->
                    val recorder = Recorder(records[index]::add, testScheduler.timeSource.markNow())
                    val args = LabArgs.parse(listOf("scenario=link-fragments", "run=r", "peer=p$index", "mesh=lab-f", "duration=240"))
                    async { LinkFragments(node, args, recorder).run() }
                }.awaitAll()
            nodes.forEach { it.close() }
            records.forEachIndexed { index, r -> r.filter { "\"status\"" in it || "\"received\"" in it || "ML30" in it || "bearer" in it }.forEach { println("PROTO $index $it") } }
            assertEquals(List(2) { emptyList() }, failures)
        }
}

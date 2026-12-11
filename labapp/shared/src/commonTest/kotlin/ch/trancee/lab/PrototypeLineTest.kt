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
import ch.trancee.meshlink.internal.ProtoKnobs
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll

/** PROTOTYPE (throwaway): the 8-phone mesh-line-unicast with all nodes in reach, as on the phones. */
class PrototypeLineTest {
    @Test
    fun line() =
        runTest(timeout = 30.minutes) {
            ProtoKnobs.shareDivisor = System.getenv("PROTO_SHARE")?.toInt() ?: 4
            ProtoKnobs.unicastUnlimited = System.getenv("PROTO_NOLIMIT") == "1"
            ProtoKnobs.holdOff = System.getenv("PROTO_HOLDOFF") == "1"
            ProtoKnobs.retryMinMillis = System.getenv("PROTO_RETRY")?.toLong()
            val phones = 8
            val mesh = VirtualMesh(this)
            mesh.prototypeAirtime(System.getenv("PROTO_AIRTIME")?.toInt())
            val profile = if (System.getenv("PROTO_UNSECURED") == "1") SecurityProfile.Unsecured else SecurityProfile.Classical
            val nodes = List(phones) { mesh.node(meshLinkConfig(Preset.OfflineChat, profile) { meshId = "lab-line"; diagnostics.debug = true; System.getenv("PROTO_PIN")?.let { density = ch.trancee.meshlink.Density.Pinned(ch.trancee.meshlink.DensityClass.valueOf(it)) } }.build()) }
            nodes.forEachIndexed { index, node -> nodes.drop(index + 1).forEach { mesh.connect(node, it) } }
            val ids = nodes.map { node ->
                val records = mutableListOf<String>()
                whoami(node, 10.seconds, Recorder(records::add, testScheduler.timeSource.markNow()))
                node.stop()
                records.single().substringAfter("\"node_id\":\"").substringBefore('"')
            }
            val records = List(phones) { mutableListOf<String>() }
            nodes.mapIndexed { position, node ->
                val args = LabArgs.parse(listOf("scenario=${LabArgs.MESH_LINE_UNICAST}", "run=r", "line=${ids.joinToString("-")}", "position=$position", "duration=600"))
                val recorder = Recorder(records[position]::add, testScheduler.timeSource.markNow())
                async { MeshLine(node, args, recorder).run() }
            }.awaitAll()
            val latencies = records.flatten().filter { "\"event\":\"status\"" in it && "latency_ms" in it }
                .map { it.substringAfter("\"latency_ms\":").takeWhile(Char::isDigit).toLong() / 1000 }
            val buckets = latencies.groupingBy { it / 15 * 15 }.eachCount().toSortedMap()
            val codes = records.flatten().filter { "\"event\":\"diagnostic\"" in it }
                .groupingBy { it.substringAfter("\"code\":\"").take(6) }.eachCount().toSortedMap()
            val held = records.map { r -> r.lastOrNull { "node_sample" in it }?.substringAfter("\"held\":")?.takeWhile(Char::isDigit) }
            val routed = records.map { r -> r.lastOrNull { "\"event\":\"peers\"" in it }?.substringAfter("\"routed\":")?.takeWhile(Char::isDigit) }
            val mid = records[3].lastOrNull { "link_sample" in it && "\"position\":4" in it }
            val frames = records.map { r -> r.lastOrNull { "node_sample" in it }?.let { s -> s.substringAfter("frames_sent\":").takeWhile(Char::isDigit) + "/" + s.substringAfter("frames_relayed\":").takeWhile(Char::isDigit) } }
            println("PROTO mid=$mid frames(sent/relayed)=$frames")
            println("PROTO pin=${System.getenv("PROTO_PIN")} retry=${ProtoKnobs.retryMinMillis} delivered=${latencies.size} buckets=$buckets codes=$codes held=$held routed=$routed")
            nodes.forEach { it.stop(); it.close() }
        }
}

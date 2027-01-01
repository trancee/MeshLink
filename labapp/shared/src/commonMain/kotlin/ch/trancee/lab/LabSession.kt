package ch.trancee.lab

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshLinkConfigBuilder
import ch.trancee.meshlink.MeshLinkException
import ch.trancee.meshlink.MeshPlatform
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.meshLinkConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.time.TimeMark

/**
 * One lab run on this phone. [start] parses the launch arguments, runs the scenario on [platform]
 * through the public API, timing it with [markNow], and writes `<run>.jsonl` to [results]. With
 * `grant=1` it only starts a node, so iOS asks for Bluetooth, and reports the node's state.
 */
public class LabSession internal constructor(
    private val platform: MeshPlatform,
    private val results: String,
    private val tokens: List<String>,
    private val markNow: () -> TimeMark,
    dispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    /** Starts the run; [onStatus] receives a one-line status after each step, on a background thread. */
    public fun start(onStatus: (String) -> Unit) {
        scope.launch { if (GRANT in tokens) grant(onStatus) else run(onStatus) }
    }

    /** Stops the run without a `done` record. */
    public fun cancel() {
        scope.cancel()
    }

    private suspend fun run(onStatus: (String) -> Unit) {
        val write = LabArgs.runId(tokens)?.let { resultsFile(results, it) }
        val recorder =
            Recorder({ line ->
                write?.invoke(line)
                onStatus(line)
            }, markNow())
        val failures =
            try {
                val args = LabArgs.parse(tokens)
                recorder.record(
                    "start",
                    "scenario" to args.scenario,
                    "run" to args.run,
                    "role" to (args.role?.name?.lowercase() ?: "any"),
                    "peer" to args.peer,
                    "mesh" to args.mesh,
                    "profile" to args.profile.label,
                    "gated" to (args.meshKey != null),
                    "bearer" to if (args.gattOnly) LabArgs.GATT else "any",
                    "duration_s" to args.duration.inWholeSeconds,
                )
                when (args.scenario) {
                    LabArgs.CRYPTO_BENCH -> CryptoBench(recorder, markNow, deadline = args.duration).run()
                    else -> node(args).use { scenario(it, args, recorder) }
                }
            } catch (exception: LabArgsException) {
                listOf(exception.message.orEmpty())
            } catch (exception: MeshLinkException) {
                listOf(exception.message.orEmpty())
            }
        failures.forEach { recorder.record("error", "message" to it) }
        recorder.record("done", "result" to if (failures.isEmpty()) "pass" else "fail", "failures" to failures)
    }

    private suspend fun grant(onStatus: (String) -> Unit) {
        val node = MeshLink.create(config(GRANT_MESH, SecurityProfile.Unsecured, meshKey = null), platform)
        scope.launch { node.state.collect { onStatus("state=$it") } }
        node.start()
    }

    private suspend fun MeshLink.use(block: suspend (MeshLink) -> List<String>): List<String> =
        try {
            block(this)
        } finally {
            stop()
            close()
        }

    private suspend fun scenario(
        node: MeshLink,
        args: LabArgs,
        recorder: Recorder,
    ): List<String> =
        LINK_SCENARIOS[args.scenario]?.invoke(node, args, recorder)?.run()
            ?: otherScenario(node, args, recorder)

    private suspend fun otherScenario(
        node: MeshLink,
        args: LabArgs,
        recorder: Recorder,
    ): List<String> =
        when (args.scenario) {
            LabArgs.WHOAMI -> whoami(node, args.duration, recorder)
            in LabArgs.MESH_LINES -> MeshLine(node, args, recorder).run()
            LabArgs.FLEET_SMOKE -> FleetSmoke(node, args, recorder).run()
            else -> DirectMessage(node, args, recorder).run()
        }

    /**
     * The node of a run, with the debug events (`ML3009`, `ML3010`) on: every scenario records them.
     * Every run writes its diagnostics to the platform log, so a stalled phone's events can be read there.
     */
    private fun node(args: LabArgs): MeshLink {
        val config =
            config(args.mesh, args.profile.securityProfile, args.meshKey) {
                l2capUpgrade = !args.gattOnly
                diagnostics.debug = true
                diagnostics.platformLog = true
                if (args.scenario == LabArgs.LINK_FRAGMENT_BREAK) messageLifetimeSeconds = BreakRules.LIFETIME_SECONDS
            }
        return MeshLink.create(config, platform)
    }

    private fun config(
        mesh: String,
        profile: SecurityProfile,
        meshKey: ByteArray?,
        tune: MeshLinkConfigBuilder.() -> Unit = {},
    ) = meshLinkConfig(Preset.OfflineChat, profile) {
        meshId = mesh
        this.meshKey = meshKey
        tune()
    }.build()

    private companion object {
        const val GRANT = "grant=1"
        const val GRANT_MESH = "meshlink-lab-grant"

        val LINK_SCENARIOS: Map<String, (MeshLink, LabArgs, Recorder) -> LinkScenario> =
            mapOf(
                LabArgs.LINK_ROTATION to ::LinkRotation,
                LabArgs.LINK_FRAGMENTS to ::LinkFragments,
                LabArgs.LINK_REKEY to ::LinkRekey,
                LabArgs.LINK_COC to ::LinkCoc,
                LabArgs.LINK_PHY to ::LinkPhy,
                LabArgs.LINK_CREDIT to ::LinkCredit,
                LabArgs.LINK_PROXIMITY to ::LinkProximity,
                LabArgs.LINK_STOP to ::LinkStop,
                LabArgs.LINK_COC_INTERRUPT to ::LinkCocInterrupt,
                LabArgs.INBOX_FULL to ::FullInbox,
                LabArgs.LINK_FRAGMENT_BREAK to ::LinkFragmentBreak,
                LabArgs.SWIFT_TASK_COLLECTION to ::TaskCollection,
            )
    }
}

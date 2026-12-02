package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.MeshPlatform
import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.meshLinkConfig
import io.github.menjoo.cucumberkmp.core.runner.StepsBuilder
import io.github.menjoo.cucumberkmp.core.runner.given
import io.github.menjoo.cucumberkmp.core.runner.then
import io.github.menjoo.cucumberkmp.core.runner.whenever
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlin.coroutines.ContinuationInterceptor
import kotlin.test.assertEquals

/**
 * Version selection (spec "Version selection"): a peripheral that does not speak the version its central chose
 * in the first `PLAIN_HELLO` or `HANDSHAKE` sends `CLOSE` with `UNSUPPORTED_VERSION`.
 */
@OptIn(ExperimentalCoroutinesApi::class, InternalMeshLinkApi::class)
internal fun StepsBuilder.versionSteps() {
    lateinit var scope: TestScope
    lateinit var air: VirtualAir
    lateinit var alice: VirtualPlatform
    lateinit var profile: SecurityProfile
    val nodes = mutableListOf<MeshLink>()
    var seen = emptyList<DiagnosticEvent>()
    after {
        nodes.forEach { it.close() }
        if (nodes.isNotEmpty()) scope.backgroundScope.cancel()
    }

    given("Alice is running in a(n) {word} mesh") { name: String ->
        profile = PROFILES.getValue(name)
        scope = TestScope(currentCoroutineContext()[ContinuationInterceptor] as TestDispatcher)
        air = scope.air()
        alice = air.platform(StandardTestDispatcher(scope.testScheduler))
        val config = meshLinkConfig(Preset.OfflineChat, profile) { meshId = MESH }.build()
        nodes += MeshLink.create(config, MeshPlatform.of(alice)).also { it.start() }
        seen = scope.diagnostics(nodes.single(), "ML3008")
    }

    whenever("a peer links to Alice choosing protocol version {int}") { version: Int ->
        val first =
            if (profile == SecurityProfile.Unsecured) {
                record(LinkFrame.PlainHello(version, digest(MESH), FAKE_ID))
            } else {
                handshake(1, ByteArray(EPHEMERAL_BYTES), version)
            }
        scope.connectFake(air, alice).write(first)
        scope.testScheduler.advanceTimeBy(SETTLE_MILLIS)
    }

    then("Alice closes the link with UNSUPPORTED_VERSION and reports that the peer offered version {int}") {
        version: Int,
        ->
        assertEquals(listOf(CloseReason.UNSUPPORTED_VERSION), closes(alice.radio.ends.single()))
        assertEquals(listOf(version), seen.map { (it as DiagnosticEvent.ProtocolVersionRejected).theirVersion })
    }

    then("Alice lists no peers") {
        assertEquals(emptyList(), nodes.single().peers.value)
    }
}

private val PROFILES = mapOf("unsecured" to SecurityProfile.Unsecured, "classical" to SecurityProfile.Classical)
private const val EPHEMERAL_BYTES = 32

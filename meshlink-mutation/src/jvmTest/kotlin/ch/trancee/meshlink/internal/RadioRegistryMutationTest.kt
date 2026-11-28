package ch.trancee.meshlink.internal

import io.github.anschnapp.mutflow.MutFlow
import io.github.anschnapp.mutflow.junit.MutFlowTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertSame

// PROTOTYPE (ticket 67): RadioRegistryTest with only the action wrapped.
@MutFlowTest
class RadioRegistryMutationTest {
    private val dispatcher = StandardTestDispatcher()
    private val port = ApplePlatformPort(FakeCoreBluetooth(), FakeKeychain(), dispatcher, "18.2.0", FakeAppLifecycle()) { _, _, _ -> }
    private val holder = Any()

    @AfterTest
    fun freeThePort() = RadioRegistry.release(port, holder)

    @Test
    fun aClaimOnAHeldRadioFailsAndLeavesItsHolder() =
        runTest {
            RadioRegistry.tryAcquire(port, holder)

            val claimed = MutFlow.underTest { RadioRegistry.tryAcquire(port, Any()) }

            assertFalse(claimed)
            assertSame(holder, RadioRegistry.holder(port).first())
        }

    @Test
    fun aReleaseByANodeThatDoesNotHoldTheRadioLeavesItsHolder() =
        runTest {
            RadioRegistry.tryAcquire(port, holder)

            MutFlow.underTest { RadioRegistry.release(port, Any()) }

            assertSame(holder, RadioRegistry.holder(port).first())
        }
}

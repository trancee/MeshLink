package ch.trancee.meshlink.internal

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame

class RadioRegistryTest {
    private val dispatcher = StandardTestDispatcher()
    private val lifecycle = FakeAppLifecycle()
    private val bluetooth = FakeCoreBluetooth()
    private val radio = AppleRadio(bluetooth) {}
    private val port = ApplePlatformPort(radio, FakeKeychain(), dispatcher, "18.2.0", lifecycle) { _, _, _ -> }
    private val holder = Any()

    @AfterTest
    fun freeThePort() = RadioRegistry.release(port, holder)

    @Test
    fun aClaimOnAHeldRadioFailsAndLeavesItsHolder() =
        runTest {
            // Arrange
            RadioRegistry.tryAcquire(port, holder)

            // Act
            val claimed = RadioRegistry.tryAcquire(port, Any())

            // Assert
            assertFalse(claimed)
            assertSame(holder, RadioRegistry.holder(port).first())
        }

    @Test
    fun aReleaseByANodeThatDoesNotHoldTheRadioLeavesItsHolder() =
        runTest {
            // Arrange
            RadioRegistry.tryAcquire(port, holder)

            // Act
            RadioRegistry.release(port, Any())

            // Assert
            assertSame(holder, RadioRegistry.holder(port).first())
        }

    @Test
    fun aReleaseByTheHolderFreesTheRadio() =
        runTest {
            // Arrange
            RadioRegistry.tryAcquire(port, holder)

            // Act
            RadioRegistry.release(port, holder)

            // Assert
            assertNull(RadioRegistry.holder(port).first())
        }
}

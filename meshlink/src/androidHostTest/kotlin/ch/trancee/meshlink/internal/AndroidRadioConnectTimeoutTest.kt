package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The Android central's own bound on a connection attempt the stack never answers (ticket 125). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [26, 37],
    shadows = [
        ShadowMeshAdvertiser::class,
        ShadowMeshManager::class,
        ShadowMeshGattServer::class,
        ShadowMeshDevice::class,
        ShadowMeshGatt::class,
    ],
)
class AndroidRadioConnectTimeoutTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(60)

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter = manager.adapter
    private val peer = AndroidPeer(adapter.getRemoteDevice("00:11:22:33:44:55"))

    @Before
    fun arrangeAPeripheralThatNeverAnswers() {
        resetRadioShadows()
        ShadowMeshDevice.discoverable += MeshGatt.service()
        ShadowMeshDevice.connectOnRequest = false
    }

    @Test
    fun aConnectionTheStackNeverAnswersFailsTransientlyAfterTheTimeoutAndClosesTheClient() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            val events = collect(radio)
            val result = async { radio.connect(peer) }
            advanceTimeBy(CONNECT_TIMEOUT_MILLIS - 1)
            runCurrent()
            assertFalse(result.isCompleted)

            // Act
            advanceTimeBy(1)
            runCurrent()

            // Assert
            assertTrue(result.isCompleted)
            val failed = assertIs<RadioResult.Failed>(result.await())
            assertEquals(RadioFailure.TRANSIENT to null, failed.reason to failed.platformCode)
            assertTrue(Shadow.extract<ShadowMeshGatt>(ShadowMeshDevice.gatts.last()).isClosed)
            assertTrue(events.isEmpty())
        }
}

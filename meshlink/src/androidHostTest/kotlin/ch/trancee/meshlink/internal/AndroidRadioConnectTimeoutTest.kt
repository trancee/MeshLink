package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The Android central's own bounds on a connection attempt the stack never answers (ticket 125): the
 * timeout, and abandoning the attempt once its peer is heard advertising again (D-78); and on the
 * MTU exchange and service discovery after it (D-80), which Android 8 bounds more tightly (D-87).
 */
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
    fun aConnectionTheStackNeverAnswersToASilentPeerFailsAsUnreachableAfterTheTimeoutAndClosesTheClient() =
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
            assertEquals(RadioFailure.PEER_UNREACHABLE to null, failed.reason to failed.platformCode)
            assertTrue(Shadow.extract<ShadowMeshGatt>(ShadowMeshDevice.gatts.last()).isClosed)
            assertTrue(events.isEmpty())
        }

    @Test
    fun aConnectionStillPendingWhenItsPeerIsHeardAfterTheGraceIsAbandonedAsTransient() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            collect(radio)
            radio.startScanning()
            val result = async { radio.connect(peer) }
            advanceTimeBy(CONNECT_HEARD_GRACE_MILLIS)
            runCurrent()

            // Act
            heard(peer)
            runCurrent()

            // Assert
            assertTrue(result.isCompleted)
            assertEquals(RadioFailure.TRANSIENT, assertIs<RadioResult.Failed>(result.await()).reason)
            assertTrue(Shadow.extract<ShadowMeshGatt>(ShadowMeshDevice.gatts.last()).isClosed)
        }

    @Test
    fun aConnectionStaysPendingWhenItsPeerIsHeardWithinTheGraceOrAnotherPeerAfterIt() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            collect(radio)
            radio.startScanning()
            val result = async { radio.connect(peer) }
            advanceTimeBy(CONNECT_HEARD_GRACE_MILLIS - 1)
            runCurrent()
            heard(peer)
            runCurrent()

            // Act
            advanceTimeBy(1)
            runCurrent()
            heard(AndroidPeer(adapter.getRemoteDevice("66:77:88:99:00:11")))
            runCurrent()

            // Assert
            assertFalse(result.isCompleted)
            result.cancel()
        }

    @Test
    @Config(sdk = [37])
    fun aConnectedLinkWhoseMtuExchangeIsNeverAnsweredFailsAsTransientAfterTheNegotiationTimeout() =
        runTest {
            // Arrange
            ShadowMeshDevice.connectOnRequest = true
            ShadowMeshGatt.answerMtu = false
            val result = connectAndWaitJustShortOf(NEGOTIATE_TIMEOUT_MILLIS)

            // Act
            advanceTimeBy(1)
            runCurrent()

            // Assert
            assertNegotiationTimedOut(result)
        }

    @Test
    @Config(sdk = [37])
    fun aConnectedLinkWhoseServiceDiscoveryIsNeverAnsweredFailsAsTransientAfterTheNegotiationTimeout() =
        runTest {
            // Arrange
            ShadowMeshDevice.connectOnRequest = true
            ShadowMeshGatt.answerDiscovery = false
            val result = connectAndWaitJustShortOf(NEGOTIATE_TIMEOUT_MILLIS)

            // Act
            advanceTimeBy(1)
            runCurrent()

            // Assert
            assertNegotiationTimedOut(result)
        }

    @Test
    @Config(sdk = [26])
    fun anAndroid8LinkWhoseMtuExchangeIsNeverAnsweredFailsAsTransientAfterTheLegacyNegotiationTimeout() =
        runTest {
            // Arrange
            ShadowMeshDevice.connectOnRequest = true
            ShadowMeshGatt.answerMtu = false
            val result = connectAndWaitJustShortOf(LEGACY_NEGOTIATE_ANSWER_TIMEOUT_MILLIS)

            // Act
            advanceTimeBy(1)
            runCurrent()

            // Assert
            assertNegotiationTimedOut(result)
        }

    @Test
    @Config(sdk = [26])
    fun anAndroid8LinkWhoseServiceDiscoveryIsNeverAnsweredFailsAsTransientAfterTheLegacyNegotiationTimeout() =
        runTest {
            // Arrange
            ShadowMeshDevice.connectOnRequest = true
            ShadowMeshGatt.answerDiscovery = false
            val result = connectAndWaitJustShortOf(LEGACY_NEGOTIATE_ANSWER_TIMEOUT_MILLIS)

            // Act
            advanceTimeBy(1)
            runCurrent()

            // Assert
            assertNegotiationTimedOut(result)
        }

    private fun TestScope.connectAndWaitJustShortOf(timeoutMillis: Long) =
        async { AndroidRadio(context, manager, adapter, backgroundScope).connect(peer) }.also { result ->
            advanceTimeBy(timeoutMillis - 1)
            runCurrent()
            assertFalse(result.isCompleted)
        }

    private suspend fun assertNegotiationTimedOut(result: Deferred<RadioResult<CentralLink>>) {
        assertTrue(result.isCompleted)
        val failed = assertIs<RadioResult.Failed>(result.await())
        assertEquals(RadioFailure.TRANSIENT to null, failed.reason to failed.platformCode)
        assertTrue(Shadow.extract<ShadowMeshGatt>(ShadowMeshDevice.gatts.last()).isClosed)
    }

    /** The scanner hears [heard] advertising MESH with a payload. */
    private fun heard(heard: AndroidPeer) {
        val callback = shadowOf(adapter.bluetoothLeScanner).scanCallbacks.single()
        val record = advertisement(ByteArray(RadioPort.ADVERTISEMENT_LENGTH) { 1 })
        val result = ScanResult(heard.device, 1, BluetoothDevice.PHY_LE_1M, 0, 0xFF, 127, -60, 0, record, 0L)
        callback.onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES, result)
    }
}

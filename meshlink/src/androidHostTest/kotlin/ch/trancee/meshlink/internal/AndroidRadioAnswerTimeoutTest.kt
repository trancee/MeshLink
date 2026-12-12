package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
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
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** An open Android link whose GATT request the stack never answers closes after the answer timeout (D-81). */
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
class AndroidRadioAnswerTimeoutTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(60)

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter = manager.adapter
    private val central = adapter.getRemoteDevice("00:11:22:33:44:55")
    private val other = adapter.getRemoteDevice("66:77:88:99:00:11")
    private val cccd = MeshGatt.service().getCharacteristic(MeshGatt.TO_CENTRAL).getDescriptor(MeshGatt.CCCD)

    @Before
    fun arrangeAPeripheral() {
        resetRadioShadows()
        ShadowMeshDevice.discoverable += MeshGatt.service()
    }

    @Test
    @Config(sdk = [37])
    fun aWriteTheStackNeverAnswersClosesTheLinkAsATransientLossAfterTheAnswerTimeout() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            val events = collect(radio)
            val link = assertIs<RadioResult.Ok<CentralLink>>(radio.connect(AndroidPeer(central))).value
            ShadowMeshGatt.writeStatuses += null
            val result = async { link.write(byteArrayOf(1)) }
            advanceTimeBy(GattExchange.ANSWER_TIMEOUT_MILLIS - 1)
            runCurrent()
            assertFalse(result.isCompleted)

            // Act
            advanceTimeBy(1)
            runCurrent()

            // Assert
            assertTrue(result.isCompleted)
            assertEquals(RadioFailure.LINK_CLOSED, assertIs<RadioResult.Failed>(result.await()).reason)
            assertTrue(Shadow.extract<ShadowMeshGatt>(ShadowMeshDevice.gatts.last()).isClosed)
            assertTrue(assertIs<RadioEvent.Disconnected>(events.single()).transient)
            assertEquals(LinkTermination.TRANSIENT, assertIs<TerminatingCentralLink>(link).awaitTermination())
        }

    @Test
    @Config(sdk = [26])
    fun aWriteAnAndroid8StackNeverAnswersClosesTheLinkAfterTheLegacyWriteTimeout() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            val events = collect(radio)
            val link = assertIs<RadioResult.Ok<CentralLink>>(radio.connect(AndroidPeer(central))).value
            ShadowMeshGatt.writeStatuses += null
            val result = async { link.write(byteArrayOf(1)) }
            advanceTimeBy(GattExchange.LEGACY_WRITE_ANSWER_TIMEOUT_MILLIS - 1)
            runCurrent()
            assertFalse(result.isCompleted)

            // Act
            advanceTimeBy(1)
            runCurrent()

            // Assert
            assertTrue(result.isCompleted)
            assertEquals(RadioFailure.LINK_CLOSED, assertIs<RadioResult.Failed>(result.await()).reason)
            assertTrue(assertIs<RadioEvent.Disconnected>(events.single()).transient)
        }

    @Test
    fun aNotificationTheStackNeverAnswersClosesItsLinkAfterTheAnswerTimeoutAndFreesTheOtherCentrals() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            val events = collect(radio)
            radio.serveCapability(ByteArray(RECORD_SIZE))
            val link = subscribe(central, events)
            val otherLink = subscribe(other, events)
            val stalled = async { link.write(byteArrayOf(1)) }
            val waiting = async { otherLink.write(byteArrayOf(2)) }
            advanceTimeBy(GattExchange.ANSWER_TIMEOUT_MILLIS - 1)
            runCurrent()
            assertFalse(stalled.isCompleted)

            // Act
            advanceTimeBy(1)
            runCurrent()
            callback().onNotificationSent(other, BluetoothGatt.GATT_SUCCESS)

            // Assert
            assertEquals(RadioFailure.LINK_CLOSED, assertIs<RadioResult.Failed>(stalled.await()).reason)
            assertTrue(serverShadow().isConnectionCancelled(central))
            assertSame(link, assertIs<RadioEvent.Disconnected>(events.last()).link)
            assertIs<RadioResult.Ok<Unit>>(waiting.await())
        }

    private fun serverShadow(): ShadowMeshGattServer = Shadow.extract(ShadowMeshManager.servers.last())

    private fun callback(): BluetoothGattServerCallback = serverShadow().gattServerCallback

    /** The link [device] opens by enabling notifications on the peripheral's stream. */
    private fun TestScope.subscribe(
        device: BluetoothDevice,
        events: List<RadioEvent>,
    ): RadioLink {
        callback().onDescriptorWriteRequest(device, REQUEST, cccd, false, true, 0, ENABLE)
        runCurrent()
        return assertIs<RadioEvent.Connected>(events.last()).link
    }

    private companion object {
        const val RECORD_SIZE = 12
        const val REQUEST = 7
        val ENABLE: ByteArray = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
    }
}

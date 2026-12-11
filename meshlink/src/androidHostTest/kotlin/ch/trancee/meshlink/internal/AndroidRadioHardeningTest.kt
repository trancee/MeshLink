package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [26, 37],
    shadows = [
        ShadowMeshAdapter::class,
        ShadowMeshAdvertiser::class,
        ShadowMeshManager::class,
        ShadowMeshGattServer::class,
        ShadowMeshDevice::class,
        ShadowMeshGatt::class,
    ],
)
class AndroidRadioHardeningTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(60)

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter = manager.adapter
    private val central: BluetoothDevice = adapter.getRemoteDevice("00:11:22:33:44:55")
    private val capability = MeshGatt.service().getCharacteristic(MeshGatt.CAPABILITY)
    private val record = ByteArray(RECORD_SIZE) { (it + 1).toByte() }

    @Before
    fun clearShadows() = resetRadioShadows()

    @Test
    fun failedServiceAddClosesTheServerSoTheNextServeReopensIt() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            val events = mutableListOf<RadioEvent>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { radio.events.collect { events += it } }
            radio.serveCapability(record)
            val callback = serverCallback()

            // Act: async service-add failure closes the broken server, then a retry serves again.
            callback.onServiceAdded(BluetoothGatt.GATT_FAILURE, MeshGatt.service())
            radio.serveCapability(record)
            runCurrent()

            // Assert
            assertEquals(2, ShadowMeshManager.servers.size)
            assertIs<RadioEvent.ServeFailed>(events.single())
        }

    @Test
    fun negativeReadOffsetAndExecuteWriteBothReceiveResponses() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            radio.serveCapability(record)
            val callback = serverCallback()

            // Act
            callback.onCharacteristicReadRequest(central, 1, -1, capability)
            callback.onExecuteWrite(central, 2, true)

            // Assert
            val sent = Shadow.extract<ShadowMeshGattServer>(ShadowMeshManager.servers.last()).sent
            assertEquals(listOf(BluetoothGatt.GATT_INVALID_OFFSET, BluetoothGatt.GATT_SUCCESS), sent.map { it.status })
        }

    @Test
    fun ignoringBluetoothOffCatchesSecurityException() {
        // Act & Assert
        assertFalse(ignoringBluetoothOff { throw SecurityException("permission revoked") })
    }

    @Test
    fun gattExchangeStopsBusyRetriesWhenAbandoned() =
        runTest {
            // Arrange
            val exchange = GattExchange {}
            var attempts = 0
            val owner = Any()

            // Act: abandon during the first busy backoff.
            val pending =
                launch {
                    val answer =
                        exchange.request(GattOperation.NOTIFY, owner = owner) {
                            attempts++
                            GattExchange.BUSY
                        }
                    assertNull(answer)
                }
            runCurrent()
            exchange.abandon(owner)
            advanceTimeBy(RETRY_WAIT_MILLIS)
            pending.join()

            // Assert: stopped after the first retry rather than running all 100.
            assertTrue(attempts <= 2)
        }

    @Test
    fun gattExchangeStopsBusyRetriesWhenClosed() =
        runTest {
            // Arrange
            val exchange = GattExchange {}
            var attempts = 0

            // Act
            val pending =
                launch {
                    val answer =
                        exchange.request(GattOperation.WRITE) {
                            attempts++
                            GattExchange.BUSY
                        }
                    assertNull(answer)
                }
            runCurrent()
            exchange.close()
            advanceTimeBy(RETRY_WAIT_MILLIS)
            pending.join()

            // Assert
            assertTrue(attempts <= 2)
        }

    @Test
    fun disconnectRightAfterDiscoveryFailsOpenInsteadOfReturningADeadLink() =
        runTest {
            // Arrange
            ShadowMeshDevice.discoverable += MeshGatt.service()
            ShadowMeshGatt.answerDiscovery = false
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            val opening = async { radio.connect(AndroidPeer(central)) }
            runCurrent()
            val gatt = ShadowMeshDevice.gatts.last()
            val callback = Shadow.extract<ShadowMeshGatt>(gatt).gattCallback

            // Act: disconnect immediately after onServicesDiscovered before open() resumes.
            callback.onServicesDiscovered(gatt, BluetoothGatt.GATT_SUCCESS)
            callback.onConnectionStateChange(gatt, BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_DISCONNECTED)
            val result = opening.await()

            // Assert
            assertEquals(RadioFailure.LINK_CLOSED, assertIs<RadioResult.Failed>(result).reason)
        }

    private fun serverCallback(): BluetoothGattServerCallback =
        Shadow.extract<ShadowMeshGattServer>(ShadowMeshManager.servers.last()).gattServerCallback

    private companion object {
        const val RECORD_SIZE = 12
        const val RETRY_WAIT_MILLIS = 50L
    }
}

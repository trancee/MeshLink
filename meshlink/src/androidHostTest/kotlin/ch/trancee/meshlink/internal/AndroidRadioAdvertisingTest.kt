package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertisingSetCallback
import android.bluetooth.le.AdvertisingSetParameters
import android.content.Context
import android.os.ParcelUuid
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Android radio's advertising set: its parameters, data, restarts and failures (ADR 0010 decision 1). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [26, 37],
    shadows = [
        ShadowMeshAdvertiser::class,
        ShadowMeshScanner::class,
        ShadowMeshManager::class,
        ShadowMeshGattServer::class,
        ShadowMeshDevice::class,
        ShadowMeshGatt::class,
    ],
)
class AndroidRadioAdvertisingTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(60)

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter = manager.adapter
    private val payload = ByteArray(RadioPort.ADVERTISEMENT_LENGTH) { (it + 1).toByte() }

    @Before
    fun clearShadows() = resetRadioShadows()

    @Test
    fun advertisesThePayloadAsALegacyConnectableSetOn1M() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)

            // Act
            val result = radio.startAdvertising(payload)

            // Assert
            assertIs<RadioResult.Ok<Unit>>(result)
            val started = ShadowMeshAdvertiser.started.single()
            assertTrue(started.parameters.isLegacy)
            assertTrue(started.parameters.isConnectable)
            assertTrue(started.parameters.isScannable)
            assertEquals(BluetoothDevice.PHY_LE_1M, started.parameters.primaryPhy)
            assertEquals(BluetoothDevice.PHY_LE_1M, started.parameters.secondaryPhy)
            val payloadUuid = ParcelUuid(MeshGatt.uuidOf(payload))
            assertEquals(listOf(MeshGatt.MESH_PARCEL, payloadUuid), started.data.serviceUuids)
            assertEquals(false, started.data.includeDeviceName)
            assertEquals(false, started.data.includeTxPowerLevel)
            assertNull(started.scanResponse)
        }

    @Test
    fun advertisesAtHighTransmitPowerSoIPhoneCentralsHearItAsFarAsItHearsThem() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)

            // Act
            radio.startAdvertising(payload)

            // Assert
            val started = ShadowMeshAdvertiser.started.single()
            assertEquals(AdvertisingSetParameters.TX_POWER_HIGH, started.parameters.txPowerLevel)
        }

    @Test
    fun advertisingAgainStopsTheEarlierSetFirst() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            radio.startAdvertising(payload)

            // Act
            radio.startAdvertising(payload.reversedArray())

            // Assert
            assertEquals(2, ShadowMeshAdvertiser.started.size)
            assertEquals(listOf(ShadowMeshAdvertiser.started.first().callback), ShadowMeshAdvertiser.stopped)
        }

    @Test
    fun stoppingAdvertisingStopsTheSetOnce() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            radio.startAdvertising(payload)

            // Act
            radio.stopAdvertising()
            radio.stopAdvertising()

            // Assert
            assertEquals(listOf(ShadowMeshAdvertiser.started.single().callback), ShadowMeshAdvertiser.stopped)
        }

    @Test
    fun aPayloadThatIsNot16BytesIsRefused() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)

            // Act
            val result = radio.startAdvertising(ByteArray(RadioPort.ADVERTISEMENT_LENGTH - 1))

            // Assert
            assertEquals(RadioFailure.INVALID_ARGUMENT, assertIs<RadioResult.Failed>(result).reason)
            assertTrue(ShadowMeshAdvertiser.started.isEmpty())
        }

    @Test
    fun advertisingWithBluetoothOffFails() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            shadowOf(adapter).apply {
                setEnabled(false)
                setBleScanAlwaysAvailable(false)
            }

            // Act
            val result = radio.startAdvertising(payload)

            // Assert
            assertEquals(RadioFailure.RADIO_ERROR, assertIs<RadioResult.Failed>(result).reason)
        }

    @Test
    fun advertisingWhenBluetoothTurnsOffDuringTheStartFails() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            ShadowMeshAdvertiser.adapterOff = true

            // Act
            val result = radio.startAdvertising(payload)
            ShadowMeshAdvertiser.adapterOff = false
            val again = radio.startAdvertising(payload)

            // Assert
            assertEquals(RadioFailure.RADIO_ERROR, assertIs<RadioResult.Failed>(result).reason)
            assertIs<RadioResult.Ok<Unit>>(again)
            assertTrue(ShadowMeshAdvertiser.stopped.isEmpty())
        }

    @Test
    fun onlyAFailedStartOfTheCurrentSetIsReported() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            val events = collect(radio)
            radio.startAdvertising(payload)
            radio.startAdvertising(payload)
            val (stale, current) = ShadowMeshAdvertiser.started.map { it.callback }

            // Act
            stale.onAdvertisingSetStarted(null, 0, AdvertisingSetCallback.ADVERTISE_FAILED_INTERNAL_ERROR)
            current.onAdvertisingSetStarted(null, 0, AdvertisingSetCallback.ADVERTISE_SUCCESS)
            current.onAdvertisingSetStarted(null, 0, AdvertisingSetCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS)

            // Assert
            val failed = assertIs<RadioEvent.AdvertisingFailed>(events.single())
            val expected = RadioFailure.RADIO_ERROR to AdvertisingSetCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS
            assertEquals(expected, failed.reason to failed.platformCode)
        }
}

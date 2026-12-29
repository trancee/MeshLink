package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** An Android GATT client's operation and close behavior, before and after it opens. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 37], shadows = [ShadowMeshManager::class, ShadowMeshDevice::class, ShadowMeshGatt::class])
class GattCentralLinkTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(60)

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val device = context.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(ADDRESS)
    private val link = GattCentralLink(context, device, false, emptyFlow(), CocChannels(device, Dispatchers.IO, OpenChannels())) {}

    @Before
    fun resetShadows() = resetRadioShadows()

    @Test
    fun aLinkThatNeverOpenedCanNeitherReadNorWrite() =
        runTest {
            // Act
            val read = link.readCapability()
            val write = link.write(byteArrayOf(1))

            // Assert
            assertEquals(RadioFailure.RADIO_ERROR, assertIs<RadioResult.Failed>(read).reason)
            assertEquals(RadioFailure.LINK_CLOSED, assertIs<RadioResult.Failed>(write).reason)
        }

    @Test
    fun readingTheRssiOfALinkThatNeverOpenedFails() =
        runTest {
            // Act
            val result = link.readRssi()

            // Assert
            assertEquals(RadioFailure.RADIO_ERROR, assertIs<RadioResult.Failed>(result).reason)
        }

    @Test
    fun aTransientStackLossReachesTheOwnerWhenTheDisconnectObservationIsDropped() =
        runTest {
            val events = RadioEvents()
            val peer = AndroidPeer(device)
            val link =
                GattCentralLink(context, device, false, emptyFlow(), CocChannels(device, Dispatchers.IO, OpenChannels()), events::emit)
            ShadowMeshDevice.discoverable += MeshGatt.service()
            assertIs<RadioResult.Ok<CentralLink>>(link.open())
            val gatt = ShadowMeshDevice.gatts.single()
            val shadow = Shadow.extract<ShadowMeshGatt>(gatt)
            repeat(RadioEvents.CAPACITY) { events.emit(RadioEvent.Sighted(Sighting(null, peer, -60))) }

            shadow.gattCallback.onConnectionStateChange(gatt, GATT_ERROR, BluetoothProfile.STATE_DISCONNECTED)

            assertEquals(LinkTermination.TRANSIENT, withTimeout(1.seconds) { link.awaitTermination() })
            assertEquals(GATT_ERROR, link.platformCode)
            assertTrue(shadow.isClosed)
            assertEquals(1, assertIs<RadioEvent.Dropped>(events.events.first()).count)
        }

    private companion object {
        const val ADDRESS = "00:11:22:33:44:55"
        const val GATT_ERROR = 133
    }
}

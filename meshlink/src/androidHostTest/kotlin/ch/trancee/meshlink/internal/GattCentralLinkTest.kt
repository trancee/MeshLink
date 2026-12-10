package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** A [GattCentralLink] before [GattCentralLink.open]: it holds no client, so every request fails. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 37], shadows = [ShadowMeshManager::class, ShadowMeshDevice::class, ShadowMeshGatt::class])
class GattCentralLinkTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(60)

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val device = context.getSystemService(BluetoothManager::class.java).adapter.getRemoteDevice(ADDRESS)
    private val link = GattCentralLink(context, device, false, Dispatchers.IO, emptyFlow()) {}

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

    private companion object {
        const val ADDRESS = "00:11:22:33:44:55"
    }
}

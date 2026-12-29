package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The open channels and listening servers the Android radio counts for the lab (ticket 137). */
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [37],
    shadows = [
        ShadowMeshAdapter::class,
        ShadowMeshAdvertiser::class,
        ShadowMeshManager::class,
        ShadowMeshGattServer::class,
        ShadowMeshDevice::class,
        ShadowMeshGatt::class,
        ShadowMeshSocket::class,
        ShadowMeshServerSocket::class,
    ],
)
class AndroidRadioChannelCountTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(60)

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter = manager.adapter
    private val device = adapter.getRemoteDevice("00:11:22:33:44:55")

    @Before
    fun arrangeAPeripheral() {
        resetRadioShadows()
        ShadowMeshDevice.discoverable += MeshGatt.service()
        ShadowMeshGatt.record = ByteArray(1)
    }

    @After
    fun endWaitingAccepts() = resetRadioShadows()

    @Test
    fun aListeningServerCountsAsPublishedUntilListeningStops() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            radio.listenForChannels()
            val published = radio.channels

            // Act
            radio.stopListening()

            // Assert
            assertEquals(RadioChannels(open = 0, published = 1), published)
            assertEquals(RadioChannels(open = 0, published = 0), radio.channels)
        }

    @Test
    fun anAcceptedChannelCountsAsOpenUntilItCloses() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            radio.listenForChannels()
            ShadowMeshServerSocket.servers.last().connect(device)
            val channel = assertIs<RadioEvent.ChannelOpened>(eventually { radio.events.first() }).channel
            val open = radio.channels.open

            // Act
            channel.disconnect()

            // Assert
            assertEquals(1, open)
            assertEquals(0, radio.channels.open)
        }

    @Test
    fun aChannelOpenedOnALinkCountsAsOpenUntilTheLinkCloses() =
        runTest {
            // Arrange
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            val link = assertIs<RadioResult.Ok<CentralLink>>(radio.connect(AndroidPeer(device))).value
            assertIs<RadioResult.Ok<RadioStream>>(link.openChannel(PSM))
            val open = radio.channels.open

            // Act
            link.disconnect()

            // Assert
            assertEquals(1, open)
            assertEquals(0, radio.channels.open)
        }

    /** Runs [block] in real time, as the socket threads it waits for do. */
    private suspend fun <T> eventually(block: suspend CoroutineScope.() -> T): T =
        withContext(Dispatchers.Default) { withTimeout(WAIT_MILLIS) { block() } }

    private companion object {
        const val PSM = 0x0081
        const val WAIT_MILLIS = 5_000L
    }
}

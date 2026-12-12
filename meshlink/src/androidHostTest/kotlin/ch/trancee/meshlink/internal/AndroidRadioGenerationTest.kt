package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [26, 37],
    shadows = [
        ShadowMeshAdapter::class,
        ShadowMeshManager::class,
        ShadowMeshGattServer::class,
        ShadowMeshSocket::class,
        ShadowMeshServerSocket::class,
    ],
)
class AndroidRadioGenerationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter = manager.adapter
    private val central = adapter.getRemoteDevice("00:11:22:33:44:55")
    private val record = byteArrayOf(42)
    private val service = MeshGatt.service()
    private val capability = service.getCharacteristic(MeshGatt.CAPABILITY)
    private val cccd = service.getCharacteristic(MeshGatt.TO_CENTRAL).getDescriptor(MeshGatt.CCCD)

    @Before
    @After
    fun reset() = resetRadioShadows()

    @Test
    fun aRetiredGattCallbackCannotActOnTheReplacement() =
        runTest {
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            val events = collect(radio)
            radio.serveCapability(record)
            val retired = gatt().gattServerCallback
            radio.bluetoothOff()
            radio.serveCapability(record)
            val replacement = gatt()

            retired.onMtuChanged(central, 64)
            retired.onDescriptorWriteRequest(
                central,
                1,
                cccd,
                false,
                true,
                0,
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,
            )
            retired.onServiceAdded(BluetoothGatt.GATT_FAILURE, service)
            replacement.gattServerCallback.onCharacteristicReadRequest(central, 2, 0, capability)

            assertFalse(replacement.isClosed)
            assertEquals(2, replacement.sent.single().requestId)
            assertContentEquals(record, replacement.sent.single().value)
            assertTrue(events.isEmpty())
        }

    @Test
    fun onlyTheReplacementCallbackCanCompleteItsNotification() =
        runTest {
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            val events = collect(radio)
            radio.serveCapability(record)
            val retired = gatt().gattServerCallback
            radio.bluetoothOff()
            radio.serveCapability(record)
            val replacement = gatt().gattServerCallback
            replacement.onDescriptorWriteRequest(
                central,
                1,
                cccd,
                false,
                true,
                0,
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,
            )
            runCurrent()
            val link = assertIs<RadioEvent.Connected>(events.single()).link
            val writing = async { link.write(record) }
            runCurrent()

            retired.onMtuChanged(central, 64)
            retired.onNotificationSent(central, BluetoothGatt.GATT_SUCCESS)
            runCurrent()
            val prematurelyCompleted = writing.isCompleted
            retired.onConnectionStateChange(central, BluetoothGatt.GATT_SUCCESS, BluetoothProfile.STATE_DISCONNECTED)
            replacement.onNotificationSent(central, BluetoothGatt.GATT_SUCCESS)

            assertFalse(prematurelyCompleted)
            assertIs<RadioResult.Ok<Unit>>(writing.await())
            assertEquals(MeshGatt.DEFAULT_ATT_MTU, link.attMtu)
            assertTrue(events.none { it is RadioEvent.Disconnected })
        }

    @Test
    fun aSynchronousServiceFailureClosesTheAttemptWithoutRetrying() =
        runTest {
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            val events = collect(radio)
            ShadowMeshGattServer.onAddService = { callback, service ->
                callback.onServiceAdded(BluetoothGatt.GATT_FAILURE, service)
                callback.onCharacteristicReadRequest(central, 1, 0, capability)
            }

            radio.serveCapability(record)
            runCurrent()

            assertTrue(gatt().isClosed)
            assertTrue(gatt().sent.isEmpty())
            assertEquals(BluetoothGatt.GATT_FAILURE, assertIs<RadioEvent.ServeFailed>(events.single()).platformCode)
            ShadowMeshGattServer.onAddService = { _, _ -> }
            radio.serveCapability(record)
            assertEquals(2, ShadowMeshManager.opens)
            assertFalse(gatt().isClosed)
        }

    @Test
    fun aServerRetiredDuringOpenCannotReplaceItsSuccessor() =
        runTest {
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            ShadowMeshManager.onOpen = {
                ShadowMeshManager.onOpen = {}
                radio.bluetoothOff()
                radio.serveCapability(record)
            }

            radio.serveCapability(byteArrayOf(21))

            val (retired, replacement) = ShadowMeshManager.servers.map { Shadow.extract<ShadowMeshGattServer>(it) }
            assertTrue(retired.isClosed)
            assertFalse(replacement.isClosed)
            replacement.gattServerCallback.onCharacteristicReadRequest(central, 2, 0, capability)
            assertContentEquals(record, replacement.sent.single().value)
        }

    @Test
    fun aRefusedOpenThatWasStoppedDoesNotRetryAgainstTheReplacement() =
        runTest {
            val radio = AndroidRadio(context, manager, adapter, this)
            ShadowMeshManager.openFailures = 1
            ShadowMeshManager.onOpen = {
                ShadowMeshManager.onOpen = {}
                radio.bluetoothOff()
                radio.serveCapability(record)
            }

            radio.serveCapability(record)
            advanceUntilIdle()

            assertEquals(2, ShadowMeshManager.opens)
            assertFalse(gatt().isClosed)
        }

    @Test
    fun servingAfterRetriesWereExhaustedStartsAFreshAttempt() =
        runTest {
            val radio = AndroidRadio(context, manager, adapter, this)
            val events = collect(radio)
            ShadowMeshManager.openFailures = Int.MAX_VALUE
            radio.serveCapability(record)
            advanceUntilIdle()
            assertIs<RadioEvent.ServeFailed>(events.single())
            ShadowMeshManager.openFailures = 0

            radio.serveCapability(record)

            assertFalse(gatt().isClosed)
        }

    @Test
    fun anEarlyMtuIsKeptButALinkCannotAttachBeforeOpenReturns() =
        runTest {
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            val events = collect(radio)
            ShadowMeshManager.onOpen = { callback ->
                callback.onMtuChanged(central, 64)
                callback.onDescriptorWriteRequest(
                    central,
                    1,
                    cccd,
                    false,
                    true,
                    0,
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,
                )
            }

            radio.serveCapability(record)

            assertTrue(events.isEmpty())
            assertTrue(gatt().sent.isEmpty())
            gatt().gattServerCallback.onDescriptorWriteRequest(
                central,
                2,
                cccd,
                false,
                true,
                0,
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,
            )
            assertEquals(64, assertIs<RadioEvent.Connected>(events.single()).link.attMtu)
        }

    @Test
    fun aServerRetiredDuringPublicationCannotReplaceItsSuccessor() =
        runTest {
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            ShadowMeshGattServer.onAddService = { callback, service ->
                ShadowMeshGattServer.onAddService = { _, _ -> }
                radio.bluetoothOff()
                radio.serveCapability(record)
                callback.onServiceAdded(BluetoothGatt.GATT_FAILURE, service)
            }

            radio.serveCapability(byteArrayOf(21))

            val (retired, replacement) = ShadowMeshManager.servers.map { Shadow.extract<ShadowMeshGattServer>(it) }
            assertTrue(retired.isClosed)
            assertFalse(replacement.isClosed)
            replacement.gattServerCallback.onCharacteristicReadRequest(central, 2, 0, capability)
            assertContentEquals(record, replacement.sent.single().value)
        }

    @Test
    fun aServiceFailureDoesNotEndTheRunIfItsDisconnectOpensAReplacement() =
        runTest {
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            val events = mutableListOf<RadioEvent>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                radio.events.collect {
                    events += it
                    if (it is RadioEvent.Disconnected) {
                        events.filterIsInstance<RadioEvent.Connected>().forEach { event -> event.link.disconnect() }
                        radio.serveCapability(record)
                    }
                }
            }
            radio.serveCapability(record)
            val retired = gatt().gattServerCallback
            retired.onDescriptorWriteRequest(
                central,
                1,
                cccd,
                false,
                false,
                0,
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,
            )
            val other = adapter.getRemoteDevice("66:77:88:99:00:11")
            retired.onDescriptorWriteRequest(
                other,
                2,
                cccd,
                false,
                false,
                0,
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,
            )

            retired.onServiceAdded(BluetoothGatt.GATT_FAILURE, service)

            assertEquals(2, ShadowMeshManager.opens)
            assertFalse(gatt().isClosed)
            assertEquals(2, events.count { it is RadioEvent.Disconnected })
            assertTrue(events.none { it is RadioEvent.ServeFailed })
        }

    @Test
    fun aSynchronousReopenDuringSubscribeDoesNotAnnounceOrAnswerTheOldLink() =
        runTest {
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            val events = collect(radio)
            radio.serveCapability(record)
            val retired = gatt()
            ShadowMeshGattServer.onConnect = {
                radio.bluetoothOff()
                radio.serveCapability(record)
            }

            retired.gattServerCallback.onDescriptorWriteRequest(
                central,
                1,
                cccd,
                false,
                true,
                0,
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,
            )

            assertTrue(events.isEmpty())
            assertTrue(retired.sent.isEmpty())
            assertTrue(gatt().sent.isEmpty())
        }

    @Test
    @Config(sdk = [37])
    fun cancellingAStoppedListenerLeavesItsAcceptedChannelAndTheReplacementOpen() =
        runTest {
            val scope = CoroutineScope(Job() + StandardTestDispatcher(testScheduler))
            val radio = AndroidRadio(context, manager, adapter, scope)
            try {
                radio.listenForChannels()
                runCurrent()
                val retiring =
                    scope.coroutineContext.job.children
                        .single()
                val first = ShadowMeshServerSocket.servers.single()
                val accepted = Shadow.extract<ShadowMeshSocket>(first.connect(central))
                awaitOpened(radio)

                radio.stopListening()
                val replacement = assertIs<RadioResult.Ok<Int>>(radio.listenForChannels()).value
                retiring.cancel()
                runCurrent()

                assertEquals(1, first.closes)
                assertEquals(0, accepted.closes.get())
                assertEquals(0, ShadowMeshServerSocket.servers.last().closes)
                assertEquals(replacement, assertIs<RadioResult.Ok<Int>>(radio.listenForChannels()).value)
            } finally {
                radio.bluetoothOff()
                scope.cancel()
                runCurrent()
            }
        }

    @Test
    @Config(sdk = [37])
    fun aFailedListenerOnlyClosesChannelsItAccepted() =
        runTest {
            val radio = AndroidRadio(context, manager, adapter, backgroundScope)
            try {
                radio.listenForChannels()
                val first = Shadow.extract<ShadowMeshSocket>(ShadowMeshServerSocket.servers.single().connect(central))
                awaitOpened(radio)
                radio.stopListening()
                radio.listenForChannels()
                val replacement = ShadowMeshServerSocket.servers.last()
                val current = Shadow.extract<ShadowMeshSocket>(replacement.connect(central))
                awaitOpened(radio)

                replacement.fail()
                withContext(Dispatchers.Default) { withTimeout(5_000) { while (current.closes.get() == 0) yield() } }
                val next = radio.listenForChannels()

                assertEquals(1, replacement.closes)
                assertEquals(0, first.closes.get())
                assertEquals(ShadowMeshServerSocket.FIRST_PSM + 2, assertIs<RadioResult.Ok<Int>>(next).value)
            } finally {
                radio.bluetoothOff()
            }
        }

    private suspend fun awaitOpened(radio: AndroidRadio) {
        val opened = withContext(Dispatchers.Default) { withTimeout(5_000) { radio.events.first() } }
        assertIs<RadioEvent.ChannelOpened>(opened)
    }

    private fun gatt(): ShadowMeshGattServer = Shadow.extract(ShadowMeshManager.servers.last())
}

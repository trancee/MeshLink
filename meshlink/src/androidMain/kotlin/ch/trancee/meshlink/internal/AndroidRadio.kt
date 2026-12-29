package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlin.time.TimeSource

/**
 * The Android Bluetooth LE radio (ADR 0010): advertises and scans with [BleAdvertiser] and
 * [BleScanner], serves the MeshLink GATT service with [GattServerHost] and connects to peripherals
 * as a [GattCentralLink]. On Android 10 and later a link may switch to an L2CAP CoC channel:
 * [CocListener] accepts them as peripheral, [CocChannels] opens them as central, and blocking socket
 * calls run on [io]. [time] measures the scan budget. Platform callbacks arrive on binder threads;
 * [events] carries them to the one collector in order.
 */
internal class AndroidRadio(
    context: Context,
    manager: BluetoothManager,
    private val adapter: BluetoothAdapter,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    time: TimeSource.WithComparableMarks = TimeSource.Monotonic,
) : RadioPort,
    CountsChannels {
    private val app = context.applicationContext
    private val inbox = RadioEvents()
    private val advertiser = BleAdvertiser(adapter, inbox::emit)

    /** Every peer the scanner hears, for connection attempts that wait on their peer (D-78). */
    private val heard =
        MutableSharedFlow<PeerHandle>(extraBufferCapacity = HEARD_CAPACITY, onBufferOverflow = DROP_OLDEST)
    private val scanner =
        BleScanner(adapter, scope, time) { event ->
            if (event is RadioEvent.Sighted) heard.tryEmit(event.sighting.peer)
            inbox.emit(event)
        }
    private val server = GattServerHost(app, manager, scope, { supportsLe2MPhy }, inbox::emit)
    private val openChannels = OpenChannels()
    private val listener = CocListener(adapter, scope, io, openChannels, inbox::emit)

    override val channels: RadioChannels
        get() = RadioChannels(openChannels.open, if (listener.listening) 1 else 0)

    // Ticket 31 maps the platform's cap, if any; none until then.
    override val peripheralLinkCap: Int? = null

    /**
     * The adapter's LE 2M PHY support from Android 10. Android 8 and 9 run GATT on 1M only, and a
     * PHY command crashed an Android 8 stack (ADR 0009 decision 9, library rule R6).
     */
    override val supportsLe2MPhy: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && adapter.isLe2MPhySupported

    override val events: Flow<RadioEvent> = inbox.events

    override fun startAdvertising(payload: ByteArray): RadioResult<Unit> = advertiser.start(payload)

    override fun stopAdvertising() = advertiser.stop()

    override fun startScanning(): RadioResult<Unit> = scanner.start()

    override fun stopScanning() = scanner.stop()

    override fun serveCapability(record: ByteArray): RadioResult<Unit> = server.serve(record)

    override suspend fun listenForChannels(): RadioResult<Int> = listener.listen()

    override fun stopListening() = listener.stop()

    override suspend fun connect(peer: PeerHandle): RadioResult<CentralLink> =
        when (peer) {
            is AndroidPeer -> {
                GattCentralLink(
                    app,
                    peer.device,
                    supportsLe2MPhy,
                    heard,
                    CocChannels(peer.device, io, openChannels),
                    inbox::emit,
                ).open()
            }

            else -> {
                RadioResult.Failed(RadioFailure.INVALID_ARGUMENT)
            }
        }

    /**
     * Bluetooth turned off: the server, the channel listener and their links are gone;
     * [serveCapability] and [listenForChannels] open new ones.
     */
    fun bluetoothOff() {
        server.close()
        listener.close()
    }
}

/** Sightings kept for connection attempts that fall behind; older ones are dropped (Q15). */
private const val HEARD_CAPACITY = 16

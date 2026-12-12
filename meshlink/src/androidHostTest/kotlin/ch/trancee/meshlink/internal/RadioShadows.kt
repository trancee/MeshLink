package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertisingSetCallback
import android.bluetooth.le.AdvertisingSetParameters
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.PeriodicAdvertisingParameters
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowBluetoothAdapter
import org.robolectric.shadows.ShadowBluetoothGattServer
import org.robolectric.shadows.ShadowBluetoothLeScanner
import org.robolectric.shadows.ShadowBluetoothManager
import org.robolectric.shadows.ShadowBluetoothServerSocket
import org.robolectric.shadows.ShadowBluetoothSocket
import org.robolectric.util.reflector.Direct
import org.robolectric.util.reflector.ForType
import org.robolectric.util.reflector.Reflector.reflector
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

// Robolectric's own Bluetooth shadows leave out the calls below or answer them with fixed
// results; these record the radio's requests and script the stack's answers. Their state is static,
// so every test resets it with resetRadioShadows and registers the shadows it drives.

/** Clears every radio shadow's recorded calls and scripted answers. */
fun resetRadioShadows() {
    ShadowMeshAdapter.clear()
    ShadowMeshAdvertiser.clear()
    ShadowMeshScanner.clear()
    ShadowMeshManager.clear()
    ShadowMeshGattServer.clear()
    ShadowMeshDevice.clear()
    ShadowMeshGatt.clear()
    ShadowMeshServerSocket.clear()
    ShadowMeshSocket.clear()
}

/**
 * Withholds the advertiser while Bluetooth is on, as a stack without LE advertising may; the
 * platform getter recreates a cleared advertiser, so only a shadow can.
 */
@Implements(BluetoothAdapter::class)
class ShadowMeshAdapter : ShadowBluetoothAdapter() {
    @RealObject private lateinit var adapter: BluetoothAdapter

    @Implementation
    fun getBluetoothLeAdvertiser(): BluetoothLeAdvertiser? =
        if (withoutAdvertiser) null else reflector(AdapterReflector::class.java, adapter).getBluetoothLeAdvertiser()

    @Implementation(minSdk = Build.VERSION_CODES.Q)
    override fun listenUsingInsecureL2capChannel(): BluetoothServerSocket {
        listens.incrementAndGet()
        if (refuseListen) throw IOException("no L2CAP server")
        return super.listenUsingInsecureL2capChannel()
    }

    @ForType(BluetoothAdapter::class)
    private interface AdapterReflector {
        @Direct
        fun getBluetoothLeAdvertiser(): BluetoothLeAdvertiser?
    }

    companion object {
        var withoutAdvertiser = false
        var refuseListen = false

        /** How often the radio asked for an insecure L2CAP CoC server. */
        val listens = AtomicInteger()

        fun clear() {
            withoutAdvertiser = false
            refuseListen = false
            listens.set(0)
        }
    }
}

/** Records advertising sets instead of starting them. */
@Implements(BluetoothLeAdvertiser::class)
class ShadowMeshAdvertiser {
    /** An advertising set the radio asked for. */
    class Started(
        val parameters: AdvertisingSetParameters,
        val data: AdvertiseData,
        val scanResponse: AdvertiseData?,
        val callback: AdvertisingSetCallback,
    )

    @Implementation
    @Suppress("UnusedParameter") // The shadowed signature fixes the parameters.
    fun startAdvertisingSet(
        parameters: AdvertisingSetParameters,
        advertiseData: AdvertiseData,
        scanResponse: AdvertiseData?,
        periodicParameters: PeriodicAdvertisingParameters?,
        periodicData: AdvertiseData?,
        callback: AdvertisingSetCallback,
    ) {
        if (adapterOff) throw IllegalStateException("BT Adapter is not turned ON")
        started += Started(parameters, advertiseData, scanResponse, callback)
    }

    @Implementation
    fun stopAdvertisingSet(callback: AdvertisingSetCallback) {
        stopped += callback
    }

    companion object {
        val started = mutableListOf<Started>()
        val stopped = mutableListOf<AdvertisingSetCallback>()

        /** Throws from `startAdvertisingSet` as the adapter does once Bluetooth is off. */
        var adapterOff = false

        fun clear() {
            started.clear()
            stopped.clear()
            adapterOff = false
        }
    }
}

/**
 * Throws from `startScan` and `stopScan` while [adapterOff], as `BluetoothLeUtils.checkAdapterStateOn`
 * does when Bluetooth turns off between the radio's adapter check and its call.
 */
@Implements(BluetoothLeScanner::class)
class ShadowMeshScanner : ShadowBluetoothLeScanner() {
    @Implementation
    override fun startScan(
        filters: List<ScanFilter>?,
        settings: ScanSettings?,
        callback: ScanCallback,
    ) {
        if (adapterOff) throw IllegalStateException("BT Adapter is not turned ON")
        super.startScan(filters, settings, callback)
    }

    @Implementation
    override fun stopScan(callback: ScanCallback) {
        if (adapterOff) throw IllegalStateException("BT Adapter is not turned ON")
        super.stopScan(callback)
    }

    companion object {
        var adapterOff = false

        fun clear() {
            adapterOff = false
        }
    }
}

/** Fails the first [openFailures] `openGattServer` calls, as a stack that is still starting does. */
@Implements(android.bluetooth.BluetoothManager::class)
class ShadowMeshManager : ShadowBluetoothManager() {
    @Implementation(maxSdk = Build.VERSION_CODES.R)
    override fun openGattServer(
        context: Context,
        callback: BluetoothGattServerCallback,
        transport: Int,
    ): BluetoothGattServer? {
        val server = if (refuse()) null else super.openGattServer(context, callback, transport)
        return record(server, callback)
    }

    @Implementation(minSdk = Build.VERSION_CODES.S)
    override fun openGattServer(
        context: Context,
        callback: BluetoothGattServerCallback,
        transport: Int,
        eattSupport: Boolean,
    ): BluetoothGattServer? {
        val server = if (refuse()) null else super.openGattServer(context, callback, transport, eattSupport)
        return record(server, callback)
    }

    private fun record(
        server: BluetoothGattServer?,
        callback: BluetoothGattServerCallback,
    ): BluetoothGattServer? {
        if (server != null) servers += server
        onOpen(callback)
        return server
    }

    private fun refuse(): Boolean {
        opens++
        return opens <= openFailures
    }

    companion object {
        var openFailures = 0
        var opens = 0
        val servers = mutableListOf<BluetoothGattServer>()
        var onOpen: (BluetoothGattServerCallback) -> Unit = {}

        fun clear() {
            openFailures = 0
            opens = 0
            servers.clear()
            onOpen = {}
        }
    }
}

/** Records notifications and answers them with scripted results and `onNotificationSent` statuses. */
@Implements(BluetoothGattServer::class)
class ShadowMeshGattServer : ShadowBluetoothGattServer() {
    /** Every response this server sent. */
    val sent = mutableListOf<Response>()

    @Implementation
    override fun sendResponse(
        device: BluetoothDevice,
        requestId: Int,
        status: Int,
        offset: Int,
        value: ByteArray?,
    ): Boolean {
        sent += Response(device, requestId, status, offset, value)
        return super.sendResponse(device, requestId, status, offset, value)
    }

    @Implementation(minSdk = Build.VERSION_CODES.TIRAMISU)
    fun notifyCharacteristicChanged(
        device: BluetoothDevice,
        characteristic: BluetoothGattCharacteristic,
        confirm: Boolean,
        value: ByteArray,
    ): Int = notify(device, characteristic, confirm, value)

    @Implementation
    @Suppress("DEPRECATION") // SDK 26-32 notify the value held in the characteristic.
    fun notifyCharacteristicChanged(
        device: BluetoothDevice,
        characteristic: BluetoothGattCharacteristic,
        confirm: Boolean,
    ): Boolean = notify(device, characteristic, confirm, characteristic.value) == GattExchange.STARTED

    @Implementation
    override fun addService(service: BluetoothGattService): Boolean {
        if (addServiceFailures > 0) {
            addServiceFailures--
            return false
        }
        return super.addService(service).also { onAddService(gattServerCallback, service) }
    }

    @Implementation
    fun connect(
        device: BluetoothDevice,
        autoConnect: Boolean,
    ): Boolean {
        connects += device to autoConnect
        onConnect()
        return true
    }

    @Implementation
    fun readPhy(device: BluetoothDevice) {
        phyReads++
        gattServerCallback.onPhyRead(device, phy, phy, BluetoothGatt.GATT_SUCCESS)
    }

    private fun notify(
        device: BluetoothDevice,
        characteristic: BluetoothGattCharacteristic,
        confirm: Boolean,
        value: ByteArray,
    ): Int {
        val result = notifyResults.removeFirstOrNull() ?: GattExchange.STARTED
        if (result == GattExchange.STARTED) {
            notified += Notified(device, characteristic, confirm, value.copyOf())
            sentStatuses.removeFirstOrNull()?.let { gattServerCallback.onNotificationSent(device, it) }
        }
        return result
    }

    /** A response to a central's request. */
    class Response(
        val device: BluetoothDevice,
        val requestId: Int,
        val status: Int,
        val offset: Int,
        val value: ByteArray?,
    )

    /** A notification the radio sent. */
    class Notified(
        val device: BluetoothDevice,
        val characteristic: BluetoothGattCharacteristic,
        val confirm: Boolean,
        val value: ByteArray,
    )

    companion object {
        val notified = mutableListOf<Notified>()

        /** Every device the radio connected through a server, with its `autoConnect` argument. */
        val connects = mutableListOf<Pair<BluetoothDevice, Boolean>>()

        /** The PHY `readPhy` answers with. */
        var phy = BluetoothDevice.PHY_LE_1M

        /** How many times the radio called `readPhy`. */
        var phyReads = 0

        /** How many of the next `addService` calls return false. */
        var addServiceFailures = 0

        /** Runs inline before the platform returns from `addService`. */
        var onAddService: (BluetoothGattServerCallback, BluetoothGattService) -> Unit = { _, _ -> }

        /** Runs inline before the platform returns from the server's `connect`. */
        var onConnect: () -> Unit = {}

        /** The results of the next notify calls; [GattExchange.STARTED] once used up. */
        val notifyResults = ArrayDeque<Int>()

        /** The `onNotificationSent` status for each started notification; none once used up. */
        val sentStatuses = ArrayDeque<Int>()

        fun clear() {
            notified.clear()
            connects.clear()
            phy = BluetoothDevice.PHY_LE_1M
            phyReads = 0
            addServiceFailures = 0
            onAddService = { _, _ -> }
            onConnect = {}
            notifyResults.clear()
            sentStatuses.clear()
        }
    }
}

/**
 * Lets a closed socket end its reads with EOF and abort a blocked write, as closing a platform
 * socket does, and lets a test replace its input stream or fail its writes.
 */
@Implements(BluetoothSocket::class)
class ShadowMeshSocket : ShadowBluetoothSocket() {
    /** Replaces the socket's input stream when set before the first read. */
    @Volatile var input: InputStream? = null

    /** How often the socket was closed. */
    val closes = AtomicInteger()

    @Implementation
    public override fun getInputStream(): InputStream = input ?: super.getInputStream()

    @Implementation
    public override fun connect() {
        if (refuseConnect) throw IOException("connection refused")
        if (blockConnect) blockConnect()
        super.connect()
    }

    @Implementation
    public override fun close() {
        closes.incrementAndGet()
        super.close()
        inputStreamFeeder.close()
        outputStreamSink.close()
    }

    companion object {
        /** Fails every `connect`, as a peer that refuses the PSM does. */
        @Volatile var refuseConnect = false

        /** Holds every `connect` until its socket closes. */
        @Volatile var blockConnect = false

        fun clear() {
            refuseConnect = false
            blockConnect = false
        }
    }
}

/**
 * Assigns each server a distinct PSM, aborts `accept` when the server closes, as the platform does,
 * and lets a test fail a waiting `accept`.
 */
@Implements(BluetoothServerSocket::class)
class ShadowMeshServerSocket : ShadowBluetoothServerSocket() {
    private val psm = nextPsm.getAndIncrement()

    @Volatile private var closed = false

    @Volatile private var failed = false

    @Volatile var closes = 0
        private set

    init {
        servers += this
    }

    @Implementation(minSdk = Build.VERSION_CODES.Q)
    fun getPsm(): Int = psm

    @Implementation
    public override fun accept(timeout: Int): BluetoothSocket {
        while (true) {
            if (closed || failed) throw IOException("accept ended")
            val socket = runCatching { super.accept(POLL_MILLIS) }.getOrNull()
            if (socket != null) return socket.also { onAccepted() }
        }
    }

    @Implementation
    public override fun close() {
        closes++
        closed = true
        super.close()
    }

    /** A central on [device] opens a channel; returns this end's accepted socket. */
    fun connect(device: BluetoothDevice): BluetoothSocket = deviceConnected(device)

    /** Fails the waiting `accept` as a stack fault would, without closing the server. */
    fun fail() {
        failed = true
    }

    companion object {
        const val FIRST_PSM = 0x0080
        private const val POLL_MILLIS = 10
        private val nextPsm = AtomicInteger(FIRST_PSM)

        /** Every server created, in order. */
        val servers = CopyOnWriteArrayList<ShadowMeshServerSocket>()

        /** Runs on the accepting thread after `accept` returns a socket, before the radio sees it. */
        @Volatile var onAccepted: () -> Unit = {}

        /** Ends every waiting `accept` so no test leaves a thread behind. */
        fun clear() {
            servers.forEach { it.failed = true }
            servers.clear()
            nextPsm.set(FIRST_PSM)
            onAccepted = {}
        }
    }
}

/** The platform code a busy GATT request reports: the status on API 33 and later, none on the legacy API. */
internal fun busyCode(): Int? = GattExchange.BUSY.takeIf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU }

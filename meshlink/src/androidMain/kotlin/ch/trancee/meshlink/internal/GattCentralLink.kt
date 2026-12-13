package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/**
 * This node's link to a peripheral, as GATT client (ADR 0010). [open] connects directly over LE,
 * prefers the LE 2M PHY if [le2M] (ADR 0009 decision 3, library rules R5 and R6), asks for an ATT
 * MTU of [MeshGatt.REQUESTED_ATT_MTU] and discovers the MeshLink service;
 * [readCapability] reads the capability record and then subscribes to the peripheral's stream.
 * Writes go without response to [MeshGatt.TO_PERIPHERAL]; notifications on [MeshGatt.TO_CENTRAL]
 * arrive on [incoming]. Every GATT request, and [readRssi]'s `readRemoteRssi`, waits for the
 * previous one's callback ([GattExchange]).
 *
 * A connection attempt still pending when [heard] reports its peer advertising
 * [CONNECT_HEARD_GRACE_MILLIS] or more after it began is abandoned as [RadioFailure.TRANSIENT]: the
 * controller hears the peer but has stopped initiating, and a new attempt connects (D-78). One that
 * gets no callback within [CONNECT_TIMEOUT_MILLIS] fails as [RadioFailure.PEER_UNREACHABLE]: the
 * peer went unheard since the grace, so a retry would wait on a silent address. The stack itself ends
 * an attempt it cannot complete with status 147 after about 30 s, but a vendor stack can drop it
 * without a callback. A connected link that has not exchanged its MTU and discovered the service
 * within [NEGOTIATE_TIMEOUT_MILLIS] fails as [RadioFailure.TRANSIENT] (D-80). A later request whose
 * callback has not come within [GattExchange.ANSWER_TIMEOUT_MILLIS] closes the link as a transient
 * [RadioEvent.Disconnected] (D-81), a write on Android 8 within
 * [GattExchange.LEGACY_WRITE_ANSWER_TIMEOUT_MILLIS] (D-82): Android 8 can lose an open link's
 * callbacks, and the stalled request would otherwise hold every later write and the peer's
 * notification credits. A connect the stack
 * ends with a status worth retrying fails as [RadioFailure.TRANSIENT], and the stack closing the open
 * link with one is a transient [RadioEvent.Disconnected] ([AndroidGatt.losesTransiently]).
 * [openChannel] opens L2CAP CoC channels on [io] through [CocChannels]; they close with the link.
 */
internal class GattCentralLink(
    private val context: Context,
    private val device: BluetoothDevice,
    private val le2M: Boolean,
    io: CoroutineDispatcher,
    private val heard: Flow<PeerHandle>,
    emit: (RadioEvent) -> Unit,
) : CentralStreamLink(AndroidPeer(device), emit) {
    private val exchange = GattExchange(emit)
    private val callback = Callback()
    private val channels = CocChannels(device, io)

    @Volatile private var gatt: BluetoothGatt? = null

    @Volatile private var ready: Ready? = null

    @Volatile private var mtu = MeshGatt.DEFAULT_ATT_MTU

    /** The status the stack closed the link with; success until it does. */
    @Volatile private var lost = BluetoothGatt.GATT_SUCCESS

    override val attMtu: Int get() = mtu

    @Volatile override var phy: RadioPhy? = null
        private set

    /** Connects and discovers the MeshLink service; on failure or cancellation the link is closed. */
    suspend fun open(): RadioResult<CentralLink> {
        val failure =
            try {
                establish()
            } catch (exception: CancellationException) {
                disconnect()
                throw exception
            }
        if (failure != null) disconnect()
        opened = failure == null
        return when {
            failure == null -> RadioResult.Ok(this)
            AndroidGatt.failsTransiently(lost) -> RadioResult.Failed(RadioFailure.TRANSIENT, lost)
            else -> RadioResult.Failed(failure, AndroidGatt.platformCode(lost))
        }
    }

    override suspend fun readCapability(): RadioResult<ByteArray> {
        val record = ready?.readCapability(exchange, ::stall)
        return when {
            record != null -> RadioResult.Ok(record)
            isClosed -> RadioResult.Failed(RadioFailure.LINK_CLOSED)
            else -> RadioResult.Failed(RadioFailure.RADIO_ERROR)
        }
    }

    override suspend fun openChannel(psm: Int): RadioResult<RadioStream> = channels.open(psm)

    override suspend fun readRssi(): RadioResult<Int> {
        val answer =
            ready?.let { ready ->
                exchange.request(GattOperation.RSSI, stalled = ::stall) {
                    GattExchange.legacy(ready.gatt.readRemoteRssi())
                }
            }
        return when {
            answer?.status == BluetoothGatt.GATT_SUCCESS -> RadioResult.Ok(answer.number)
            isClosed -> RadioResult.Failed(RadioFailure.LINK_CLOSED)
            else -> RadioResult.Failed(RadioFailure.RADIO_ERROR)
        }
    }

    override suspend fun send(chunk: ByteArray): Boolean {
        val answer =
            ready?.let { ready ->
                exchange.request(
                    GattOperation.WRITE,
                    stalled = ::stall,
                    answerTimeoutMillis = writeAnswerTimeoutMillis,
                ) {
                    if (isClosed) GattExchange.REFUSED else AndroidGatt.write(ready.gatt, ready.toPeripheral, chunk)
                }
            }
        return answer?.status == BluetoothGatt.GATT_SUCCESS
    }

    /** Android 8 can drop an open link's writes without a callback, so it waits less for one (D-82). */
    private val writeAnswerTimeoutMillis: Long
        get() =
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                GattExchange.LEGACY_WRITE_ANSWER_TIMEOUT_MILLIS
            } else {
                GattExchange.ANSWER_TIMEOUT_MILLIS
            }

    override fun release() {
        gatt?.disconnect()
    }

    override fun closed() {
        gatt?.close()
        exchange.close()
        channels.close()
    }

    /** Closes the link as a transient loss: a request's callback never came (D-81). */
    private fun stall() = disconnect(LinkTermination.TRANSIENT)

    private suspend fun establish(): RadioFailure? {
        val attempt = withTimeoutOrNull(CONNECT_TIMEOUT_MILLIS) { attempt(peer, heard, ::connect) }
        val gatt = gatt.takeIf { attempt == ConnectOutcome.CONNECTED }
        return when {
            attempt == ConnectOutcome.ABANDONED -> RadioFailure.TRANSIENT
            gatt == null -> RadioFailure.PEER_UNREACHABLE
            else -> negotiate(gatt)
        }
    }

    /**
     * Asks for 2M and the largest MTU on the connected [gatt], then discovers the MeshLink service; a
     * negotiation not done within [NEGOTIATE_TIMEOUT_MILLIS] fails as [RadioFailure.TRANSIENT] (D-80), and so on
     * Android 8 does a request unanswered after [LEGACY_NEGOTIATE_ANSWER_TIMEOUT_MILLIS] (D-87).
     */
    private suspend fun negotiate(gatt: BluetoothGatt): RadioFailure? {
        // HCI requests, not ATT: nothing waits for onPhyUpdate, and a refusal keeps the link on 1M. onPhyRead sets
        // phy whenever it comes and onPhyUpdate keeps it current. Without 2M support neither is sent (rule R6).
        if (le2M) {
            gatt.setPreferredPhy(BluetoothDevice.PHY_LE_2M_MASK, BluetoothDevice.PHY_LE_2M_MASK, NO_PREFERRED)
            gatt.readPhy()
        }
        // A refused or failed MTU exchange keeps the default; a closed link fails discovery. Android 8
        // gives up on an unanswered request sooner (D-87).
        var stalled = false
        val onStall = { stalled = true }.takeIf { Build.VERSION.SDK_INT < Build.VERSION_CODES.P }
        val timeout = LEGACY_NEGOTIATE_ANSWER_TIMEOUT_MILLIS
        val discovered =
            withTimeoutOrNull(NEGOTIATE_TIMEOUT_MILLIS) {
                exchange.request(GattOperation.MTU, stalled = onStall, answerTimeoutMillis = timeout) {
                    GattExchange.legacy(gatt.requestMtu(MeshGatt.REQUESTED_ATT_MTU))
                }
                val answer =
                    if (stalled) {
                        null
                    } else {
                        exchange.request(GattOperation.DISCOVER, stalled = onStall, answerTimeoutMillis = timeout) {
                            GattExchange.legacy(gatt.discoverServices())
                        }
                    }
                if (stalled) null else answer ?: GattAnswer(BluetoothGatt.GATT_FAILURE)
            }
        ready = gatt.getService(MeshGatt.SERVICE)?.let { Ready.of(gatt, it) }
        return when {
            discovered == null -> RadioFailure.TRANSIENT
            isClosed || discovered.status != BluetoothGatt.GATT_SUCCESS -> RadioFailure.LINK_CLOSED
            ready == null -> RadioFailure.CAPABILITY_MISSING
            else -> null
        }
    }

    /**
     * Connects; whether the link came up. A callback that closed the link before `connectGatt` returned
     * leaves its client to close here.
     */
    private suspend fun connect(): Boolean =
        exchange.request(GattOperation.CONNECT) {
            val client = AndroidGatt.connect(context, device, callback)
            gatt = client
            when {
                client == null -> GattExchange.REFUSED
                isClosed -> GattExchange.STARTED.also { client.close() }
                else -> GattExchange.STARTED
            }
        } != null

    /** The discovered MeshLink service's attributes on [gatt]. */
    private class Ready(
        val gatt: BluetoothGatt,
        val capability: BluetoothGattCharacteristic,
        val toPeripheral: BluetoothGattCharacteristic,
        val toCentral: BluetoothGattCharacteristic,
        val cccd: BluetoothGattDescriptor,
    ) {
        /**
         * Reads the capability record through [exchange], then subscribes to the stream; null if either
         * fails. A request left unanswered calls [stalled].
         */
        suspend fun readCapability(
            exchange: GattExchange,
            stalled: () -> Unit,
        ): ByteArray? {
            val answer =
                exchange.request(GattOperation.READ, stalled = stalled) {
                    GattExchange.legacy(gatt.readCharacteristic(capability))
                }
            val record = answer?.takeIf { it.status == BluetoothGatt.GATT_SUCCESS }?.bytes
            return record?.takeIf { subscribe(exchange, stalled) }
        }

        private suspend fun subscribe(
            exchange: GattExchange,
            stalled: () -> Unit,
        ): Boolean {
            val local = gatt.setCharacteristicNotification(toCentral, true)
            val enable = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            val write = { AndroidGatt.write(gatt, cccd, enable) }
            val answer =
                if (local) exchange.request(GattOperation.DESCRIPTOR_WRITE, stalled = stalled, start = write) else null
            return answer?.status == BluetoothGatt.GATT_SUCCESS
        }

        companion object {
            /** The attributes of [service], or `null` if one is missing. */
            fun of(
                gatt: BluetoothGatt,
                service: BluetoothGattService,
            ): Ready? {
                val capability = service.getCharacteristic(MeshGatt.CAPABILITY)
                val toPeripheral = service.getCharacteristic(MeshGatt.TO_PERIPHERAL)
                val toCentral = service.getCharacteristic(MeshGatt.TO_CENTRAL)
                val cccd = toCentral?.getDescriptor(MeshGatt.CCCD)
                return if (capability == null || toPeripheral == null || cccd == null) {
                    null
                } else {
                    Ready(gatt, capability, toPeripheral, toCentral, cccd)
                }
            }
        }
    }

    /** Answers [exchange] from the stack's callbacks and feeds notifications to the stream. */
    private inner class Callback : ValueGattCallback() {
        override fun onConnectionStateChange(
            gatt: BluetoothGatt,
            status: Int,
            newState: Int,
        ) {
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                exchange.answer(GattOperation.CONNECT, GattAnswer(status))
            } else {
                lost = status
                val termination =
                    if (AndroidGatt.losesTransiently(status)) LinkTermination.TRANSIENT else LinkTermination.NORMAL
                close(AndroidGatt.platformCode(status), termination)
            }
        }

        override fun onMtuChanged(
            gatt: BluetoothGatt,
            mtu: Int,
            status: Int,
        ) {
            // The stack may change the MTU by itself (Android 14 asks for 517 on connect); only a request awaits it.
            if (status == BluetoothGatt.GATT_SUCCESS) this@GattCentralLink.mtu = mtu
            exchange.answer(GattOperation.MTU, GattAnswer(status, number = mtu))
        }

        override fun onPhyRead(
            gatt: BluetoothGatt,
            txPhy: Int,
            rxPhy: Int,
            status: Int,
        ) {
            phy = AndroidGatt.phy(phy, txPhy, status)
        }

        override fun onPhyUpdate(
            gatt: BluetoothGatt,
            txPhy: Int,
            rxPhy: Int,
            status: Int,
        ) {
            phy = AndroidGatt.phy(phy, txPhy, status)
        }

        override fun onServicesDiscovered(
            gatt: BluetoothGatt,
            status: Int,
        ) {
            exchange.answer(GattOperation.DISCOVER, GattAnswer(status))
        }

        override fun read(
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
            status: Int,
        ) {
            exchange.answer(GattOperation.READ, GattAnswer(status, bytes = value))
        }

        override fun onReadRemoteRssi(
            gatt: BluetoothGatt,
            rssi: Int,
            status: Int,
        ) {
            exchange.answer(GattOperation.RSSI, GattAnswer(status, number = rssi))
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            exchange.answer(GattOperation.WRITE, GattAnswer(status))
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            exchange.answer(GattOperation.DESCRIPTOR_WRITE, GattAnswer(status))
        }

        override fun changed(
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            if (characteristic.uuid == MeshGatt.TO_CENTRAL) receive(value)
        }
    }
}

private const val NO_PREFERRED = BluetoothDevice.PHY_OPTION_NO_PREFERRED

/**
 * How long a connected link may take to exchange its MTU and discover the MeshLink service (D-80),
 * the ATT transaction timeout. Android 8 can report these callbacks under the peer's previous
 * address, which `BluetoothGatt` drops, so the requests would otherwise wait forever on a link the
 * stack keeps open. A HUAWEI P10 lite's MTU exchanges took up to 15 s.
 */
internal const val NEGOTIATE_TIMEOUT_MILLIS: Long = 30_000

/**
 * How long Android 8 waits for the MTU exchange's or service discovery's callback (D-87). Its
 * `GattService` can drop a link it just reported connected from its connection map and then ignore
 * both requests (`configureMTU() - No connection for`), so waiting longer only delays the reconnect.
 * Most P10 lite MTU exchanges answer within 2 s; one slower than this costs a reconnect.
 */
internal const val LEGACY_NEGOTIATE_ANSWER_TIMEOUT_MILLIS: Long = 5_000

private enum class ConnectOutcome { CONNECTED, FAILED, ABANDONED }

/** Runs [connect], unless [heard] reports [peer] advertising after the grace first (D-78). */
private suspend fun attempt(
    peer: PeerHandle,
    heard: Flow<PeerHandle>,
    connect: suspend () -> Boolean,
): ConnectOutcome =
    coroutineScope {
        val connecting = async { connect() }
        val heardAgain =
            async {
                delay(CONNECT_HEARD_GRACE_MILLIS)
                heard.first { it == peer }
            }
        select {
            connecting.onAwait { if (it) ConnectOutcome.CONNECTED else ConnectOutcome.FAILED }
            heardAgain.onAwait { ConnectOutcome.ABANDONED }
        }.also { coroutineContext.cancelChildren() }
    }

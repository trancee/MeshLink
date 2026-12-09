package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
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
 * A connection attempt that gets no callback within [CONNECT_TIMEOUT_MILLIS] fails as
 * [RadioFailure.TRANSIENT]: the stack itself ends one it cannot complete with status 147 after about
 * 30 s, but a vendor stack can drop it without a callback. Other requests have no timeout of their
 * own: the core's handshake timer ends a stalled link. A connect the
 * stack ends with a status worth retrying fails as [RadioFailure.TRANSIENT], and the stack closing
 * the open link with one is a transient [RadioEvent.Disconnected] ([AndroidGatt.losesTransiently]).
 * [openChannel] opens L2CAP CoC channels on [io] through [CocChannels]; they close with the link.
 */
internal class GattCentralLink(
    private val context: Context,
    private val device: BluetoothDevice,
    private val le2M: Boolean,
    io: CoroutineDispatcher,
    private val emit: (RadioEvent) -> Unit,
) : StreamLink(AndroidPeer(device)),
    CentralLink {
    private val exchange = GattExchange(emit)
    private val callback = Callback()
    private val channels = CocChannels(device, io)

    @Volatile private var gatt: BluetoothGatt? = null

    @Volatile private var ready: Ready? = null

    @Volatile private var mtu = MeshGatt.DEFAULT_ATT_MTU

    @Volatile private var opened = false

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
        val record = ready?.readCapability(exchange)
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
                exchange.request(GattOperation.RSSI) { GattExchange.legacy(ready.gatt.readRemoteRssi()) }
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
                exchange.request(GattOperation.WRITE) {
                    if (isClosed) GattExchange.REFUSED else AndroidGatt.write(ready.gatt, ready.toPeripheral, chunk)
                }
            }
        return answer?.status == BluetoothGatt.GATT_SUCCESS
    }

    override fun release() {
        gatt?.disconnect()
    }

    override fun closed() {
        gatt?.close()
        exchange.close()
        channels.close()
        if (opened) emit(RadioEvent.Disconnected(this, AndroidGatt.losesTransiently(lost)))
    }

    private suspend fun establish(): RadioFailure? {
        val connected = withTimeoutOrNull(CONNECT_TIMEOUT_MILLIS) { connect() }
        val gatt = gatt.takeIf { connected == true }
        return when {
            connected == null -> RadioFailure.TRANSIENT
            gatt == null -> RadioFailure.PEER_UNREACHABLE
            else -> negotiate(gatt)
        }
    }

    /** Asks for 2M and the largest MTU on the connected [gatt], then discovers the MeshLink service. */
    private suspend fun negotiate(gatt: BluetoothGatt): RadioFailure? {
        // HCI requests, not ATT: nothing waits for onPhyUpdate, and a refusal keeps the link on 1M. onPhyRead sets
        // phy whenever it comes and onPhyUpdate keeps it current. Without 2M support neither is sent (rule R6).
        if (le2M) {
            gatt.setPreferredPhy(BluetoothDevice.PHY_LE_2M_MASK, BluetoothDevice.PHY_LE_2M_MASK, NO_PREFERRED)
            gatt.readPhy()
        }
        // Asks for the largest MTU; a refused or failed exchange keeps the default, and a closed link fails discovery.
        exchange.request(GattOperation.MTU) { GattExchange.legacy(gatt.requestMtu(MeshGatt.REQUESTED_ATT_MTU)) }
        return discover(gatt)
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

    private suspend fun discover(gatt: BluetoothGatt): RadioFailure? {
        val answer = exchange.request(GattOperation.DISCOVER) { GattExchange.legacy(gatt.discoverServices()) }
        ready = gatt.getService(MeshGatt.SERVICE)?.let { Ready.of(gatt, it) }
        return when {
            answer?.status != BluetoothGatt.GATT_SUCCESS -> RadioFailure.LINK_CLOSED
            ready == null -> RadioFailure.CAPABILITY_MISSING
            else -> null
        }
    }

    /** The discovered MeshLink service's attributes on [gatt]. */
    private class Ready(
        val gatt: BluetoothGatt,
        val capability: BluetoothGattCharacteristic,
        val toPeripheral: BluetoothGattCharacteristic,
        val toCentral: BluetoothGattCharacteristic,
        val cccd: BluetoothGattDescriptor,
    ) {
        /** Reads the capability record through [exchange], then subscribes to the stream; null if either fails. */
        suspend fun readCapability(exchange: GattExchange): ByteArray? {
            val answer =
                exchange.request(GattOperation.READ) { GattExchange.legacy(gatt.readCharacteristic(capability)) }
            val record = answer?.takeIf { it.status == BluetoothGatt.GATT_SUCCESS }?.bytes
            return record?.takeIf { subscribe(exchange) }
        }

        private suspend fun subscribe(exchange: GattExchange): Boolean {
            val local = gatt.setCharacteristicNotification(toCentral, true)
            val enable = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            val write = { AndroidGatt.write(gatt, cccd, enable) }
            val answer = if (local) exchange.request(GattOperation.DESCRIPTOR_WRITE, start = write) else null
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
                close(AndroidGatt.platformCode(status))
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

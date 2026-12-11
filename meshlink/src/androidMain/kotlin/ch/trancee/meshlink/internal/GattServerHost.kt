package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
import android.bluetooth.BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Serves the MeshLink GATT service (spec D-13) as peripheral. A central's link begins when it
 * enables notifications on the peripheral-to-central characteristic, which it does after reading the
 * capability record, and ends when it disables them or disconnects, as on iOS. A CCCD read answers
 * whether the central has a link. Notifications are serialized across the server: each waits for
 * `onNotificationSent` from its own central (library rule R14); one that has not come within
 * [GattExchange.ANSWER_TIMEOUT_MILLIS] closes that central's link and frees the others (D-81). Opening
 * the server retries (rule R13).
 */
internal class GattServerHost(
    private val context: Context,
    private val manager: BluetoothManager,
    private val scope: CoroutineScope,
    private val le2M: () -> Boolean,
    private val emit: (RadioEvent) -> Unit,
) {
    @Volatile private var record = ByteArray(0)

    @Volatile private var served: Served? = null

    private val lock = Any()
    private var opening: Job? = null
    private val links = ConcurrentHashMap<BluetoothDevice, PeripheralLink>()
    private val mtus = ConcurrentHashMap<BluetoothDevice, Int>()
    private val phys = ConcurrentHashMap<BluetoothDevice, RadioPhy>()
    private val callback = Callback()

    /** Serves [record] to every central from now on, opening the server if it is closed. */
    fun serve(record: ByteArray): RadioResult<Unit> {
        if (record.size > RadioPort.CAPABILITY_RECORD_MAX) return RadioResult.Failed(RadioFailure.INVALID_ARGUMENT)
        this.record = record.copyOf()
        synchronized(lock) {
            if (served == null && opening?.isActive != true && !open()) {
                opening = scope.launch { retryOpen() }
            }
        }
        return RadioResult.Ok(Unit)
    }

    /**
     * Closes the server and every link, as when Bluetooth turns off; [serve] opens it again. Holds the lock
     * [serve] and the retries open under, since Bluetooth turning off arrives on the main thread.
     */
    fun close() {
        synchronized(lock) {
            opening?.cancel()
            served?.let {
                it.server.close()
                it.notifications.close()
            }
            served = null
            links.values.forEach { it.close() }
            mtus.clear()
            phys.clear()
        }
    }

    // A server whose service the stack won't start adding is closed, so the next attempt opens a fresh one.
    private fun open(): Boolean {
        val server = manager.openGattServer(context, callback) ?: return false
        val service = MeshGatt.service()
        val added = server.addService(service)
        if (added) served = Served(server, service.getCharacteristic(MeshGatt.TO_CENTRAL), emit) else server.close()
        return added
    }

    private suspend fun retryOpen() {
        val retrying = currentCoroutineContext().job
        val opened =
            OPEN_RETRY_MILLIS.any { wait ->
                delay(wait)
                // Bluetooth turning off cancels the retries, possibly between the wait and the lock.
                synchronized(lock) {
                    retrying.ensureActive()
                    open()
                }
            }
        retrying.ensureActive()
        if (!opened) emit(RadioEvent.ServeFailed(RadioFailure.RADIO_ERROR))
    }

    private fun updatePhy(
        device: BluetoothDevice,
        txPhy: Int,
        status: Int,
    ) {
        val phy = AndroidGatt.phy(phys[device], txPhy, status)
        if (phy == null) phys.remove(device) else phys[device] = phy
    }

    private fun subscribe(device: BluetoothDevice) {
        served?.takeIf { !links.containsKey(device) }?.let { current ->
            val link = PeripheralLink(device, current)
            links[device] = link
            // The stack disconnects a link seconds after its last holder app lets go, such as another app's GATT
            // client (ADR 0009); a direct server connect makes this server a holder until cancelConnection.
            current.server.connect(device, false)
            // Without 2M support a PHY command can abort the stack (rule R6); onPhyUpdate still reports the PHY.
            if (le2M()) current.server.readPhy(device)
            emit(RadioEvent.Connected(link))
        }
    }

    private fun respond(
        device: BluetoothDevice,
        requestId: Int,
        status: Int,
        offset: Int,
        value: ByteArray?,
    ) {
        served?.let { it.server.sendResponse(device, requestId, status, offset, value) }
    }

    /** An open server, its peripheral-to-central characteristic and its notifications in flight. */
    private class Served(
        val server: BluetoothGattServer,
        val toCentral: BluetoothGattCharacteristic,
        emit: (RadioEvent) -> Unit,
    ) {
        val notifications = GattExchange(emit)
    }

    /** One central's link to this peripheral, on the server [served] that was open when it began. */
    private inner class PeripheralLink(
        private val device: BluetoothDevice,
        private val served: Served,
    ) : StreamLink(AndroidPeer(device)) {
        private val toCentral = served.toCentral

        override val attMtu: Int get() = mtus[device] ?: MeshGatt.DEFAULT_ATT_MTU

        override val phy: RadioPhy? get() = phys[device]

        override suspend fun send(chunk: ByteArray): Boolean {
            val answer =
                served.notifications.request(GattOperation.NOTIFY, owner = this, stalled = ::disconnect) {
                    if (isClosed) GattExchange.REFUSED else AndroidGatt.notify(served.server, device, toCentral, chunk)
                }
            return answer?.status == BluetoothGatt.GATT_SUCCESS
        }

        override fun release() {
            served.server.cancelConnection(device)
        }

        override fun closed() {
            served.notifications.abandon(this)
            links.remove(device, this)
            emit(RadioEvent.Disconnected(this))
        }
    }

    private inner class Callback : BluetoothGattServerCallback() {
        override fun onServiceAdded(
            status: Int,
            service: BluetoothGattService,
        ) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                close()
                emit(RadioEvent.ServeFailed(RadioFailure.RADIO_ERROR, status))
            }
        }

        override fun onConnectionStateChange(
            device: BluetoothDevice,
            status: Int,
            newState: Int,
        ) {
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                mtus.remove(device)
                phys.remove(device)
                links[device]?.close(AndroidGatt.platformCode(status))
            }
        }

        override fun onMtuChanged(
            device: BluetoothDevice,
            mtu: Int,
        ) {
            mtus[device] = mtu
        }

        override fun onPhyRead(
            device: BluetoothDevice,
            txPhy: Int,
            rxPhy: Int,
            status: Int,
        ) {
            updatePhy(device, txPhy, status)
        }

        override fun onPhyUpdate(
            device: BluetoothDevice,
            txPhy: Int,
            rxPhy: Int,
            status: Int,
        ) {
            updatePhy(device, txPhy, status)
        }

        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic,
        ) {
            val value = record
            if (characteristic.uuid == MeshGatt.CAPABILITY && offset in 0..value.size) {
                respond(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value.copyOfRange(offset, value.size))
            } else {
                respond(device, requestId, BluetoothGatt.GATT_INVALID_OFFSET, offset, null)
            }
        }

        override fun onExecuteWrite(
            device: BluetoothDevice,
            requestId: Int,
            execute: Boolean,
        ) {
            respond(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?,
        ) {
            if (characteristic.uuid == MeshGatt.TO_PERIPHERAL && value != null) links[device]?.receive(value)
            if (responseNeeded) respond(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
        }

        override fun onDescriptorReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            descriptor: BluetoothGattDescriptor,
        ) {
            if (descriptor.uuid == MeshGatt.CCCD) {
                val value = if (links.containsKey(device)) ENABLE_NOTIFICATION_VALUE else DISABLE_NOTIFICATION_VALUE
                respond(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
            } else {
                respond(device, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, offset, null)
            }
        }

        /** Enabling notifications on the CCCD opens the central's link; disabling them closes it. */
        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?,
        ) {
            if (descriptor.uuid == MeshGatt.CCCD) {
                when {
                    value.contentEquals(ENABLE_NOTIFICATION_VALUE) -> subscribe(device)
                    value.contentEquals(DISABLE_NOTIFICATION_VALUE) -> links[device]?.close()
                }
            }
            if (responseNeeded) respond(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
        }

        override fun onNotificationSent(
            device: BluetoothDevice,
            status: Int,
        ) {
            served?.let { it.notifications.answer(GattOperation.NOTIFY, GattAnswer(status), owner = links[device]) }
        }
    }
}

/** The waits before each retry of `openGattServer`, which returns null while the stack starts. */
private val OPEN_RETRY_MILLIS = listOf(250L, 500L, 1_000L, 2_000L)

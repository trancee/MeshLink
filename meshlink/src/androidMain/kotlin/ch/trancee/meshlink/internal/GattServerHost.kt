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
    private val lock = Any()
    private var opening: Job? = null

    private var generation: ServerGeneration? = null

    private var record = ByteArray(0)

    /** Serves [record] to every central from now on, opening the server if it is closed. */
    fun serve(record: ByteArray): RadioResult<Unit> {
        if (record.size > RadioPort.CAPABILITY_RECORD_MAX) return RadioResult.Failed(RadioFailure.INVALID_ARGUMENT)
        synchronized(lock) {
            this.record = record.copyOf()
            if (generation == null && opening?.isActive != true && !open()) {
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
            opening = null
            generation?.let(::retire)
        }
    }

    // A server whose service the stack won't start adding is closed, so the next attempt opens a fresh one.
    private fun open(): Boolean {
        val attempt = ServerGeneration()
        generation = attempt
        val server = manager.openGattServer(context, attempt.callback)
        return when {
            generation !== attempt -> {
                // A reentrant close may have retired the attempt before the platform returned its handle.
                server?.close()
                true
            }

            server == null -> {
                generation = null
                false
            }

            else -> {
                publish(attempt, server)
            }
        }
    }

    private fun publish(
        attempt: ServerGeneration,
        server: BluetoothGattServer,
    ): Boolean {
        val service = MeshGatt.service()
        attempt.served = Served(server, service.getCharacteristic(MeshGatt.TO_CENTRAL), emit)
        val added = server.addService(service)
        if (generation !== attempt) return true
        attempt.publishing = false
        val failure = attempt.publicationFailure
        return when {
            failure != null -> {
                serviceFailed(attempt, failure)
                true
            }

            !added -> {
                retire(attempt)
                false
            }

            else -> {
                true
            }
        }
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
        synchronized(lock) {
            retrying.ensureActive()
            if (!opened) emit(RadioEvent.ServeFailed(RadioFailure.RADIO_ERROR))
        }
    }

    private fun retire(expected: ServerGeneration) {
        generation = null
        expected.close()
    }

    private fun serviceFailed(
        expected: ServerGeneration,
        status: Int,
    ) {
        retire(expected)
        // A disconnect emitted during retirement can synchronously reopen the host.
        if (generation == null) emit(RadioEvent.ServeFailed(RadioFailure.RADIO_ERROR, status))
    }

    /** An open server, its peripheral-to-central characteristic and its notifications in flight. */
    private class Served(
        val server: BluetoothGattServer,
        val toCentral: BluetoothGattCharacteristic,
        emit: (RadioEvent) -> Unit,
    ) {
        val notifications = GattExchange(emit)
    }

    private inner class ServerGeneration {
        val callback = Callback(this)
        var served: Served? = null
        var publishing = true
        var publicationFailure: Int? = null
        val links = mutableMapOf<BluetoothDevice, PeripheralLink>()
        val mtus = ConcurrentHashMap<BluetoothDevice, Int>()
        val phys = ConcurrentHashMap<BluetoothDevice, RadioPhy>()

        fun close() {
            val retired = served
            served = null
            retired?.let {
                it.server.close()
                it.notifications.close()
            }
            mtus.clear()
            phys.clear()
            val remaining = links.values.iterator()
            while (remaining.hasNext()) {
                val link = remaining.next()
                remaining.remove()
                link.close()
            }
        }

        private fun isServing(): Boolean = generation === this && publicationFailure == null

        inline fun whileServing(action: ServerGeneration.(Served) -> Unit) {
            whileCurrent { served?.let { action(it) } }
        }

        inline fun whileCurrent(action: ServerGeneration.() -> Unit) {
            synchronized(lock) {
                if (isServing()) action()
            }
        }

        fun updatePhy(
            device: BluetoothDevice,
            txPhy: Int,
            status: Int,
        ) {
            val phy = AndroidGatt.phy(phys[device], txPhy, status)
            if (phy == null) phys.remove(device) else phys[device] = phy
        }

        fun subscribe(
            device: BluetoothDevice,
            current: Served,
        ) {
            if (links.containsKey(device)) return
            val link = PeripheralLink(device, current)
            links[device] = link
            // A direct server connect holds the link until cancelConnection (ADR 0009).
            current.server.connect(device, false)
            // Without 2M support a PHY command can abort the stack (rule R6).
            if (le2M() && link.ownsConnection()) current.server.readPhy(device)
            // Platform calls can synchronously close the link or retire this server.
            if (link.ownsConnection()) link.announce()
        }

        fun Served.respond(
            device: BluetoothDevice,
            requestId: Int,
            status: Int,
            offset: Int,
            value: ByteArray?,
        ) {
            if (isServing()) {
                server.sendResponse(device, requestId, status, offset, value)
            }
        }

        inner class PeripheralLink(
            private val device: BluetoothDevice,
            private val owner: Served,
        ) : StreamLink(AndroidPeer(device)) {
            private var announced = false

            override val attMtu: Int get() = mtus[device] ?: MeshGatt.DEFAULT_ATT_MTU

            override val phy: RadioPhy? get() = phys[device]

            // A live link stays registered until either it closes or its generation retires.
            fun ownsConnection(): Boolean = !isClosed && isServing()

            fun announce() {
                announced = true
                emit(RadioEvent.Connected(this))
            }

            override suspend fun send(chunk: ByteArray): Boolean {
                val answer =
                    owner.notifications.request(GattOperation.NOTIFY, owner = this, stalled = ::disconnect) {
                        synchronized(lock) {
                            if (!ownsConnection()) {
                                GattExchange.REFUSED
                            } else {
                                AndroidGatt.notify(owner.server, device, owner.toCentral, chunk)
                            }
                        }
                    }
                return answer?.status == BluetoothGatt.GATT_SUCCESS
            }

            // StreamLink calls this once, on a local disconnect, after the link already counts as closed.
            override fun release() {
                synchronized(lock) {
                    if (isServing()) {
                        owner.server.cancelConnection(device)
                    }
                }
            }

            override fun closed() {
                synchronized(lock) {
                    owner.notifications.abandon(this)
                    if (generation === this@ServerGeneration) links.remove(device, this)
                    if (announced) emit(RadioEvent.Disconnected(this))
                }
            }
        }
    }

    private inner class Callback(
        private val owner: ServerGeneration,
    ) : BluetoothGattServerCallback() {
        override fun onServiceAdded(
            status: Int,
            service: BluetoothGattService,
        ) = owner.whileCurrent {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                // A direct callback can arrive inside addService, before its submission result is known.
                if (publishing) publicationFailure = status else serviceFailed(owner, status)
            }
        }

        override fun onConnectionStateChange(
            device: BluetoothDevice,
            status: Int,
            newState: Int,
        ) = owner.whileCurrent {
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                mtus.remove(device)
                phys.remove(device)
                links[device]?.close(AndroidGatt.platformCode(status))
            }
        }

        override fun onMtuChanged(
            device: BluetoothDevice,
            mtu: Int,
        ) = owner.whileCurrent {
            mtus[device] = mtu
        }

        override fun onPhyRead(
            device: BluetoothDevice,
            txPhy: Int,
            rxPhy: Int,
            status: Int,
        ) = owner.whileCurrent {
            updatePhy(device, txPhy, status)
        }

        override fun onPhyUpdate(
            device: BluetoothDevice,
            txPhy: Int,
            rxPhy: Int,
            status: Int,
        ) = owner.whileCurrent {
            updatePhy(device, txPhy, status)
        }

        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic,
        ) = owner.whileServing { current ->
            val value = record
            if (characteristic.uuid == MeshGatt.CAPABILITY && offset in 0..value.size) {
                current.respond(
                    device,
                    requestId,
                    BluetoothGatt.GATT_SUCCESS,
                    offset,
                    value.copyOfRange(offset, value.size),
                )
            } else {
                current.respond(device, requestId, BluetoothGatt.GATT_INVALID_OFFSET, offset, null)
            }
        }

        override fun onExecuteWrite(
            device: BluetoothDevice,
            requestId: Int,
            execute: Boolean,
        ) = owner.whileServing { current ->
            current.respond(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?,
        ) = owner.whileServing { current ->
            if (characteristic.uuid == MeshGatt.TO_PERIPHERAL && value != null) links[device]?.receive(value)
            if (responseNeeded) current.respond(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
        }

        override fun onDescriptorReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            descriptor: BluetoothGattDescriptor,
        ) = owner.whileServing { current ->
            if (descriptor.uuid == MeshGatt.CCCD) {
                val value = if (links.containsKey(device)) ENABLE_NOTIFICATION_VALUE else DISABLE_NOTIFICATION_VALUE
                current.respond(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
            } else {
                current.respond(device, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, offset, null)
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
        ) = owner.whileServing { current ->
            if (descriptor.uuid == MeshGatt.CCCD) {
                when {
                    value.contentEquals(ENABLE_NOTIFICATION_VALUE) -> subscribe(device, current)
                    value.contentEquals(DISABLE_NOTIFICATION_VALUE) -> links[device]?.close()
                }
            }
            if (responseNeeded) current.respond(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
        }

        override fun onNotificationSent(
            device: BluetoothDevice,
            status: Int,
        ) = owner.whileServing { current ->
            current.notifications.answer(GattOperation.NOTIFY, GattAnswer(status), owner = links[device])
        }
    }
}

/** The waits before each retry of `openGattServer`, which returns null while the stack starts. */
private val OPEN_RETRY_MILLIS = listOf(250L, 500L, 1_000L, 2_000L)

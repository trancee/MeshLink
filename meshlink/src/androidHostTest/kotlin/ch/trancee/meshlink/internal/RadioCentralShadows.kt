package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattConnectionSettings
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.os.Build
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBluetoothDevice
import org.robolectric.shadows.ShadowBluetoothGatt
import org.robolectric.shadows.ShadowBluetoothSocket
import org.robolectric.util.ReflectionHelpers
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor

/** Creates GATT clients for both `connectGatt` overloads the radio uses, recording their arguments. */
@Implements(BluetoothDevice::class)
class ShadowMeshDevice : ShadowBluetoothDevice() {
    @RealObject private lateinit var device: BluetoothDevice

    @Implementation(minSdk = Build.VERSION_CODES.CINNAMON_BUN)
    fun connectGatt(
        settings: BluetoothGattConnectionSettings,
        executor: Executor,
        callback: BluetoothGattCallback,
    ): BluetoothGatt? {
        connections += Connection(settings = settings, executor = executor)
        return open(callback)
    }

    @Implementation
    override fun connectGatt(
        context: Context,
        autoConnect: Boolean,
        callback: BluetoothGattCallback,
        transport: Int,
        phy: Int,
    ): BluetoothGatt? {
        connections += Connection(autoConnect = autoConnect, transport = transport, phy = phy)
        return open(callback)
    }

    @Implementation(minSdk = Build.VERSION_CODES.Q)
    override fun createInsecureL2capChannel(psm: Int): BluetoothSocket {
        if (refuseChannel) throw IOException("no L2CAP socket")
        // The real method needs a Bluetooth service; this is the factory the shadow server uses.
        val socket: BluetoothSocket =
            ReflectionHelpers.callStaticMethod(
                ShadowBluetoothSocket::class.java,
                "create",
                ReflectionHelpers.ClassParameter.from(BluetoothDevice::class.java, device),
            )
        channels += Channel(psm, socket)
        onChannel()
        return socket
    }

    private fun open(callback: BluetoothGattCallback): BluetoothGatt? {
        if (refuseConnect) return null
        val gatt = ShadowBluetoothGatt.newInstance(device)
        gatts += gatt
        val shadow = Shadow.extract<ShadowMeshGatt>(gatt)
        shadow.setGattCallback(callback)
        discoverable.forEach(shadow::addDiscoverableService)
        val status = connectStatus
        when {
            status != null -> callback.onConnectionStateChange(gatt, status, BluetoothGatt.STATE_DISCONNECTED)
            connectOnRequest -> shadow.notifyConnection(device.address)
        }
        return gatt
    }

    /** One `connectGatt` call: API 37's [settings] and [executor], or the legacy arguments. */
    class Connection(
        val settings: BluetoothGattConnectionSettings? = null,
        val executor: Executor? = null,
        val autoConnect: Boolean? = null,
        val transport: Int? = null,
        val phy: Int? = null,
    )

    /** One `createInsecureL2capChannel` call: the [psm] asked for and the [socket] created. */
    class Channel(
        val psm: Int,
        val socket: BluetoothSocket,
    ) {
        val shadow: ShadowMeshSocket get() = Shadow.extract(socket)
    }

    companion object {
        val connections = mutableListOf<Connection>()
        val channels = CopyOnWriteArrayList<Channel>()
        var refuseChannel = false

        /** Runs as each channel socket is created, before the radio gets it. */
        var onChannel: () -> Unit = {}
        var refuseConnect = false
        var connectOnRequest = true

        /** A status the connection fails with before `connectGatt` returns, as a racing callback can. */
        var connectStatus: Int? = null
        val discoverable = mutableListOf<BluetoothGattService>()

        /** Every GATT client created, in order. */
        val gatts = mutableListOf<BluetoothGatt>()

        fun clear() {
            connections.clear()
            refuseConnect = false
            connectOnRequest = true
            connectStatus = null
            discoverable.clear()
            gatts.clear()
            channels.clear()
            refuseChannel = false
            onChannel = {}
        }
    }
}

/** Scripts a GATT client's MTU, discovery, read, write and RSSI answers and records its writes and PHY requests. */
@Implements(BluetoothGatt::class)
class ShadowMeshGatt : ShadowBluetoothGatt() {
    @RealObject private lateinit var gatt: BluetoothGatt

    @Implementation
    override fun requestMtu(mtu: Int): Boolean {
        requestedMtus += mtu
        if (refuseMtu) return false
        if (answerMtu) gattCallback.onMtuChanged(gatt, grantedMtu ?: mtu, mtuStatus)
        return true
    }

    @Implementation
    override fun setPreferredPhy(
        txPhy: Int,
        rxPhy: Int,
        phyOptions: Int,
    ) {
        phyRequests += listOf(txPhy, rxPhy, phyOptions)
    }

    @Implementation
    override fun readPhy() {
        phyReads++
        gattCallback.onPhyRead(gatt, phy, phy, phyStatus)
    }

    @Implementation
    override fun readRemoteRssi(): Boolean {
        if (refuseRssi) return false
        gattCallback.onReadRemoteRssi(gatt, rssi, rssiStatus)
        return true
    }

    @Implementation
    override fun discoverServices(): Boolean =
        when {
            !answerDiscovery -> true
            discoverStatus == BluetoothGatt.GATT_SUCCESS -> super.discoverServices()
            else -> true.also { gattCallback.onServicesDiscovered(gatt, discoverStatus) }
        }

    @Implementation
    @Suppress("DEPRECATION") // SDK 26-32 deliver a read only through the characteristic's value.
    override fun readCharacteristic(characteristic: BluetoothGattCharacteristic): Boolean {
        val value = record
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            gattCallback.onCharacteristicRead(gatt, characteristic, value, readStatus)
        } else {
            characteristic.value = value
            gattCallback.onCharacteristicRead(gatt, characteristic, readStatus)
        }
        return true
    }

    @Implementation
    override fun setCharacteristicNotification(
        characteristic: BluetoothGattCharacteristic,
        enable: Boolean,
    ): Boolean = notificationsAllowed

    @Implementation(minSdk = Build.VERSION_CODES.TIRAMISU)
    override fun writeDescriptor(
        descriptor: BluetoothGattDescriptor,
        value: ByteArray,
    ): Int = describe(descriptor, value)

    @Implementation
    @Suppress("DEPRECATION") // SDK 26-32 write the value held in the descriptor.
    override fun writeDescriptor(descriptor: BluetoothGattDescriptor): Boolean =
        describe(descriptor, descriptor.value) == GattExchange.STARTED

    private fun describe(
        descriptor: BluetoothGattDescriptor,
        value: ByteArray,
    ): Int {
        descriptorWrites += value.copyOf()
        gattCallback.onDescriptorWrite(gatt, descriptor, descriptorStatus)
        return GattExchange.STARTED
    }

    @Implementation(minSdk = Build.VERSION_CODES.TIRAMISU)
    override fun writeCharacteristic(
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
        writeType: Int,
    ): Int {
        writeTypes += writeType
        return write(characteristic, value)
    }

    @Implementation
    @Suppress("DEPRECATION") // SDK 26-32 write the value held in the characteristic.
    override fun writeCharacteristic(characteristic: BluetoothGattCharacteristic): Boolean {
        writeTypes += characteristic.writeType
        return write(characteristic, characteristic.value) == GattExchange.STARTED
    }

    private fun write(
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray,
    ): Int {
        val result = writeResults.removeFirstOrNull() ?: GattExchange.STARTED
        if (result != GattExchange.STARTED) return result
        written += value.copyOf()
        val status = if (writeStatuses.isEmpty()) BluetoothGatt.GATT_SUCCESS else writeStatuses.removeFirst()
        status?.let { gattCallback.onCharacteristicWrite(gatt, characteristic, it) }
        return result
    }

    companion object {
        var grantedMtu: Int? = null
        var mtuStatus = BluetoothGatt.GATT_SUCCESS
        var answerMtu = true
        var refuseMtu = false
        val requestedMtus = mutableListOf<Int>()
        var discoverStatus = BluetoothGatt.GATT_SUCCESS
        var answerDiscovery = true
        var record = ByteArray(0)
        var readStatus = BluetoothGatt.GATT_SUCCESS
        var notificationsAllowed = true
        var descriptorStatus = BluetoothGatt.GATT_SUCCESS
        val descriptorWrites = mutableListOf<ByteArray>()
        val written = mutableListOf<ByteArray>()
        val writeTypes = mutableListOf<Int>()

        /** Every `setPreferredPhy` call's transmit PHYs, receive PHYs and options. */
        val phyRequests = mutableListOf<List<Int>>()

        /** The PHY and status `readPhy` answers with, and how many times the radio called it. */
        var phy = BluetoothDevice.PHY_LE_1M
        var phyStatus = BluetoothGatt.GATT_SUCCESS
        var phyReads = 0
        var rssi = 0
        var rssiStatus = BluetoothGatt.GATT_SUCCESS
        var refuseRssi = false

        /** The results of the next write calls; [GattExchange.STARTED] once used up. */
        val writeResults = ArrayDeque<Int>()

        /** Each started write's `onCharacteristicWrite` status, null for none (lost, D-81); success once used up. */
        val writeStatuses = ArrayDeque<Int?>()

        fun clear() {
            grantedMtu = null
            mtuStatus = BluetoothGatt.GATT_SUCCESS
            answerMtu = true
            refuseMtu = false
            requestedMtus.clear()
            discoverStatus = BluetoothGatt.GATT_SUCCESS
            answerDiscovery = true
            record = ByteArray(0)
            readStatus = BluetoothGatt.GATT_SUCCESS
            notificationsAllowed = true
            descriptorStatus = BluetoothGatt.GATT_SUCCESS
            descriptorWrites.clear()
            written.clear()
            writeTypes.clear()
            phyRequests.clear()
            phy = BluetoothDevice.PHY_LE_1M
            phyStatus = BluetoothGatt.GATT_SUCCESS
            phyReads = 0
            rssi = 0
            rssiStatus = BluetoothGatt.GATT_SUCCESS
            refuseRssi = false
            writeResults.clear()
            writeStatuses.clear()
        }
    }
}

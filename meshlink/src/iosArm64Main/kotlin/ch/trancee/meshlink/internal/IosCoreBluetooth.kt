@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package ch.trancee.meshlink.internal

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.CoreBluetooth.CBATTErrorInvalidOffset
import platform.CoreBluetooth.CBATTErrorSuccess
import platform.CoreBluetooth.CBATTRequest
import platform.CoreBluetooth.CBAdvertisementDataServiceUUIDsKey
import platform.CoreBluetooth.CBAttributePermissionsReadable
import platform.CoreBluetooth.CBAttributePermissionsWriteable
import platform.CoreBluetooth.CBCentral
import platform.CoreBluetooth.CBCentralManager
import platform.CoreBluetooth.CBCentralManagerDelegateProtocol
import platform.CoreBluetooth.CBCentralManagerOptionShowPowerAlertKey
import platform.CoreBluetooth.CBCentralManagerScanOptionAllowDuplicatesKey
import platform.CoreBluetooth.CBCharacteristic
import platform.CoreBluetooth.CBCharacteristicPropertyNotify
import platform.CoreBluetooth.CBCharacteristicPropertyRead
import platform.CoreBluetooth.CBCharacteristicPropertyWriteWithoutResponse
import platform.CoreBluetooth.CBCharacteristicWriteWithoutResponse
import platform.CoreBluetooth.CBErrorDomain
import platform.CoreBluetooth.CBL2CAPChannel
import platform.CoreBluetooth.CBL2CAPPSM
import platform.CoreBluetooth.CBManager
import platform.CoreBluetooth.CBMutableCharacteristic
import platform.CoreBluetooth.CBMutableService
import platform.CoreBluetooth.CBPeripheral
import platform.CoreBluetooth.CBPeripheralDelegateProtocol
import platform.CoreBluetooth.CBPeripheralManager
import platform.CoreBluetooth.CBPeripheralManagerDelegateProtocol
import platform.CoreBluetooth.CBPeripheralManagerOptionShowPowerAlertKey
import platform.CoreBluetooth.CBService
import platform.CoreBluetooth.CBUUID
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.create
import platform.darwin.NSObject
import platform.darwin.dispatch_queue_t
import platform.posix.memcpy

/**
 * The thin layer over CoreBluetooth (Constitution T3, `config/thin-adapters.txt`): each call calls
 * one CoreBluetooth method, and each delegate callback passes its arguments on to the
 * [CoreBluetoothDelegates]. Both managers run on [queue] and never show the power alert; there is
 * no state restoration (ticket 32). L2CAP channels arrive as [IosChannel]s. Device runs prove it
 * (ticket 17).
 */
internal class IosCoreBluetooth private constructor(
    private val queue: dispatch_queue_t,
    private val managers: Managers,
) : CoreBluetooth,
    CentralManagerCalls by IosCentralManagerCalls(managers),
    PeripheralCalls by IosPeripheralCalls(managers),
    PeripheralManagerCalls by IosPeripheralManagerCalls(managers) {
    constructor(queue: dispatch_queue_t) : this(queue, Managers(queue))

    override val authorization: Long get() = CBManager.authorization

    override fun open(delegates: CoreBluetoothDelegates) {
        val central = CentralDelegate(delegates.central)
        val peripheralManager = PeripheralManagerDelegate(delegates.peripheralManager, delegates.channels, queue)
        managers.delegates = listOf(central, peripheralManager)
        managers.events = delegates
        managers.peripheralDelegate = PeripheralDelegate(delegates.peripheral, queue)
        managers.central =
            CBCentralManager(central, queue, mapOf<Any?, Any>(CBCentralManagerOptionShowPowerAlertKey to false))
        managers.peripheralManager =
            CBPeripheralManager(
                peripheralManager,
                queue,
                mapOf<Any?, Any>(CBPeripheralManagerOptionShowPowerAlertKey to false),
            )
    }
}

/**
 * The managers on [queue], and the delegates they and the peripherals hold weakly, which this keeps
 * alive; [IosCoreBluetooth.open] sets them.
 */
private class Managers(
    val queue: dispatch_queue_t,
) {
    lateinit var central: CBCentralManager
    lateinit var peripheralManager: CBPeripheralManager
    lateinit var events: CoreBluetoothDelegates
    lateinit var peripheralDelegate: PeripheralDelegate
    lateinit var delegates: List<NSObject>

    /** The published peripheral-to-central characteristic, once [IosPeripheralManagerCalls.addService] built it. */
    var toCentral: CBMutableCharacteristic? = null
}

private class IosCentralManagerCalls(
    private val managers: Managers,
) : CentralManagerCalls {
    override fun scan(service: ByteArray) =
        managers.central.scanForPeripheralsWithServices(
            listOf(service.uuid()),
            mapOf<Any?, Any>(CBCentralManagerScanOptionAllowDuplicatesKey to true),
        )

    override fun stopScan() = managers.central.stopScan()

    override fun connect(peripheral: CoreBluetoothPeripheral) {
        val remote = peripheral.remote
        remote.delegate = managers.peripheralDelegate
        managers.central.connectPeripheral(remote, null)
    }

    override fun cancel(peripheral: CoreBluetoothPeripheral) {
        managers.central.cancelPeripheralConnection(peripheral.remote)
    }
}

private class IosPeripheralCalls(
    private val managers: Managers,
) : PeripheralCalls {
    override fun discoverServices(
        peripheral: CoreBluetoothPeripheral,
        service: ByteArray,
    ) = peripheral.remote.discoverServices(listOf(service.uuid()))

    override fun discoverCharacteristics(
        peripheral: CoreBluetoothPeripheral,
        service: ByteArray,
        characteristics: List<ByteArray>,
    ) {
        val remote = peripheral.remote
        val found = remote.services?.firstOrNull { (it as CBService).UUID == service.uuid() } as CBService?
        if (found != null) {
            remote.discoverCharacteristics(characteristics.map { it.uuid() }, found)
        } else {
            managers.events.peripheral.characteristicsDiscovered(peripheral, null)
        }
    }

    override fun read(
        peripheral: CoreBluetoothPeripheral,
        characteristic: ByteArray,
    ) {
        val found = (peripheral as IosPeripheral).characteristic(characteristic)
        if (found != null) {
            peripheral.peripheral.readValueForCharacteristic(found)
        } else {
            managers.events.peripheral.valueUpdated(peripheral, characteristic, null)
        }
    }

    override fun subscribe(
        peripheral: CoreBluetoothPeripheral,
        characteristic: ByteArray,
    ) {
        val found = (peripheral as IosPeripheral).characteristic(characteristic)
        if (found != null) {
            peripheral.peripheral.setNotifyValue(true, found)
        } else {
            managers.events.peripheral.subscribeAnswered(peripheral, false)
        }
    }

    override fun write(
        peripheral: CoreBluetoothPeripheral,
        characteristic: ByteArray,
        value: ByteArray,
    ) {
        val remote = peripheral as IosPeripheral
        remote.characteristic(characteristic)?.let {
            remote.peripheral.writeValue(value.data(), it, CBCharacteristicWriteWithoutResponse)
        }
    }

    override fun readRssi(peripheral: CoreBluetoothPeripheral) = peripheral.remote.readRSSI()

    override fun canWrite(peripheral: CoreBluetoothPeripheral): Boolean = peripheral.remote.canSendWriteWithoutResponse

    override fun maximumWriteLength(peripheral: CoreBluetoothPeripheral): Int =
        (peripheral as IosPeripheral)
            .peripheral
            .maximumWriteValueLengthForType(CBCharacteristicWriteWithoutResponse)
            .toInt()

    override fun openChannel(
        peripheral: CoreBluetoothPeripheral,
        psm: Int,
    ) = peripheral.remote.openL2CAPChannel(psm.toUShort())
}

private class IosPeripheralManagerCalls(
    private val managers: Managers,
) : PeripheralManagerCalls {
    override fun advertise(services: List<ByteArray>) =
        managers.peripheralManager.startAdvertising(
            mapOf<Any?, Any>(CBAdvertisementDataServiceUUIDsKey to services.map { it.uuid() }),
        )

    override fun stopAdvertising() = managers.peripheralManager.stopAdvertising()

    override fun addService(service: GattService) {
        val notify =
            CBMutableCharacteristic(
                service.toCentral.uuid(),
                CBCharacteristicPropertyNotify,
                null,
                CBAttributePermissionsReadable,
            )
        managers.toCentral = notify
        val published = CBMutableService(service.uuid.uuid(), true)
        published.setCharacteristics(
            listOf(
                CBMutableCharacteristic(
                    service.capability.uuid(),
                    CBCharacteristicPropertyRead,
                    null,
                    CBAttributePermissionsReadable,
                ),
                CBMutableCharacteristic(
                    service.toPeripheral.uuid(),
                    CBCharacteristicPropertyWriteWithoutResponse,
                    null,
                    CBAttributePermissionsWriteable,
                ),
                notify,
            ),
        )
        managers.peripheralManager.addService(published)
    }

    override fun respond(
        request: CoreBluetoothReadRequest,
        value: ByteArray?,
    ) {
        val att = (request as IosReadRequest).request
        att.setValue(value?.data())
        managers.peripheralManager.respondToRequest(
            att,
            if (value != null) CBATTErrorSuccess else CBATTErrorInvalidOffset,
        )
    }

    override fun notify(
        central: CoreBluetoothCentral,
        value: ByteArray,
    ): Boolean =
        managers.toCentral?.let {
            managers.peripheralManager.updateValue(value.data(), it, listOf(central.remote))
        } ?: false

    override fun maximumNotifyLength(central: CoreBluetoothCentral): Int {
        val length = central.remote.maximumUpdateValueLength
        return length.toInt()
    }

    override fun publishChannel() = managers.peripheralManager.publishL2CAPChannelWithEncryption(false)

    override fun unpublishChannel(psm: Int) = managers.peripheralManager.unpublishL2CAPChannel(psm.toUShort())
}

private val CoreBluetoothPeripheral.remote: CBPeripheral get() = (this as IosPeripheral).peripheral

private val CoreBluetoothCentral.remote: CBCentral get() = (this as IosCentral).central

internal fun ByteArray.uuid(): CBUUID = CBUUID.UUIDWithData(data())

internal fun CBUUID.toByteArray(): ByteArray = data.toByteArray()

private fun ByteArray.data(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

internal fun NSData.toByteArray(): ByteArray =
    ByteArray(length.toInt()).also { copy ->
        if (copy.isNotEmpty()) copy.usePinned { memcpy(it.addressOf(0), bytes, length) }
    }

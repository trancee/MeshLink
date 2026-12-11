@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package ch.trancee.meshlink.internal

import ch.trancee.meshlink.toByteArray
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

internal class CentralDelegate(
    private val events: CentralManagerEvents,
) : NSObject(),
    CBCentralManagerDelegateProtocol {
    override fun centralManagerDidUpdateState(central: CBCentralManager) = events.centralState(central.state)

    override fun centralManager(
        central: CBCentralManager,
        didDiscoverPeripheral: CBPeripheral,
        advertisementData: Map<Any?, *>,
        RSSI: NSNumber,
    ) {
        val services = (advertisementData[CBAdvertisementDataServiceUUIDsKey] as List<*>?).orEmpty()
        events.discovered(
            IosPeripheral(didDiscoverPeripheral),
            services.map { (it as CBUUID).toByteArray() },
            RSSI.intValue,
        )
    }

    override fun centralManager(
        central: CBCentralManager,
        didConnectPeripheral: CBPeripheral,
    ) = events.connected(IosPeripheral(didConnectPeripheral))

    @ObjCSignatureOverride
    override fun centralManager(
        central: CBCentralManager,
        didFailToConnectPeripheral: CBPeripheral,
        error: NSError?,
    ) = events.connectFailed(IosPeripheral(didFailToConnectPeripheral), error?.coreBluetoothError())

    @ObjCSignatureOverride
    override fun centralManager(
        central: CBCentralManager,
        didDisconnectPeripheral: CBPeripheral,
        error: NSError?,
    ) = events.disconnected(IosPeripheral(didDisconnectPeripheral), error?.coreBluetoothError())
}

internal class PeripheralDelegate(
    private val events: PeripheralEvents,
    private val queue: dispatch_queue_t,
) : NSObject(),
    CBPeripheralDelegateProtocol {
    override fun peripheral(
        peripheral: CBPeripheral,
        didDiscoverServices: NSError?,
    ) = events.servicesDiscovered(
        IosPeripheral(peripheral),
        if (didDiscoverServices == null) {
            peripheral.services.orEmpty().map { (it as CBService).UUID.toByteArray() }
        } else {
            null
        },
    )

    @ObjCSignatureOverride
    override fun peripheral(
        peripheral: CBPeripheral,
        didDiscoverCharacteristicsForService: CBService,
        error: NSError?,
    ) = events.characteristicsDiscovered(
        IosPeripheral(peripheral),
        if (error == null) {
            didDiscoverCharacteristicsForService.characteristics.orEmpty().map {
                (it as CBCharacteristic).UUID.toByteArray()
            }
        } else {
            null
        },
    )

    @ObjCSignatureOverride
    override fun peripheral(
        peripheral: CBPeripheral,
        didUpdateValueForCharacteristic: CBCharacteristic,
        error: NSError?,
    ) = events.valueUpdated(
        IosPeripheral(peripheral),
        didUpdateValueForCharacteristic.UUID.toByteArray(),
        if (error == null) didUpdateValueForCharacteristic.value?.toByteArray() ?: ByteArray(0) else null,
    )

    @ObjCSignatureOverride
    override fun peripheral(
        peripheral: CBPeripheral,
        didUpdateNotificationStateForCharacteristic: CBCharacteristic,
        error: NSError?,
    ) = events.subscribeAnswered(IosPeripheral(peripheral), error == null)

    @ObjCSignatureOverride
    override fun peripheral(
        peripheral: CBPeripheral,
        didReadRSSI: NSNumber,
        error: NSError?,
    ) = events.rssiRead(IosPeripheral(peripheral), if (error == null) didReadRSSI.intValue else null)

    override fun peripheralIsReadyToSendWriteWithoutResponse(peripheral: CBPeripheral) {
        events.readyToWrite(IosPeripheral(peripheral))
    }

    override fun peripheral(
        peripheral: CBPeripheral,
        didModifyServices: List<*>,
    ) = events.servicesInvalidated(
        IosPeripheral(peripheral),
        didModifyServices.map { (it as CBService).UUID.toByteArray() },
    )

    @ObjCSignatureOverride
    override fun peripheral(
        peripheral: CBPeripheral,
        didOpenL2CAPChannel: CBL2CAPChannel?,
        error: NSError?,
    ) = events.channelOpened(IosPeripheral(peripheral), didOpenL2CAPChannel.opened(error, queue))
}

internal class PeripheralManagerDelegate(
    private val events: PeripheralManagerEvents,
    private val channels: ChannelListenerEvents,
    private val queue: dispatch_queue_t,
) : NSObject(),
    CBPeripheralManagerDelegateProtocol {
    override fun peripheralManagerDidUpdateState(peripheral: CBPeripheralManager) {
        events.peripheralState(peripheral.state)
    }

    override fun peripheralManagerDidStartAdvertising(
        peripheral: CBPeripheralManager,
        error: NSError?,
    ) = events.advertisingStarted(error?.coreBluetoothError())

    override fun peripheralManager(
        peripheral: CBPeripheralManager,
        didAddService: CBService,
        error: NSError?,
    ) = events.serviceAdded(error?.coreBluetoothError())

    override fun peripheralManager(
        peripheral: CBPeripheralManager,
        didReceiveReadRequest: CBATTRequest,
    ) = events.readRequested(IosReadRequest(didReceiveReadRequest))

    override fun peripheralManager(
        peripheral: CBPeripheralManager,
        didReceiveWriteRequests: List<*>,
    ) = didReceiveWriteRequests.forEach {
        val request = it as CBATTRequest
        events.written(
            IosCentral(request.central),
            request.characteristic.UUID.toByteArray(),
            request.value?.toByteArray() ?: ByteArray(0),
        )
    }

    @ObjCSignatureOverride
    override fun peripheralManager(
        peripheral: CBPeripheralManager,
        central: CBCentral,
        didSubscribeToCharacteristic: CBCharacteristic,
    ) = events.subscribed(IosCentral(central), didSubscribeToCharacteristic.UUID.toByteArray())

    @ObjCSignatureOverride
    override fun peripheralManager(
        peripheral: CBPeripheralManager,
        central: CBCentral,
        didUnsubscribeFromCharacteristic: CBCharacteristic,
    ) = events.unsubscribed(IosCentral(central), didUnsubscribeFromCharacteristic.UUID.toByteArray())

    override fun peripheralManagerIsReadyToUpdateSubscribers(peripheral: CBPeripheralManager) = events.readyToNotify()

    override fun peripheralManager(
        peripheral: CBPeripheralManager,
        didPublishL2CAPChannel: CBL2CAPPSM,
        error: NSError?,
    ) = channels.channelPublished(if (error == null) didPublishL2CAPChannel.toInt() else null)

    @ObjCSignatureOverride
    override fun peripheralManager(
        peripheral: CBPeripheralManager,
        didOpenL2CAPChannel: CBL2CAPChannel?,
        error: NSError?,
    ) = channels.channelOpened(didOpenL2CAPChannel.opened(error, queue))
}

/** The channel `didOpen` reported, or null on an error. */
private fun CBL2CAPChannel?.opened(
    error: NSError?,
    queue: dispatch_queue_t,
): CoreBluetoothChannel? = if (error == null) this?.let { IosChannel.create(it, queue) } else null

internal class IosPeripheral(
    val peripheral: CBPeripheral,
) : CoreBluetoothPeripheral {
    override val id: String = peripheral.identifier.UUIDString

    /** The discovered characteristic [uuid] of the peripheral's services. */
    fun characteristic(uuid: ByteArray): CBCharacteristic? {
        val wanted = uuid.uuid()
        return peripheral.services.orEmpty().flatMap { (it as CBService).characteristics.orEmpty() }.firstOrNull {
            (it as CBCharacteristic).UUID == wanted
        } as CBCharacteristic?
    }
}

internal class IosCentral(
    val central: CBCentral,
) : CoreBluetoothCentral {
    override val id: String = central.identifier.UUIDString
}

internal class IosReadRequest(
    val request: CBATTRequest,
) : CoreBluetoothReadRequest {
    override val central: CoreBluetoothCentral = IosCentral(request.central)
    override val characteristic: ByteArray = request.characteristic.UUID.toByteArray()
    override val offset: Int = request.offset.coerceAtMost(Int.MAX_VALUE.toULong()).toInt()
}

/** This error as a [CoreBluetoothError]: its code counts only in `CBErrorDomain` (ADR 0020). */
internal fun NSError.coreBluetoothError(): CoreBluetoothError {
    val errorCode = if (domain == CBErrorDomain) code.toInt() else null
    return CoreBluetoothError(errorCode)
}

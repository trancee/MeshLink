package ch.trancee.meshlink.internal

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The central side of [AppleRadio], fed by the `CBCentralManager` callbacks: it scans, and it
 * connects one [AppleCentralLink] per peripheral, whose `CBPeripheral` callbacks [links] routes.
 */
internal class AppleCentral(
    private val bluetooth: CoreBluetooth,
    private val retired: RetiredChannels,
    private val emit: (RadioEvent) -> Unit,
) : CentralManagerEvents {
    private var scanning = false

    private val open = mutableMapOf<String, AppleCentralLink>()

    /** The central manager's raw `CBManagerState`, null until it reports one. */
    val managerState = MutableStateFlow<Long?>(null)

    /** Routes the `CBPeripheral` callbacks to the link of their peripheral. */
    val links = AppleLinkEvents(open, retired)

    /**
     * Scans for the MESH service, reporting duplicates. Each call starts a fresh scan: the core's scan
     * windows ([Scanner]) restart it at least every 10 s, as background iOS scans need (ADR 0010
     * decision 6).
     */
    fun startScanning(): RadioResult<Unit> {
        bluetooth.scan(AppleGatt.MESH_SHORT)
        scanning = true
        return RadioResult.Ok(Unit)
    }

    fun stopScanning() {
        scanning = false
        bluetooth.stopScan()
    }

    /** Connects as central; a second link to a peripheral that has one is a [RadioFailure.RADIO_ERROR]. */
    suspend fun connect(peer: PeerHandle): RadioResult<CentralLink> =
        when {
            peer !is ApplePeer -> {
                RadioResult.Failed(RadioFailure.INVALID_ARGUMENT)
            }

            peer.peripheral.id in open -> {
                RadioResult.Failed(RadioFailure.RADIO_ERROR)
            }

            else -> {
                val id = peer.peripheral.id
                val link = AppleCentralLink(bluetooth, peer.peripheral, retired, emit) { open.remove(id) }
                open[id] = link
                link.open()
            }
        }

    /** Unless powered on, the central manager's connections are gone, and CoreBluetooth reports no disconnects. */
    override fun centralState(state: Long) {
        if (state != CoreBluetoothState.POWERED_ON) open.values.toList().forEach { it.close() }
        managerState.value = state
    }

    /**
     * The scan looks only for the MESH service, so every discovery while scanning is a [Sighting]. A
     * backgrounded iPhone carries the MESH UUID only in Apple's overflow area, which
     * `CBAdvertisementDataServiceUUIDsKey` leaves out, so its sighting has a null payload (ADR 0010
     * decision 5). A discovery without an RSSI ([RSSI_UNAVAILABLE]) is no sighting: the next one,
     * moments later with duplicates reported, carries one.
     */
    override fun discovered(
        peripheral: CoreBluetoothPeripheral,
        services: List<ByteArray>,
        rssi: Int,
    ) {
        val payload = services.firstOrNull { it.size == RadioPort.ADVERTISEMENT_LENGTH && !it.isMesh() }
        if (scanning && rssi != RSSI_UNAVAILABLE) {
            emit(RadioEvent.Sighted(Sighting(payload, ApplePeer(peripheral), rssi)))
        }
    }

    override fun connected(peripheral: CoreBluetoothPeripheral) {
        open[peripheral.id]?.let { it.requests.answer(AppleRequest.CONNECT) }
    }

    override fun connectFailed(
        peripheral: CoreBluetoothPeripheral,
        error: CoreBluetoothError?,
    ) {
        open[peripheral.id]?.close(error?.code)
    }

    override fun disconnected(
        peripheral: CoreBluetoothPeripheral,
        error: CoreBluetoothError?,
    ) {
        open[peripheral.id]?.close(error?.code)
    }
}

/** Routes each `CBPeripheral` callback to the link of its peripheral in [links], if it has one. */
internal class AppleLinkEvents(
    private val links: Map<String, AppleCentralLink>,
    private val retired: RetiredChannels,
) : PeripheralEvents {
    override fun servicesDiscovered(
        peripheral: CoreBluetoothPeripheral,
        services: List<ByteArray>?,
    ) = discovered(peripheral, AppleRequest.DISCOVER_SERVICES, services)

    override fun characteristicsDiscovered(
        peripheral: CoreBluetoothPeripheral,
        characteristics: List<ByteArray>?,
    ) = discovered(peripheral, AppleRequest.DISCOVER_CHARACTERISTICS, characteristics)

    private fun discovered(
        peripheral: CoreBluetoothPeripheral,
        request: AppleRequest,
        uuids: List<ByteArray>?,
    ) {
        val requests = links[peripheral.id]?.requests
        if (uuids != null) {
            requests?.answer(request, uuids = uuids)
        } else {
            requests?.fail(request)
        }
    }

    /** A read answer of the capability, or a notification of the stream. */
    override fun valueUpdated(
        peripheral: CoreBluetoothPeripheral,
        characteristic: ByteArray,
        value: ByteArray?,
    ) {
        val link = links[peripheral.id] ?: return
        when {
            characteristic.contentEquals(AppleGatt.CAPABILITY) -> {
                val requests = link.requests
                if (value != null) requests.answer(AppleRequest.READ, value) else requests.fail(AppleRequest.READ)
            }

            characteristic.contentEquals(AppleGatt.TO_CENTRAL) && value != null -> {
                link.receive(value)
            }
        }
    }

    override fun subscribeAnswered(
        peripheral: CoreBluetoothPeripheral,
        ok: Boolean,
    ) {
        val requests = links[peripheral.id]?.requests
        if (ok) requests?.answer(AppleRequest.SUBSCRIBE) else requests?.fail(AppleRequest.SUBSCRIBE)
    }

    override fun readyToWrite(peripheral: CoreBluetoothPeripheral) {
        links[peripheral.id]?.readyToWrite()
    }

    override fun rssiRead(
        peripheral: CoreBluetoothPeripheral,
        rssi: Int?,
    ) {
        val requests = links[peripheral.id]?.requests
        if (rssi != null && rssi != RSSI_UNAVAILABLE) {
            requests?.answer(AppleRequest.RSSI, rssi = rssi)
        } else {
            requests?.fail(AppleRequest.RSSI)
        }
    }

    /** `didModifyServices`: a link whose MeshLink service went away is over. */
    override fun servicesInvalidated(
        peripheral: CoreBluetoothPeripheral,
        services: List<ByteArray>,
    ) {
        if (services.any { it.contentEquals(AppleGatt.SERVICE) }) links[peripheral.id]?.disconnect()
    }

    /** `didOpen` an L2CAP channel; one to a peripheral without a link is closed and kept in [retired]. */
    override fun channelOpened(
        peripheral: CoreBluetoothPeripheral,
        channel: CoreBluetoothChannel?,
    ) {
        val link = links[peripheral.id]
        if (link != null) link.channels.opened(channel) else channel?.let(retired::close)
    }
}

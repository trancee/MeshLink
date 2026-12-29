package ch.trancee.meshlink.internal

import ch.trancee.meshlink.PermissionKind
import ch.trancee.meshlink.Requirement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow

/**
 * The iOS radio (ADR 0017): [AppleCentral] scans and connects as central, and
 * [ApplePeripheralHost] advertises and serves as peripheral, each fed by the CoreBluetooth
 * callbacks in [delegates]. [collectGarbage] runs Kotlin/Native's garbage collector, which frees
 * the session's closed channels when it ends.
 */
internal class AppleRadio(
    private val bluetooth: CoreBluetooth,
    collectGarbage: () -> Unit,
) : RadioPort,
    CountsChannels {
    private val inbox = RadioEvents()

    override val channels: RadioChannels get() = RadioChannels(retired.open, listener.published)

    /** The session's closed channels, kept until [stopListening]. */
    val retired = RetiredChannels(collectGarbage)

    private val central = AppleCentral(bluetooth, retired) { inbox.emit(it) }

    private val host: ApplePeripheralHost =
        ApplePeripheralHost(bluetooth, onPowerLoss = { listener.powerLost() }) { inbox.emit(it) }

    private val listener = AppleChannelListener(bluetooth, host.managerState, retired) { inbox.emit(it) }

    /** Where the thin layer passes CoreBluetooth's callbacks on. */
    val delegates = CoreBluetoothDelegates(central, central.links, host, listener)

    private var opened = false

    /**
     * What the radio misses, once both managers know their state. Collecting it creates the
     * managers, so iOS may show its Bluetooth prompt then (ADR 0007 decision 3).
     */
    val requirements: Flow<Set<Requirement>> =
        flow {
            if (!opened) {
                opened = true
                bluetooth.open(delegates)
            }
            emitAll(
                combine(central.managerState, host.managerState) { central, peripheral ->
                    val missing = listOf(central, peripheral).map { it?.let(::missing) }
                    if (null in missing) null else missing.filterNotNull().flatten().toSet()
                }.filterNotNull().distinctUntilChanged(),
            )
        }

    /** What a manager in [state] misses, or null while it cannot tell yet. */
    private fun missing(state: Long): Set<Requirement>? =
        when (state) {
            CoreBluetoothState.POWERED_ON -> emptySet()
            CoreBluetoothState.UNSUPPORTED -> setOf(Requirement.Unsupported)
            CoreBluetoothState.UNAUTHORIZED -> setOf(DENIED)
            CoreBluetoothState.POWERED_OFF, CoreBluetoothState.RESETTING -> setOf(Requirement.BluetoothOff)
            else -> if (bluetooth.authorization == CoreBluetoothAuthorization.NOT_DETERMINED) setOf(DENIED) else null
        }

    /** An iPhone holds at most 3 incoming links on every iOS version (ADR 0009 decision 6; library rule R16). */
    override val peripheralLinkCap: Int = PERIPHERAL_LINK_CAP

    /** Core Bluetooth neither reports nor selects the PHY, so an iPhone never claims 2M (ADR 0009 decision 3). */
    override val supportsLe2MPhy: Boolean = false

    override val events: Flow<RadioEvent> = inbox.events

    /**
     * Advertises the MESH service in its 32-bit form and [payload] as a 128-bit service UUID, after
     * stopping any earlier advertisement: CoreBluetooth refuses a second one with
     * `CBError.alreadyAdvertising`; each epoch's rotation is this stop and start, and iOS keeps the
     * address (ADR 0010 decisions 3 and 7). iOS chooses the advertising parameters, and in the
     * background moves both UUIDs into Apple's overflow area, where only the MESH bit is found
     * (ADR 0010 decision 5).
     */
    override fun startAdvertising(payload: ByteArray): RadioResult<Unit> {
        if (payload.size != RadioPort.ADVERTISEMENT_LENGTH) return RadioResult.Failed(RadioFailure.INVALID_ARGUMENT)
        bluetooth.stopAdvertising()
        bluetooth.advertise(listOf(AppleGatt.MESH_SHORT, payload.copyOf()))
        host.advertising = true
        return RadioResult.Ok(Unit)
    }

    override fun stopAdvertising() {
        host.advertising = false
        bluetooth.stopAdvertising()
    }

    override fun startScanning(): RadioResult<Unit> = central.startScanning()

    override fun stopScanning() = central.stopScanning()

    override fun serveCapability(record: ByteArray): RadioResult<Unit> = host.serve(record)

    override suspend fun listenForChannels(): RadioResult<Int> = listener.listen()

    /**
     * Unpublishes the channel and ends the radio session, freeing its closed channels (ADR 0009
     * amendment of 2026-12-07).
     */
    override fun stopListening() {
        listener.stop()
        retired.release()
    }

    override suspend fun connect(peer: PeerHandle): RadioResult<CentralLink> = central.connect(peer)
}

private val DENIED = Requirement.PermissionDenied(PermissionKind.Bluetooth)

private const val PERIPHERAL_LINK_CAP = 3

/** The MeshLink GATT service and advertisement UUIDs as `CBUUID.data` (spec D-12 and D-13). */
internal object AppleGatt {
    /** The MESH service UUID `0x4D455348` in its 32-bit form, as it is advertised and scanned for. */
    val MESH_SHORT: ByteArray = "4d455348".hexToByteArray()

    /** The MESH service UUID in its 128-bit form, as CoreBluetooth may report it in an advertisement. */
    val MESH_FULL: ByteArray = "4d45534800001000800000805f9b34fb".hexToByteArray()

    /**
     * The served GATT service. It is off the Bluetooth Base UUID so no stack can shorten it: a vendor
     * stack that sends the MESH UUID in its 32-bit form, which ATT forbids, hides the service from every central.
     */
    val SERVICE: ByteArray = "4d4553484d4c4e4b8000000000000000".hexToByteArray()

    /** The capability characteristic: read, no encryption. */
    val CAPABILITY: ByteArray = "4d4553484d4c4e4b8001000000000001".hexToByteArray()

    /** The central-to-peripheral stream: write without response. */
    val TO_PERIPHERAL: ByteArray = "4d4553484d4c4e4b8001000000000002".hexToByteArray()

    /** The peripheral-to-central stream: notify. */
    val TO_CENTRAL: ByteArray = "4d4553484d4c4e4b8001000000000003".hexToByteArray()
}

/** A peer as iOS knows it: a remote [peripheral], equal by its identifier. */
internal class ApplePeer(
    val peripheral: CoreBluetoothPeripheral,
) : PeerHandle {
    override fun equals(other: Any?): Boolean = other is ApplePeer && other.peripheral.id == peripheral.id

    override fun hashCode(): Int = peripheral.id.hashCode()
}

/** A peer as iOS knows it when it connected to this peripheral: a remote central, by its identifier [id]. */
internal data class AppleCentralPeer(
    val id: String,
) : PeerHandle

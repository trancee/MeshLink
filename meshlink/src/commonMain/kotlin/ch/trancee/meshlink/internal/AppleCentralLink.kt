package ch.trancee.meshlink.internal

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * This node's link to a peripheral, as GATT client through a `CBCentralManager` (ADR 0010).
 * [open] connects, then discovers the MeshLink service and its characteristics; [readCapability]
 * reads the capability record and then subscribes to the peripheral's stream. Writes go without
 * response, waiting while `canSendWriteWithoutResponse` is false until
 * `peripheralIsReady(toSendWriteWithoutResponse:)`. Every request waits for the previous one's
 * callback, through [requests]. CoreBluetooth negotiates the ATT MTU by itself. [channels] opens
 * the link's L2CAP CoC channels.
 *
 * A connection attempt never times out in CoreBluetooth, so [open] cancels it after
 * [CONNECT_TIMEOUT_MILLIS], about when Android's stack gives up. CoreBluetooth callbacks name the
 * peripheral only, so a late callback for a cancelled connection reaches the next link to the same
 * peripheral; that link then fails, and the core connects again.
 */
internal class AppleCentralLink(
    private val bluetooth: CoreBluetooth,
    private val peripheral: CoreBluetoothPeripheral,
    retired: RetiredChannels,
    private val emit: (RadioEvent) -> Unit,
    private val closing: (AppleCentralLink) -> Unit,
) : StreamLink(ApplePeer(peripheral)),
    CentralLink {
    /** The link's requests, which the delegate callbacks answer. */
    val requests = AppleRequests { isClosed }
    private var opened = false

    /** Counts the moments the peripheral may take more writes, or the link closed. */
    private val wakeups = MutableStateFlow(0)

    /** The link's L2CAP CoC channels, which close with it. */
    val channels = AppleChannelOpener(bluetooth, peripheral, retired)

    override val attMtu: Int get() = bluetooth.maximumWriteLength(peripheral) + RadioPort.ATT_HEADER

    // Core Bluetooth doesn't expose the PHY.
    override val phy: RadioPhy? get() = null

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
        return failure?.let { RadioResult.Failed(it, platformCode) } ?: RadioResult.Ok(this)
    }

    private fun subscribeToCentral() = bluetooth.subscribe(peripheral, AppleGatt.TO_CENTRAL)

    override suspend fun readCapability(): RadioResult<ByteArray> {
        val record = requests.request(AppleRequest.READ) { bluetooth.read(peripheral, AppleGatt.CAPABILITY) }?.value
        val subscribed =
            record != null && requests.request(AppleRequest.SUBSCRIBE) { subscribeToCentral() } != null
        return when {
            subscribed -> RadioResult.Ok(record)
            isClosed -> RadioResult.Failed(RadioFailure.LINK_CLOSED)
            else -> RadioResult.Failed(RadioFailure.RADIO_ERROR)
        }
    }

    /** `peripheralIsReady(toSendWriteWithoutResponse:)`. */
    fun readyToWrite() {
        wakeups.value++
    }

    override suspend fun openChannel(psm: Int): RadioResult<RadioStream> = channels.open(psm)

    /** `CBPeripheral.readRSSI()`, answered by `didReadRSSI`. */
    override suspend fun readRssi(): RadioResult<Int> {
        val answer = requests.request(AppleRequest.RSSI) { bluetooth.readRssi(peripheral) }
        return when {
            answer != null -> RadioResult.Ok(answer.rssi)
            isClosed -> RadioResult.Failed(RadioFailure.LINK_CLOSED)
            else -> RadioResult.Failed(RadioFailure.RADIO_ERROR)
        }
    }

    override suspend fun send(chunk: ByteArray): Boolean {
        while (!isClosed) {
            val seen = wakeups.value
            if (bluetooth.canWrite(peripheral)) {
                return bluetooth.write(peripheral, AppleGatt.TO_PERIPHERAL, chunk)
            }
            wakeups.first { it != seen }
        }
        return false
    }

    override fun release() = bluetooth.cancel(peripheral)

    override fun closed() {
        requests.failAny()
        channels.close()
        wakeups.value++
        closing(this)
        if (opened) emit(RadioEvent.Disconnected(this))
    }

    private suspend fun establish(): RadioFailure? {
        val connected =
            withTimeoutOrNull(CONNECT_TIMEOUT_MILLIS) {
                requests.request(AppleRequest.CONNECT) { bluetooth.connect(peripheral) }
            }
        if (connected == null) return RadioFailure.PEER_UNREACHABLE
        val discovered =
            withTimeoutOrNull(NEGOTIATE_TIMEOUT_MILLIS) {
                val services =
                    requests.request(AppleRequest.DISCOVER_SERVICES) {
                        bluetooth.discoverServices(peripheral, AppleGatt.SERVICE)
                    }
                val hasService = services?.uuids.orEmpty().any { it.contentEquals(AppleGatt.SERVICE) }
                val characteristics =
                    if (hasService) {
                        requests.request(AppleRequest.DISCOVER_CHARACTERISTICS) {
                            bluetooth.discoverCharacteristics(peripheral, AppleGatt.SERVICE, CHARACTERISTICS)
                        }
                    } else {
                        null
                    }
                DiscoveryOutcome(services != null, hasService, characteristics)
            }
        return when {
            discovered == null -> {
                RadioFailure.TRANSIENT
            }

            isClosed || !discovered.servicesAnswered -> {
                RadioFailure.LINK_CLOSED
            }

            !discovered.hasService -> {
                RadioFailure.CAPABILITY_MISSING
            }

            discovered.characteristics == null -> {
                RadioFailure.LINK_CLOSED
            }

            !CHARACTERISTICS.all { wanted -> discovered.characteristics.uuids.any { it.contentEquals(wanted) } } -> {
                RadioFailure.CAPABILITY_MISSING
            }

            else -> {
                null
            }
        }
    }

    private class DiscoveryOutcome(
        val servicesAnswered: Boolean,
        val hasService: Boolean,
        val characteristics: AppleRequests.Answer?,
    )

    private companion object {
        const val NEGOTIATE_TIMEOUT_MILLIS = 30_000L
    }
}

/** The kind of CoreBluetooth request; only a callback of the same kind answers it. */
internal enum class AppleRequest { CONNECT, DISCOVER_SERVICES, DISCOVER_CHARACTERISTICS, READ, SUBSCRIBE, RSSI }

/**
 * One CoreBluetooth request at a time on a link: [request] starts one and waits until a delegate
 * callback of its [AppleRequest] kind calls [answer] or [fail], so a late callback of a cancelled
 * request answers no other kind. A link that is [closed] starts none.
 */
internal class AppleRequests(
    private val closed: () -> Boolean,
) {
    private val mutex = Mutex()
    private var pending: Pending? = null

    /** Starts one [kind] request with [action] and waits for its answer; null if it failed or the link closed. */
    suspend fun request(
        kind: AppleRequest,
        action: () -> Unit,
    ): Answer? =
        mutex.withLock {
            if (closed()) return null
            val request = Pending(kind, CompletableDeferred())
            pending = request
            try {
                action()
                request.answer.await()
            } finally {
                pending = null
            }
        }

    /**
     * Answers the pending [kind] request: `didConnect`, a discovery with [uuids], a read with
     * [value], a subscription, or an RSSI read with [rssi].
     */
    fun answer(
        kind: AppleRequest,
        value: ByteArray? = null,
        uuids: List<ByteArray> = emptyList(),
        rssi: Int = 0,
    ) {
        pending?.let { if (it.kind == kind) it.answer.complete(Answer(value, uuids, rssi)) }
    }

    /** Fails the pending [kind] request, as a callback with an error does. */
    fun fail(kind: AppleRequest) {
        pending?.let { if (it.kind == kind) it.answer.complete(null) }
    }

    /** Fails the pending request, whatever its kind, as the link closing does. */
    fun failAny() {
        pending?.let { it.answer.complete(null) }
    }

    private class Pending(
        val kind: AppleRequest,
        val answer: CompletableDeferred<Answer?>,
    )

    /** A callback's successful answer, with the value, UUIDs or RSSI it carried. */
    class Answer(
        val value: ByteArray?,
        val uuids: List<ByteArray>,
        val rssi: Int,
    )
}

private val CHARACTERISTICS = listOf(AppleGatt.CAPABILITY, AppleGatt.TO_PERIPHERAL, AppleGatt.TO_CENTRAL)

/** Whether these advertised `CBUUID.data` bytes are the MESH UUID, in its 32-bit or 128-bit form. */
internal fun ByteArray.isMesh(): Boolean = MESH_UUIDS.any { contentEquals(it) }

private val MESH_UUIDS = listOf(AppleGatt.MESH_SHORT, AppleGatt.MESH_FULL)

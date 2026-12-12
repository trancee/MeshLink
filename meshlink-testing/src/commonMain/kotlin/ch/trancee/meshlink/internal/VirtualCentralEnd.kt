package ch.trancee.meshlink.internal

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay

/** The central's end of a [VirtualConnection], which can read the peripheral's capability and the link's RSSI. */
internal class VirtualCentralEnd(
    private val air: VirtualAir,
    private val connection: VirtualConnection,
    private val local: VirtualRadio,
    remote: VirtualRadio,
    peer: PeerHandle,
) : VirtualLinkEnd(air, connection, local, remote, peer),
    TerminatingCentralLink {
    private val termination = CompletableDeferred<LinkTermination>()

    override suspend fun awaitTermination(): LinkTermination = termination.await()

    override fun terminated(transient: Boolean) {
        termination.complete(if (transient) LinkTermination.TRANSIENT else LinkTermination.NORMAL)
    }

    override suspend fun openChannel(psm: Int): RadioResult<RadioStream> {
        if (!local.coc) return RadioResult.Failed(RadioFailure.UNSUPPORTED)
        delay(air.latency())
        return when {
            closed -> {
                RadioResult.Failed(RadioFailure.LINK_CLOSED)
            }

            !remote.listening || remote.refuseChannels || psm != VirtualRadio.PSM -> {
                RadioResult.Failed(RadioFailure.RADIO_ERROR)
            }

            else -> {
                RadioResult.Ok(open())
            }
        }
    }

    private fun open(): RadioStream {
        val channel = VirtualChannel(air, connection)
        add(channel.centralEnd)
        connection.peripheralEnd.add(channel.peripheralEnd)
        remote.emit(RadioEvent.ChannelOpened(channel.peripheralEnd))
        return channel.centralEnd
    }

    override suspend fun readRssi(): RadioResult<Int> {
        delay(air.latency())
        return if (closed) RadioResult.Failed(RadioFailure.LINK_CLOSED) else RadioResult.Ok(air.rssi(local, remote))
    }

    override suspend fun readCapability(): RadioResult<ByteArray> {
        delay(air.latency())
        val record = remote.capability
        return when {
            closed -> RadioResult.Failed(RadioFailure.LINK_CLOSED)
            record == null -> RadioResult.Failed(RadioFailure.CAPABILITY_MISSING)
            else -> RadioResult.Ok(record.copyOf())
        }
    }
}

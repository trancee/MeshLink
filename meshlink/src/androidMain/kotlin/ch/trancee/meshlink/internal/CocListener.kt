package ch.trancee.meshlink.internal

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothServerSocket
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * Accepts the L2CAP CoC channels centrals open to this peripheral (spec "Bearer switch"). Android
 * 10 (API 29) added LE CoC; below it [listen] fails with [RadioFailure.UNSUPPORTED] (library rule
 * R3), so the node offers no channel. One server listens at a time, waiting for channels on [io];
 * each one accepted arrives through [emit] as [RadioEvent.ChannelOpened]. A server that fails closes
 * its accepted channels. Bluetooth turning off ([close]) closes every channel, including ones from
 * a stopped listener. Cancelling an active accept closes its listener and channels.
 */
internal class CocListener(
    private val adapter: BluetoothAdapter,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val openChannels: OpenChannels,
    private val emit: (RadioEvent) -> Unit,
) {
    private val lock = Any()
    private var current: Listening? = null
    private val accepted = ConcurrentHashMap<CocChannel, Listening>()

    /** Whether a server listens now. */
    val listening: Boolean get() = synchronized(lock) { current != null }

    /**
     * Listens on an unencrypted server (library rule R2) and returns its PSM, the same one if
     * already listening. Fails with [RadioFailure.RADIO_ERROR] if the stack refuses the server.
     */
    fun listen(): RadioResult<Int> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            synchronized(lock) {
                val opened = if (current == null) runCatching { adapter.listenUsingInsecureL2capChannel() } else null
                opened?.getOrNull()?.let { start(it, it.psm) }
                current?.let { RadioResult.Ok(it.psm) } ?: RadioResult.Failed(RadioFailure.RADIO_ERROR)
            }
        } else {
            RadioResult.Failed(RadioFailure.UNSUPPORTED)
        }

    /** Closes the server; accepted channels stay open. Does nothing if not listening. */
    fun stop() {
        synchronized(lock) { stopCurrent() }
    }

    /** Closes the server and every channel it accepted, as when Bluetooth turns off. */
    fun close() {
        synchronized(lock) {
            stopCurrent()
            accepted.keys.forEach { it.disconnect() }
        }
    }

    private fun stopCurrent() {
        val stopped = current ?: return
        current = null
        runCatching { stopped.server.close() }
    }

    private fun retire(expected: Listening) {
        synchronized(lock) {
            if (current !== expected) return
            stopCurrent()
            accepted.forEach { (channel, owner) -> if (owner === expected) channel.disconnect() }
        }
    }

    private fun start(
        server: BluetoothServerSocket,
        psm: Int,
    ) {
        val started = Listening(server, psm)
        current = started
        // Install cancellation cleanup before this listener can be stopped or the scope cancelled.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val accepting = launch(io) { accept(started) }
            try {
                accepting.join()
            } catch (cancelled: CancellationException) {
                // Cancelling a coroutine cannot abort a blocking accept; closing its server does.
                retire(started)
                throw cancelled
            }
        }
    }

    /** Accepts channels until [started] closes; failure retires only that listener. */
    private fun accept(started: Listening) {
        var socket = runCatching { started.server.accept() }.getOrNull()
        while (socket != null) {
            openChannels.opened()
            val channel =
                CocChannel(AndroidPeer(socket.remoteDevice), socket, io) {
                    accepted.remove(it)
                    openChannels.closed()
                }
            synchronized(lock) {
                if (current === started) {
                    accepted[channel] = started
                    emit(RadioEvent.ChannelOpened(channel))
                } else {
                    channel.disconnect()
                }
            }
            socket = runCatching { started.server.accept() }.getOrNull()
        }
        retire(started)
    }

    /** An open [server] and the [psm] the platform assigned it. */
    private class Listening(
        val server: BluetoothServerSocket,
        val psm: Int,
    )
}

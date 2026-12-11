@file:OptIn(ExperimentalForeignApi::class)

package ch.trancee.meshlink.internal

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreBluetooth.CBL2CAPChannel
import platform.CoreFoundation.CFReadStreamSetDispatchQueue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFWriteStreamSetDispatchQueue
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSInputStream
import platform.Foundation.NSOutputStream
import platform.Foundation.NSStream
import platform.Foundation.NSStreamDelegateProtocol
import platform.Foundation.NSStreamEvent
import platform.Foundation.NSStreamEventEndEncountered
import platform.Foundation.NSStreamEventErrorOccurred
import platform.Foundation.NSStreamEventHasBytesAvailable
import platform.Foundation.NSStreamEventHasSpaceAvailable
import platform.darwin.NSObject
import platform.darwin.dispatch_queue_t

/**
 * The thin layer over a `CBL2CAPChannel` (Constitution T3, `config/thin-adapters.txt`): each call
 * calls one `NSInputStream` or `NSOutputStream` method. Holding [channel] keeps it open. Both
 * streams deliver events directly on the CoreBluetooth radio [queue] via
 * `CFReadStreamSetDispatchQueue` / `CFWriteStreamSetDispatchQueue` (ticket 97), so every stream
 * call and delegate callback runs on one serial queue without touching the main run loop.
 */
internal class IosChannel private constructor(
    private val channel: CBL2CAPChannel,
    private val input: NSInputStream,
    private val output: NSOutputStream,
    override val peerId: String,
    private val queue: dispatch_queue_t,
) : CoreBluetoothChannel {
    private val streams = listOf<NSStream>(input, output)
    private var delegate: StreamDelegate? = null

    override val hasBytes: Boolean get() = input.hasBytesAvailable

    override val hasSpace: Boolean get() = output.hasSpaceAvailable

    override fun open(events: CoreBluetoothChannelEvents) {
        val handler = StreamDelegate(events)
        delegate = handler
        setDispatchQueues(queue)
        streams.forEach {
            it.delegate = handler
            it.open()
        }
    }

    override fun read(buffer: ByteArray): Int =
        buffer.usePinned { input.read(it.addressOf(0).reinterpret(), buffer.size.convert()).toInt() }

    override fun write(
        bytes: ByteArray,
        offset: Int,
    ): Int =
        bytes.usePinned {
            output.write(it.addressOf(offset).reinterpret(), (bytes.size - offset).convert()).toInt()
        }

    override fun close() {
        streams.forEach {
            it.delegate = null
            it.close()
        }
        setDispatchQueues(null)
        delegate = null
    }

    private fun setDispatchQueues(target: dispatch_queue_t) {
        CFBridgingRetain(input)?.let {
            CFReadStreamSetDispatchQueue(it.reinterpret(), target)
            CFRelease(it)
        }
        CFBridgingRetain(output)?.let {
            CFWriteStreamSetDispatchQueue(it.reinterpret(), target)
            CFRelease(it)
        }
    }

    companion object {
        /** Wraps [channel] if its streams and peer are still present; null if already torn down. */
        fun create(
            channel: CBL2CAPChannel,
            queue: dispatch_queue_t,
        ): IosChannel? {
            val input = channel.inputStream
            val output = channel.outputStream
            val peer = channel.peer
            return if (input != null && output != null && peer != null) {
                IosChannel(channel, input, output, peer.identifier.UUIDString, queue)
            } else {
                null
            }
        }
    }
}

/** Passes each stream event directly on to [events] on the stream's dispatch queue. */
private class StreamDelegate(
    private val events: CoreBluetoothChannelEvents,
) : NSObject(),
    NSStreamDelegateProtocol {
    override fun stream(
        aStream: NSStream,
        handleEvent: NSStreamEvent,
    ) = when (handleEvent) {
        NSStreamEventHasBytesAvailable -> events.readable()
        NSStreamEventHasSpaceAvailable -> events.writable()
        NSStreamEventEndEncountered, NSStreamEventErrorOccurred -> events.ended()
        else -> Unit
    }
}

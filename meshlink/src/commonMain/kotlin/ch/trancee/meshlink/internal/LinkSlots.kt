package ch.trancee.meshlink.internal

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The link slots of a node's [Links]: each bearer it dials or accepts holds one against the link
 * budget until it ends, which frees the slot for the [next] dial. The [views] free a link once the
 * node has held its whole budget for a while. Not thread-safe: runs on the node's serial dispatcher.
 */
internal class LinkSlots(
    private val scope: CoroutineScope,
    private val views: Views<*>,
    private val next: () -> Unit,
) {
    private val busy = mutableMapOf<PeerHandle, Int>()

    /** The slots held: links open, opening or being dialed. */
    val held: Int get() = busy.values.sum()

    /** Whether a link to [handle] holds a slot. */
    operator fun contains(handle: PeerHandle): Boolean = handle in busy

    /** Runs [block] for [handle], holding a slot until it ends. */
    fun track(
        handle: PeerHandle,
        block: suspend () -> Unit,
    ) {
        busy[handle] = (busy[handle] ?: 0) + 1
        views.held(held, scope)
        scope.launch {
            try {
                block()
            } finally {
                val left = busy.getValue(handle) - 1
                if (left == 0) busy.remove(handle) else busy[handle] = left
                views.held(held, scope)
            }
            next()
        }
    }
}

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

    // Handles a lost link dials again, until that dial opens a link or fails.
    private val redialing = mutableSetOf<PeerHandle>()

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

    /**
     * Dials [handle] again with [dial] after its link was lost, unless a dial for that loss is still
     * under way until [redialed]: a lost channel and the radio's transient disconnect report the same
     * loss, and a second dial to one peer shares the first's connection, whose peripheral drops the
     * second handshake.
     */
    fun redial(
        handle: PeerHandle,
        dial: suspend () -> Unit,
    ) {
        if (redialing.add(handle)) track(handle, dial)
    }

    /** The dial again to [handle] opened a link or failed, so a later loss dials again. */
    fun redialed(handle: PeerHandle) {
        redialing -= handle
    }
}

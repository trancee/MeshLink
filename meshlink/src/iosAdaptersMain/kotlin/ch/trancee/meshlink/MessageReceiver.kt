@file:OptIn(ExperimentalObjCRefinement::class)

package ch.trancee.meshlink

import ch.trancee.meshlink.internal.Inbox
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.coroutines.cancellation.CancellationException
import kotlin.experimental.ExperimentalObjCRefinement
import kotlin.native.ShouldRefineInSwift

/**
 * The Swift overlay's receive (ADR 0007): takes [MeshLink.messages] one call at a time, as the
 * inbox's only collector until [close]. [next] waits only before it takes a message, so a Swift
 * task cancelled while it waits takes nothing, and a message it took is returned even if the task
 * is cancelled after. Iterating the flow through SKIE instead could lose a message whose delivery
 * receipt already went: the flow hands it over a channel, which drops it when the receiving task
 * is cancelled after the hand-over. Swift sees it only as `__…`; apps use `receivedMessages`.
 */
public class MessageReceiver internal constructor(
    private val inbox: Inbox,
) {
    private val open = MutableStateFlow(true)

    init {
        inbox.claim()
    }

    /** The next message, waiting for one; null once the node closed or after [close]. */
    @ShouldRefineInSwift
    @Throws(CancellationException::class)
    public suspend fun next(): ReceivedMessage? = if (open.value) inbox.take() else null

    /** Lets another collector take messages; a second call does nothing. */
    @ShouldRefineInSwift
    public fun close() {
        if (open.compareAndSet(expect = true, update = false)) inbox.release()
    }
}

/**
 * Makes the caller the only collector of this node's messages, as collecting [MeshLink.messages]
 * does; throws [MeshLinkException.AlreadyCollected] while another collects. The Swift overlay's
 * `receivedMessages` uses it.
 */
@ShouldRefineInSwift
@Throws(MeshLinkException::class)
public fun MeshLink.messageReceiver(): MessageReceiver = MessageReceiver(inbox)

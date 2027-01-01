package ch.trancee.lab

import ch.trancee.meshlink.MeshLink
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.internal.LinkRole
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A link scenario of ticket 33: starts [node], waits for its first peer, then runs [exercise] with
 * it until [LinkRules.checkTime] or until [exercise] returns, and adds the failures [check] finds
 * while the node still runs. If [exercise] ran until the check, the node keeps running to the end
 * of the run, so the peer's check never sees this node stop. [watch] and, unless [collectsInbox] is
 * false, [traffic] collect from before the start.
 */
internal abstract class LinkScenario(
    protected val node: MeshLink,
    protected val args: LabArgs,
    protected val recorder: Recorder,
) {
    protected val failures = mutableListOf<String>()
    protected val watch = LinkWatch(node, recorder)
    protected val traffic = Traffic(node, recorder)

    /** Whether [traffic] collects the inbox for the whole run; a scenario that drains it itself says no. */
    protected open val collectsInbox: Boolean get() = true

    /** This node's role on the link, `null` before it opened. */
    protected var role: LinkRole? = null
        private set

    /** Runs the scenario and returns why it failed; empty if it passed. */
    suspend fun run(): List<String> {
        coroutineScope {
            launch { watch.events() }
            launch { watch.peers() }
            if (collectsInbox) launch { traffic.inbox() }
            node.restrictedLinkRole = args.role
            prepare()
            node.start()
            var peer: NodeId? = null
            val finished =
                withTimeoutOrNull(LinkRules.checkTime(args.duration)) {
                    val linked =
                        node.peers
                            .first { it.isNotEmpty() }
                            .first()
                            .nodeId
                    peer = linked
                    linked(linked)
                    exercise(linked)
                }
            val linked = peer
            if (linked == null) failures += "no peer linked" else check(linked)
            if (finished == null) delay(args.duration - recorder.elapsed)
            coroutineContext.cancelChildren()
        }
        return failures
    }

    /** Sets up the node before it starts; nothing by default. */
    protected open suspend fun prepare() = Unit

    /** Runs the scenario with [peer] until [LinkRules.checkTime] or until it is done. */
    protected abstract suspend fun CoroutineScope.exercise(peer: NodeId)

    /** Adds the failures of the run with [peer], after [exercise]. */
    protected abstract suspend fun check(peer: NodeId)

    /** Records [event] with the role this node linked in, `null` before the link. */
    protected fun record(
        event: String,
        vararg fields: Pair<String, Any?>,
    ) = recorder.record(event, *fields, "role" to role?.name?.lowercase())

    private fun linked(peer: NodeId) {
        role = node.linkRoles[peer]
        watch.peer = peer
        record("link", "peer_node" to peer.toString().take(SHORT_NODE_ID))
        if (args.role != null && role != args.role) failures += "linked as $role, not ${args.role}"
    }

    private companion object {
        const val SHORT_NODE_ID = 16
    }
}

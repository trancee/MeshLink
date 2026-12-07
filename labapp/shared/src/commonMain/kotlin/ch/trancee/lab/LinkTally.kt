package ch.trancee.lab

import ch.trancee.meshlink.DiagnosticEvent.LinkClosed

/**
 * The links a link scenario counts (ticket 33, owner rule A). When two phones link both ways at
 * once, the spec keeps one link and closes the other as [LinkClosed.Reason.DuplicateLink]; that
 * collapse counts neither as an open nor as a close, so [opened] holds the links kept.
 */
internal class LinkTally {
    var opened = 0
        private set
    var closed = 0
        private set

    fun opened(count: Int) {
        opened += count
    }

    fun closed(
        reason: LinkClosed.Reason,
        count: Int,
    ) {
        if (reason == LinkClosed.Reason.DuplicateLink) opened -= count else closed += count
    }
}

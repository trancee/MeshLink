package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DiagnosticEvent

/**
 * How a session's links open: by [policy]'s hellos, or by [handshakes] in a secured profile; with
 * [coc], a central moves each link it opens to a peer that offers a PSM to L2CAP CoC; a link to a
 * peer [allowlist] refuses closes once its peer is known; [labControls] holds what the lab forces on
 * them. They report to [diagnostics].
 */
internal class LinkAdmission(
    val policy: LinkPolicy,
    val handshakes: Handshakes?,
    val coc: Boolean,
    /** The hub the session's links report diagnostics to. */
    val diagnostics: DiagnosticsHub,
    val allowlist: LinkAllowlist,
    val labControls: LinkLabControls,
)

// The version selected from [record], with the record; a record offering no version this node
// supports is reported to [diagnostics].
internal fun LinkPolicy.select(
    record: CapabilityRecord,
    diagnostics: DiagnosticsHub,
): Pair<Int, CapabilityRecord>? {
    val version = selectVersion(record)
    if (version == null) diagnostics.report(DiagnosticEvent.ProtocolVersionRejected(record.versions.max()))
    return version?.let { it to record }
}

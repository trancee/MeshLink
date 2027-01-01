package ch.trancee.lab

import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.internal.LinkRole
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** A lab profile name (ADR 0007 decision 5) and the security profile it runs. */
internal enum class LabProfile(
    val label: String,
    val securityProfile: SecurityProfile,
) {
    UNSECURED("unsecured", SecurityProfile.Unsecured),
    CLASSICAL("classical", SecurityProfile.Classical),
    POST_QUANTUM("post-quantum", SecurityProfile.PostQuantum),
}

/**
 * The launch arguments of one lab run, parsed from `key=value` tokens by [parse].
 *
 * @throws LabArgsException naming the first argument that is invalid.
 */
internal class LabArgs private constructor(
    values: Map<String, String>,
    val run: String,
) {
    val scenario: String =
        values["scenario"].let { name ->
            argument(name != null && name in SCENARIOS) { "scenario must be one of $SCENARIOS, not $name" }
            name
        }

    /** The link role this node is restricted to, or `null` for either. */
    val role: LinkRole? =
        (values["role"] ?: "any").let { name ->
            argument(name in ROLES) { "role must be one of ${ROLES.keys}, not $name" }
            ROLES.getValue(name)
        }

    /** The lab alias of the other phone; recorded, never resolved. */
    val peer: String = values["peer"] ?: "unknown"

    val mesh: String = values["mesh"] ?: "meshlink-lab"

    val profile: LabProfile =
        (values["profile"] ?: LabProfile.UNSECURED.label).let { name ->
            val profile = LabProfile.entries.firstOrNull { it.label == name }
            argument(profile != null) { "profile must be one of ${LabProfile.entries.map { it.label }}, not $name" }
            profile
        }

    /** The 32-byte key of a gated mesh, from 64 hex digits, or `null` for an open mesh. */
    val meshKey: ByteArray? =
        values["meshkey"]?.let { hex ->
            argument(profile != LabProfile.UNSECURED) { "meshkey needs a secured profile" }
            argument(hex.length == MESH_KEY_HEX_DIGITS && hex.all { it in HEX_DIGITS }) {
                "meshkey must be $MESH_KEY_HEX_DIGITS lowercase hex digits"
            }
            hex.chunked(2).map { it.toInt(radix = 16).toByte() }.toByteArray()
        }

    /** Whether the node stays on GATT: `bearer=gatt` turns the L2CAP CoC upgrade off. */
    val gattOnly: Boolean =
        (values["bearer"] ?: "any").let { name ->
            argument(name in BEARERS) { "bearer must be one of $BEARERS, not $name" }
            name == GATT
        }

    /** The bearer a `link-coc` run expects its link to end on: `coc` where both phones support it, else `gatt`. */
    val expectedBearer: String =
        (values["expect"] ?: COC).let { name ->
            argument(name in EXPECTED_BEARERS) { "expect must be one of $EXPECTED_BEARERS, not $name" }
            name
        }

    /**
     * Whether this phone is the one that stops: after the last `link-proximity` phase, 20 times in
     * `link-stop`, the one that interrupts the CoC upgrade in `link-coc-interrupt`, the receiver
     * that drains its inbox only at refusals in `inbox-full`, or the receiver that withholds its
     * credit grants in `link-fragment-break`.
     */
    val leaves: Boolean =
        (values["leaves"] ?: "0").let { flag ->
            argument(flag in FLAGS) { "leaves must be one of $FLAGS, not $flag" }
            flag == "1"
        }

    /**
     * The NodeIds of a `mesh-line-*` run's phones in line order, or of a `fleet-smoke` run's phones, each
     * 64 lowercase hex digits joined by `-` (Android receives every argument in one comma-separated
     * extra); empty for every other scenario.
     */
    val line: List<String> =
        values["line"]?.split(LINE_SEPARATOR).orEmpty().also { line ->
            val needed = scenario in MESH_LINES || scenario == FLEET_SMOKE
            argument(line.isNotEmpty() == needed) { "line goes with $MESH_LINES and $FLEET_SMOKE only" }
            val phones = if (scenario == FLEET_SMOKE) FleetRules.PHONES else LINE_PHONES
            argument(line.isEmpty() || line.size in phones) { "line must name $phones NodeIds" }
            argument(scenario != MESH_LINE_STORE || line.size in LineRules.STORE_PHONES) {
                "$MESH_LINE_STORE needs ${LineRules.STORE_PHONES} NodeIds in line"
            }
            argument(line.all { it.length == NODE_ID_HEX_DIGITS && it.all { digit -> digit in HEX_DIGITS } }) {
                "line must hold NodeIds of $NODE_ID_HEX_DIGITS lowercase hex digits"
            }
            argument(line.toSet().size == line.size) { "line names a NodeId twice" }
        }

    /** This phone's index in [line]. */
    val position: Int =
        values["position"].let { text ->
            val index = text?.toIntOrNull()
            argument((text == null) == line.isEmpty()) { "position goes with line" }
            argument(text == null || (index != null && index in line.indices)) { "position must be in ${line.indices}" }
            index ?: 0
        }

    val duration: Duration =
        (values["duration"] ?: "$DEFAULT_DURATION_SECONDS").toIntOrNull().let { seconds ->
            argument(seconds != null && seconds in DURATION_SECONDS) { "duration must be seconds in $DURATION_SECONDS" }
            seconds.seconds
        }

    companion object {
        const val DIRECT_MESSAGE = "direct-message"
        const val CRYPTO_BENCH = "crypto-bench"
        const val LINK_ROTATION = "link-rotation"
        const val LINK_FRAGMENTS = "link-fragments"
        const val LINK_REKEY = "link-rekey"
        const val LINK_COC = "link-coc"
        const val LINK_PHY = "link-phy"
        const val LINK_CREDIT = "link-credit"
        const val LINK_PROXIMITY = "link-proximity"
        const val LINK_STOP = "link-stop"
        const val LINK_COC_INTERRUPT = "link-coc-interrupt"
        const val INBOX_FULL = "inbox-full"
        const val LINK_FRAGMENT_BREAK = "link-fragment-break"
        const val SWIFT_TASK_COLLECTION = "swift-task-collection"
        const val WHOAMI = "whoami"
        const val MESH_LINE_UNICAST = "mesh-line-unicast"
        const val MESH_LINE_BROADCAST = "mesh-line-broadcast"
        const val MESH_LINE_CHURN = "mesh-line-churn"
        const val MESH_LINE_STORE = "mesh-line-store"
        val MESH_LINES = listOf(MESH_LINE_UNICAST, MESH_LINE_BROADCAST, MESH_LINE_CHURN, MESH_LINE_STORE)
        const val FLEET_SMOKE = "fleet-smoke"
        const val COC = "coc"
        const val GATT = "gatt"
        private val SCENARIOS =
            listOf(
                DIRECT_MESSAGE,
                CRYPTO_BENCH,
                LINK_ROTATION,
                LINK_FRAGMENTS,
                LINK_REKEY,
                LINK_COC,
                LINK_PHY,
                LINK_CREDIT,
                LINK_PROXIMITY,
                LINK_STOP,
                LINK_COC_INTERRUPT,
                INBOX_FULL,
                LINK_FRAGMENT_BREAK,
                SWIFT_TASK_COLLECTION,
                WHOAMI,
            ) + MESH_LINES + FLEET_SMOKE
        private val BEARERS = listOf("any", GATT)
        private val EXPECTED_BEARERS = listOf(COC, GATT)
        private val FLAGS = listOf("0", "1")
        private val KEYS =
            setOf(
                "scenario",
                "role",
                "peer",
                "mesh",
                "profile",
                "meshkey",
                "run",
                "duration",
                "bearer",
                "expect",
                "leaves",
                "line",
                "position",
            )
        private const val MESH_KEY_HEX_DIGITS = 64
        private const val NODE_ID_HEX_DIGITS = 64
        private val LINE_PHONES = 2..8
        private const val LINE_SEPARATOR = "-"
        private const val HEX_DIGITS = "0123456789abcdef"
        private val RUN_ID = Regex("[A-Za-z0-9._-]{1,64}")
        private val ROLES = mapOf("any" to null, "central" to LinkRole.CENTRAL, "peripheral" to LinkRole.PERIPHERAL)
        private val DURATION_SECONDS = 5..7_200
        private const val DEFAULT_DURATION_SECONDS = 60

        /**
         * Parses the `key=value` [tokens]; tokens without `=` or starting with `-` (the executable,
         * platform flags) are ignored.
         *
         * @throws LabArgsException naming the first argument that is missing, unknown or invalid.
         */
        fun parse(tokens: List<String>): LabArgs {
            val values = pairs(tokens)
            argument(values.keys.all { it in KEYS }) { "unknown argument ${(values.keys - KEYS).sorted()}" }
            val run = runId(tokens)
            argument(run != null) { "run must match ${RUN_ID.pattern}" }
            return LabArgs(values, run)
        }

        /** The valid `run` argument of [tokens], or `null`: where a run that fails to parse records why. */
        fun runId(tokens: List<String>): String? = pairs(tokens)["run"]?.takeIf { RUN_ID.matches(it) }

        private fun pairs(tokens: List<String>): Map<String, String> =
            tokens
                .filter { '=' in it && !it.startsWith("-") }
                .associate { it.substringBefore('=') to it.substringAfter('=') }
    }
}

/** A launch argument is missing, unknown or invalid. */
internal class LabArgsException(
    message: String,
) : IllegalArgumentException(message)

@OptIn(kotlin.contracts.ExperimentalContracts::class)
private inline fun argument(
    valid: Boolean,
    message: () -> String,
) {
    kotlin.contracts.contract { returns() implies valid }
    if (!valid) throw LabArgsException(message())
}

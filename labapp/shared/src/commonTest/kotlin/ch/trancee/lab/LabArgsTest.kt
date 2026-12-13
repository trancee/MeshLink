package ch.trancee.lab

import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.internal.LinkRole
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class LabArgsTest {
    @Test
    fun parsesEveryArgumentAndIgnoresTheExecutableAndFlags() {
        val tokens =
            listOf(
                "/app/LabHost",
                "-NSDoubleLocalizedStrings",
                "-AppleTextDirection=NO",
                "scenario=direct-message",
                "role=peripheral",
                "peer=ip15",
                "mesh=lab-7",
                "profile=unsecured",
                "run=r-1",
                "duration=90",
            )

        val args = LabArgs.parse(tokens)

        assertEquals("direct-message", args.scenario)
        assertEquals(LinkRole.PERIPHERAL, args.role)
        assertEquals("ip15", args.peer)
        assertEquals("lab-7", args.mesh)
        assertEquals(LabProfile.UNSECURED, args.profile)
        assertEquals("r-1", args.run)
        assertEquals(90.seconds, args.duration)
    }

    @Test
    fun defaultsToEitherRoleTheUnsecuredProfileAndSixtySeconds() {
        val args = LabArgs.parse(listOf("scenario=direct-message", "run=r"))

        assertNull(args.role)
        assertEquals(LabProfile.UNSECURED, args.profile)
        assertEquals(60.seconds, args.duration)
    }

    @Test
    fun eachProfileNameSelectsItsSecurityProfile() {
        val profiles =
            listOf("unsecured", "classical", "post-quantum").map { name ->
                LabArgs.parse(listOf("scenario=direct-message", "run=r", "profile=$name")).profile.securityProfile
            }

        assertEquals(
            listOf(SecurityProfile.Unsecured, SecurityProfile.Classical, SecurityProfile.PostQuantum),
            profiles,
        )
    }

    @Test
    fun aMeshKeyIsReadFromItsHexForASecuredProfile() {
        val tokens = listOf("scenario=direct-message", "run=r", "profile=classical", "meshkey=${"0f".repeat(32)}")

        val args = LabArgs.parse(tokens)

        assertContentEquals(ByteArray(32) { 0x0f }, args.meshKey)
    }

    @Test
    fun anOpenMeshHasNoMeshKey() {
        assertNull(LabArgs.parse(listOf("scenario=direct-message", "run=r", "profile=classical")).meshKey)
    }

    @Test
    fun theCryptoBenchScenarioNeedsNoPeer() {
        val args = LabArgs.parse(listOf("scenario=crypto-bench", "run=r"))

        assertEquals(LabArgs.CRYPTO_BENCH, args.scenario)
    }

    @Test
    fun aLinkScenarioReadsItsBearerExpectationAndLeaverAndRunsUpToTwoHours() {
        val tokens =
            listOf("scenario=link-coc", "run=r", "bearer=gatt", "expect=gatt", "leaves=1", "duration=7200")

        val args = LabArgs.parse(tokens)

        assertEquals(LabArgs.LINK_COC, args.scenario)
        assertTrue(args.gattOnly)
        assertEquals(LabArgs.GATT, args.expectedBearer)
        assertTrue(args.leaves)
        assertEquals(7_200.seconds, args.duration)
    }

    @Test
    fun aLinkScenarioDefaultsToEitherBearerExpectsCocAndStays() {
        val args = LabArgs.parse(listOf("scenario=link-proximity", "run=r"))

        assertFalse(args.gattOnly)
        assertEquals(LabArgs.COC, args.expectedBearer)
        assertFalse(args.leaves)
    }

    @Test
    fun rejectsUnknownMissingOrInvalidArguments() {
        val invalid =
            listOf(
                listOf("scenario=direct-message", "run=r", "theme=dark"),
                listOf("scenario=direct-message"),
                listOf("scenario=direct-message", "run=../escape"),
                listOf("scenario=broadcast", "run=r"),
                listOf("scenario=direct-message", "run=r", "role=both"),
                listOf("scenario=direct-message", "run=r", "profile=none"),
                listOf("scenario=direct-message", "run=r", "duration=4"),
                listOf("scenario=direct-message", "run=r", "duration=7201"),
                listOf("scenario=link-coc", "run=r", "bearer=coc"),
                listOf("scenario=link-coc", "run=r", "expect=any"),
                listOf("scenario=link-proximity", "run=r", "leaves=yes"),
                listOf("scenario=direct-message", "run=r", "duration=soon"),
                listOf("scenario=direct-message", "run=r", "profile=classical", "meshkey=0f"),
                listOf("scenario=direct-message", "run=r", "profile=classical", "meshkey=${"zz".repeat(32)}"),
                listOf("scenario=direct-message", "run=r", "profile=unsecured", "meshkey=${"0f".repeat(32)}"),
                listOf("scenario=mesh-line-unicast", "run=r"),
                listOf("scenario=direct-message", "run=r", "line=$FIRST_NODE-$SECOND_NODE", "position=0"),
                listOf("scenario=mesh-line-unicast", "run=r", "line=$FIRST_NODE", "position=0"),
                listOf(
                    "scenario=mesh-line-unicast",
                    "run=r",
                    "line=$FIRST_NODE-${FIRST_NODE.uppercase()}",
                    "position=0",
                ),
                listOf("scenario=mesh-line-unicast", "run=r", "line=$FIRST_NODE-${FIRST_NODE}0", "position=0"),
                listOf("scenario=mesh-line-unicast", "run=r", "line=$FIRST_NODE-$FIRST_NODE", "position=0"),
                listOf(
                    "scenario=mesh-line-unicast",
                    "run=r",
                    "line=${List(9) { "$it".repeat(64) }.joinToString("-")}",
                    "position=0",
                ),
                listOf("scenario=mesh-line-unicast", "run=r", "line=$FIRST_NODE-$SECOND_NODE"),
                listOf("scenario=mesh-line-unicast", "run=r", "line=$FIRST_NODE-$SECOND_NODE", "position=2"),
                listOf("scenario=mesh-line-unicast", "run=r", "line=$FIRST_NODE-$SECOND_NODE", "position=first"),
                listOf("scenario=direct-message", "run=r", "position=0"),
                listOf("scenario=mesh-line-store", "run=r", "line=$FIRST_NODE-$SECOND_NODE-$THIRD_NODE", "position=0"),
            )

        invalid.forEach { tokens -> assertFailsWith<LabArgsException>(tokens.toString()) { LabArgs.parse(tokens) } }
    }

    @Test
    fun aMeshLineReadsItsLineAndThisPhonesPosition() {
        val line = "line=$FIRST_NODE-$SECOND_NODE-$THIRD_NODE"

        val args = LabArgs.parse(listOf("scenario=mesh-line-churn", "run=r", line, "position=2"))

        assertEquals(listOf(FIRST_NODE, SECOND_NODE, THIRD_NODE), args.line)
        assertEquals(2, args.position)
    }

    @Test
    fun aFleetReadsUpToSixtyFourPhonesButNoMore() {
        val phones = List(64) { it.toString(16).padStart(64, '0') }

        val args = LabArgs.parse(fleet(phones, position = 63))

        assertEquals(phones, args.line)
        assertEquals(63, args.position)
        assertFailsWith<LabArgsException> { LabArgs.parse(fleet(phones + "f".repeat(64), position = 0)) }
        assertFailsWith<LabArgsException> { LabArgs.parse(listOf("scenario=fleet-smoke", "run=r")) }
    }

    private fun fleet(
        phones: List<String>,
        position: Int,
    ) = listOf("scenario=fleet-smoke", "run=r", "line=${phones.joinToString("-")}", "position=$position")

    @Test
    fun runIdIsReadEvenWhenOtherArgumentsAreInvalid() {
        assertEquals("r", LabArgs.runId(listOf("run=r", "scenario=broadcast")))
        assertNull(LabArgs.runId(listOf("run=a/b")))
    }
}

private val FIRST_NODE = "a".repeat(64)
private val SECOND_NODE = "b".repeat(64)
private val THIRD_NODE = "0123456789abcdef".repeat(4)

package ch.trancee.meshlink.internal

import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.crypto.sodium.SodiumCryptoProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** When a scanner first heard each candidate, and whether it knows the candidate's peer (bridge rule). */
@OptIn(ExperimentalCoroutinesApi::class)
class ScannerCandidateTest {
    private val bluetooth = FakeCoreBluetooth()
    private val radio = AppleRadio(bluetooth) {}.also { bluetooth.events = FakeEvents(it.delegates) }
    private val peripheral = FakePeripheral("A")
    private val discovery = Discovery(SodiumCryptoProvider, MESH_ID, WireProfile.UNSECURED)

    // The peers' own discovery: the scanner's treats the latest payload it made as its own.
    private val peers = Discovery(SodiumCryptoProvider, MESH_ID, WireProfile.UNSECURED)

    @Test
    fun aCandidateKeepsWhenItWasFirstHeardUntilItsIdentifierChangesOrItGoesUnheardForAMinute() =
        runTest {
            // Arrange
            val scanner = scanner(null)
            val first = peers.advertisement(EPOCH)
            val second = peers.advertisement(EPOCH)
            val since = mutableListOf<Long>()
            val sightAt = { at: Long, payload: ByteArray? ->
                advanceTimeBy(at - testScheduler.currentTime)
                runCurrent()
                bluetooth.events.discovered(peripheral, listOfNotNull(payload), rssi = RSSI)
                runCurrent()
                since +=
                    scanner.candidates.value
                        .getValue(ApplePeer(peripheral))
                        .since
            }

            // Act: sightings arrive only in the scan windows, 4 s of every 8 s.
            sightAt(FIRST, first)
            sightAt(KEPT, first)
            sightAt(KEPT + GAP_MILLIS - 1, first)
            sightAt(RESET, first)
            sightAt(RESET + 1, second)
            sightAt(RESET + 2, null)
            sightAt(RESET + 3, second)

            // Assert
            assertEquals(listOf(FIRST, FIRST, FIRST, RESET, RESET + 1, RESET + 2, RESET + 3), since)
        }

    @Test
    fun aCandidatesSignalIsSmoothedAcrossSightingsAndRestartsWithItsFirstHeardTime() =
        runTest {
            // Arrange
            val scanner = scanner(null)
            val first = peers.advertisement(EPOCH)
            val second = peers.advertisement(EPOCH)
            val heard = mutableListOf<Pair<Long, Double>>()
            val sightAt = { at: Long, payload: ByteArray?, rssi: Int ->
                advanceTimeBy(at - testScheduler.currentTime)
                runCurrent()
                bluetooth.events.discovered(peripheral, listOfNotNull(payload), rssi = rssi)
                runCurrent()
                val candidate = scanner.candidates.value.getValue(ApplePeer(peripheral))
                heard += candidate.since to candidate.rssi
            }

            // Act
            sightAt(FIRST, first, -60)
            sightAt(FIRST + 1, first, -80)
            sightAt(FIRST + 2, first, -40)
            sightAt(FIRST + 3, second, -70)
            sightAt(AFTER_GAP, second, -50)
            sightAt(RESET, null, -90)
            sightAt(RESET + 1, null, -50)

            // Assert
            val expected =
                listOf(
                    FIRST to -60.0,
                    FIRST to -65.0,
                    FIRST to -58.75,
                    FIRST + 3 to -70.0,
                    AFTER_GAP to -50.0,
                    RESET to -90.0,
                    RESET to -80.0,
                )
            assertEquals(expected, heard)
        }

    @Test
    fun aNewAddressCarryingACandidatesIdentifierReplacesTheOldAddressAndKeepsWhenItWasFirstHeard() =
        runTest {
            // Arrange
            val scanner = scanner(null)
            val moved = FakePeripheral("B")
            val payload = peers.advertisement(EPOCH)
            advanceTimeBy(FIRST)
            bluetooth.events.discovered(peripheral, listOf(payload), rssi = RSSI)
            runCurrent()

            // Act
            advanceTimeBy(1)
            bluetooth.events.discovered(moved, listOf(payload), rssi = RSSI)
            runCurrent()

            // Assert
            val candidates = scanner.candidates.value
            assertEquals(setOf(ApplePeer(moved)), candidates.keys)
            assertEquals(FIRST, candidates.getValue(ApplePeer(moved)).since)
        }

    @Test
    fun aSightingWithAnIdentifierKeepsACandidateWithoutOne() =
        runTest {
            // Arrange
            val scanner = scanner(null)
            val identified = FakePeripheral("B")
            advanceTimeBy(FIRST)
            bluetooth.events.discovered(peripheral, emptyList(), rssi = RSSI)
            runCurrent()

            // Act
            advanceTimeBy(1)
            bluetooth.events.discovered(identified, listOf(peers.advertisement(EPOCH)), rssi = RSSI)
            runCurrent()

            // Assert
            assertEquals(setOf(ApplePeer(peripheral), ApplePeer(identified)), scanner.candidates.value.keys)
        }

    @Test
    fun aCandidateWhoseResolvableTagResolvesIsKnownAndAStrangerIsNot() =
        runTest {
            // Arrange
            val key = ByteArray(ResolvingKey.KEY_LENGTH) { 7 }
            val keys = ResolvingKeys(SodiumCryptoProvider, WALL_START_MILLIS)
            val notAfter = (WALL_START_MILLIS / MILLIS + DAY_SECONDS).toUInt()
            keys.learn(NodeId(ByteArray(NODE_ID_LENGTH) { 1 }), ResolvingKey(key, notAfter), WALL_START_MILLIS)
            val scanner = scanner(keys)
            val stranger = FakePeripheral("B")

            // Act
            advanceTimeBy(1_000)
            bluetooth.events.discovered(peripheral, listOf(peers.advertisement(EPOCH, key)), rssi = RSSI)
            bluetooth.events.discovered(stranger, listOf(peers.advertisement(EPOCH)), rssi = RSSI)
            runCurrent()

            // Assert
            val candidates = scanner.candidates.value
            val known = listOf(peripheral, stranger).map { candidates.getValue(ApplePeer(it)).known }
            assertEquals(listOf(true, false), known)
        }

    @Test
    fun anIdentifierlessCandidateUnheardForTenMinutesIsForgottenAtTheNextSighting() =
        runTest {
            // Arrange
            val scanner = scanner(null)
            val other = FakePeripheral("B")
            advanceTimeBy(FIRST)
            bluetooth.events.discovered(peripheral, emptyList(), rssi = RSSI)
            runCurrent()

            // Act
            advanceTimeBy(FORGOTTEN - FIRST)
            bluetooth.events.discovered(other, emptyList(), rssi = RSSI)
            runCurrent()

            // Assert
            assertEquals(setOf(ApplePeer(other)), scanner.candidates.value.keys)
        }

    @Test
    fun aScannerKeepsAtMostTheCapOfCandidatesAndForgetsTheLeastRecentlyHeard() =
        runTest {
            // Arrange
            val scanner = scanner(null)
            val sighted = List(CANDIDATES_MAX + 1) { FakePeripheral("P$it") }
            advanceTimeBy(FIRST)

            // Act
            sighted.forEach {
                bluetooth.events.discovered(it, emptyList(), rssi = RSSI)
                runCurrent()
                advanceTimeBy(1)
            }

            // Assert
            assertEquals(sighted.drop(1).map(::ApplePeer).toSet(), scanner.candidates.value.keys)
        }

    @Test
    fun aScannerKeepsAtMostTheCapOfStaleAddressesAndForgetsTheLeastRecentlySeen() =
        runTest {
            // Arrange
            val scanner = scanner(null)
            val stale = List(STALE_MAX + 1) { FakePeripheral("S$it") }
            advanceTimeBy(FIRST)
            stale.forEach {
                scanner.vet(ApplePeer(it), null)
                advanceTimeBy(1)
            }

            // Act
            listOf(stale.first(), stale.last()).forEach {
                bluetooth.events.discovered(it, emptyList(), rssi = RSSI)
                runCurrent()
            }

            // Assert
            assertEquals(setOf(ApplePeer(stale.first())), scanner.candidates.value.keys)
        }

    /** A central scanner of this test's mesh that resolves tags with [keys], running from now on. */
    private fun TestScope.scanner(keys: ResolvingKeys?): Scanner {
        val clock = SchedulerClock(this)
        val scanner = Scanner(radio, clock, SeededRandom(1L), discovery)
        backgroundScope.launch(StandardTestDispatcher(testScheduler)) {
            val recognition = Recognition(keys, NeighborLists(clock, backgroundScope) {}) { emptyMap() }
            scanner.run(LinkRole.CENTRAL, recognition, coc = false, onLinkEvent = {}, onSighting = { _, _, _ -> })
        }
        runCurrent()
        return scanner
    }

    /** The test scheduler's time, on a wall clock that starts at [WALL_START_MILLIS]. */
    private class SchedulerClock(
        private val scope: TestScope,
    ) : Clock {
        override fun monotonicMillis(): Long = scope.testScheduler.currentTime

        override fun wallClockMillis(): Long = WALL_START_MILLIS + scope.testScheduler.currentTime
    }

    private companion object {
        val MESH_ID = "Festival".encodeToByteArray()

        /** 2026-01-01T00:00:00Z, the start of an epoch. */
        const val WALL_START_MILLIS = 1_767_225_600_000L
        const val MILLIS = 1_000L
        val EPOCH = Derivations.epoch(WALL_START_MILLIS / MILLIS)

        /** How long a candidate may go unheard and keep when it was first heard. */
        const val GAP_MILLIS = 60_000L
        const val FIRST = 1_000L
        const val KEPT = 56_000L

        /** A gap of one more than [GAP_MILLIS] after `KEPT + GAP_MILLIS - 1`, in a scan window again. */
        const val RESET = KEPT + 2 * GAP_MILLIS
        const val DAY_SECONDS = 86_400L
        const val NODE_ID_LENGTH = 32
        const val RSSI = -60

        /** The first scan window over [GAP_MILLIS] after `FIRST + 3`. */
        const val AFTER_GAP = 64_000L

        /** One millisecond past 10 minutes after [FIRST], in a scan window. */
        const val FORGOTTEN = FIRST + 600_001L

        /** How many candidates, and how many stale addresses, a scanner keeps. */
        const val CANDIDATES_MAX = 256
        const val STALE_MAX = 256
    }
}

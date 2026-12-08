package ch.trancee.lab

import ch.trancee.meshlink.DiagnosticEvent.LinkClosed
import ch.trancee.meshlink.ProximityBucket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds

class LinkRulesTest {
    @Test
    fun eachPhaseTakesTheMostCommonBucketOfItsLastThirtySeconds() {
        val samples =
            listOf(
                10.seconds to ProximityBucket.Far,
                62.seconds to ProximityBucket.Immediate,
                64.seconds to ProximityBucket.Immediate,
                66.seconds to ProximityBucket.Near,
                150.seconds to ProximityBucket.Near,
                152.seconds to ProximityBucket.Far,
                90.seconds to ProximityBucket.Immediate,
            )

        val buckets = LinkRules.phaseBuckets(samples)

        assertEquals(listOf(ProximityBucket.Immediate, ProximityBucket.Near, null), buckets)
    }

    @Test
    fun eachPhaseTakesTheMedianRssiOfItsLastThirtySeconds() {
        val samples =
            listOf(
                10.seconds to -90.0,
                62.seconds to -40.0,
                64.seconds to -25.0,
                66.seconds to -42.0,
                150.seconds to -60.0,
                90.seconds to -99.0,
            )

        val medians = LinkRules.phaseRssi(samples)

        assertEquals(listOf(-40.0, -60.0, null), medians)
    }

    @Test
    fun eachPhaseMustReadAtLeastFiveDecibelsBelowTheOneBefore() {
        val failures = LinkRules.orderingFailures(listOf(-62.0, -69.5, -73.0))
        val missing = LinkRules.orderingFailures(listOf(-40.0, null, -80.0))

        assertEquals(listOf("the 8 m median -73.0 dBm is not 5 dB below the 2 m median -69.5 dBm"), failures)
        assertEquals(listOf("no RSSI at 2 m"), missing)
        assertEquals(emptyList(), LinkRules.orderingFailures(listOf(-61.7, -69.5, -83.6)))
    }

    @Test
    fun aLinkFailsOnlyWhenItCarriedMoreNotificationsThanItGrantedCredits() {
        val failures =
            LinkRules.creditFailures(
                granted = mapOf("kept" to 12, "overrun" to 8),
                notifications = mapOf("kept" to 12, "overrun" to 9),
            )

        assertEquals(listOf("link to overrun carried 9 notifications on 8 credits"), failures)
    }

    @Test
    fun aDuplicateLinkCollapseCountsNeitherAnOpenNorAClose() {
        val tally = LinkTally()

        tally.opened(1)
        tally.closed(LinkClosed.Reason.DuplicateLink, 1)
        tally.opened(1)
        tally.closed(LinkClosed.Reason.ConnectionLost, 1)
        tally.opened(1)

        assertEquals(2 to 1, tally.opened to tally.closed)
    }

    @Test
    fun aScenarioChecksFifteenSecondsBeforeItsEndButNotBeforeItsMiddle() {
        assertEquals(1_485.seconds, LinkRules.checkTime(1_500.seconds))
        assertEquals(10.seconds, LinkRules.checkTime(20.seconds))
    }
}

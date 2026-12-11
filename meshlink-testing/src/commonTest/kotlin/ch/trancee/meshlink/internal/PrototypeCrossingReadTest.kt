package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DeliveryStatus
import ch.trancee.meshlink.ReadReceiptRequest
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.SendOptions
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

/** PROTOTYPE, delete before merge: ticket 62 lab miss, crossing first messages that ask for read receipts. */
class PrototypeCrossingReadTest {
    @Test
    fun crossingMessagesBothBecomeRead() =
        runTest(timeout = 30.minutes) {
            val failures = mutableListOf<String>()
            val profiles = listOf(SecurityProfile.PostQuantum, SecurityProfile.Classical)
            for (profile in profiles) {
                for (seed in 1L..6L) {
                    for (offset in listOf(0L, 5L, 20L, 50L, 100L, 200L, 400L, 700L)) {
                        val line = SecuredLine(seed, length = 2)
                        try {
                            line.configure = { readReceipts.send = true }
                            line.start(profile)
                            val ask = SendOptions(readReceipt = ReadReceiptRequest.Request)
                            line.send(line.id(1), "To B", from = 0, settleMillis = offset, options = ask)
                            line.send(line.id(0), "To A", from = 1, settleMillis = 0, options = ask)
                            val read = mutableSetOf<Int>()
                            repeat(400) {
                                line.settle(50)
                                for (index in 0..1) {
                                    if (index !in read && line.inboxes[index].isNotEmpty()) {
                                        line.inboxes[index].forEach { it.markRead() }
                                        read += index
                                    }
                                }
                            }
                            val latest = listOf("To B", "To A").map { line.latestOf(it) }
                            if (latest.any { it != DeliveryStatus.Read }) {
                                failures += "$profile seed=$seed offset=$offset: $latest ${line.history}"
                            }
                        } finally {
                            line.close()
                        }
                    }
                }
            }
            println("[DEBUG-x62] failures=${failures.size}\n" + failures.joinToString("\n"))
            assertEquals(emptyList(), failures)
        }
}

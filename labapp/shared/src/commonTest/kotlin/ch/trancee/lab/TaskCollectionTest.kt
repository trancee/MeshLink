package ch.trancee.lab

import ch.trancee.meshlink.Preset
import ch.trancee.meshlink.SecurityProfile
import ch.trancee.meshlink.meshLinkConfig
import ch.trancee.meshlink.testing.VirtualMesh
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * The sender of `swift-task-collection`: on the phones the receiver is the Swift lab app; here a node
 * that collects its inbox stands in for it.
 */
class TaskCollectionTest {
    @Test
    fun theSenderSendsEveryNumberedMessageInBurstsAndPassesOnceEachIsDelivered() =
        runTest(timeout = 5.minutes) {
            val mesh = VirtualMesh(this)
            val sender = mesh.node(config())
            val receiver = mesh.node(config())
            mesh.connect(sender, receiver)
            val received = mutableListOf<Int?>()
            val collecting = launch { receiver.messages.collect { received += Payload.sequence(it.payload) } }
            receiver.start()
            val records = mutableListOf<String>()
            val args = LabArgs.parse(listOf("scenario=swift-task-collection", "run=r", "duration=300"))
            val recorder = Recorder(records::add, testScheduler.timeSource.markNow())

            val failures = TaskCollection(sender, args, recorder).run()
            collecting.cancel()
            listOf(sender, receiver).forEach {
                it.stop()
                it.close()
            }

            assertEquals(emptyList(), failures)
            assertEquals((0 until TaskCollection.MESSAGES).toList(), received.sortedBy { it })
            val delivered = records.filter { "\"event\":\"status\"" in it && "\"status\":\"Delivered\"" in it }
            assertEquals(TaskCollection.MESSAGES, delivered.size)
            val sendTimes =
                records
                    .filter { "\"event\":\"send\"" in it }
                    .map { it.substringAfter("\"t_ms\":").substringBefore(',').toLong() }
            val spanMillis = sendTimes.last() - sendTimes.first()
            // 40 bursts 3 s apart: the last burst goes out 117 s after the first.
            assertTrue(spanMillis >= 117_000, "sends spanned $spanMillis ms")
        }

    @Test
    fun theSenderFailsWhenMessagesAreNotDeliveredBeforeTheCheck() =
        runTest(timeout = 5.minutes) {
            val mesh = VirtualMesh(this)
            val sender = mesh.node(config())
            val receiver = mesh.node(config())
            mesh.connect(sender, receiver)
            // The receiver never collects its inbox, so the inbox fills and later messages stay undelivered.
            receiver.start()
            val args = LabArgs.parse(listOf("scenario=swift-task-collection", "run=r", "duration=300"))
            val recorder = Recorder({}, testScheduler.timeSource.markNow())

            val failures = TaskCollection(sender, args, recorder).run()
            listOf(sender, receiver).forEach {
                it.stop()
                it.close()
            }

            assertTrue(failures.any { "messages sent were not delivered" in it }, failures.toString())
        }

    @Test
    fun theSenderFailsWhenTheCheckComesBeforeEveryMessageWasSent() =
        runTest(timeout = 5.minutes) {
            val mesh = VirtualMesh(this)
            val sender = mesh.node(config())
            val receiver = mesh.node(config())
            mesh.connect(sender, receiver)
            val collecting = launch { receiver.messages.collect {} }
            receiver.start()
            // The check comes at 85 s, before the last of the bursts 3 s apart went out.
            val args = LabArgs.parse(listOf("scenario=swift-task-collection", "run=r", "duration=100"))
            val recorder = Recorder({}, testScheduler.timeSource.markNow())

            val failures = TaskCollection(sender, args, recorder).run()
            collecting.cancel()
            listOf(sender, receiver).forEach {
                it.stop()
                it.close()
            }

            assertTrue(failures.any { "of ${TaskCollection.MESSAGES} messages were sent" in it }, failures.toString())
        }

    private fun config() =
        meshLinkConfig(Preset.OfflineChat, SecurityProfile.Unsecured) {
            meshId = "lab-task"
        }.build()
}

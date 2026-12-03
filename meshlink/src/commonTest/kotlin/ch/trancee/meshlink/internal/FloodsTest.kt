package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DensityClass
import ch.trancee.meshlink.DiagnosticEvent
import ch.trancee.meshlink.DiagnosticEvent.RelayRateLimited.Frame
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.ReceivedMessage
import ch.trancee.meshlink.crypto.sodium.SodiumCryptoProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

// Flood forwarding of broadcasts, the broadcast tree's frames, and unknown flood types, on lanes to three linked peers.
@OptIn(ExperimentalCoroutinesApi::class)
class FloodsTest {
    private val alice = nodeId(1)
    private val bob = nodeId(2)
    private val carol = nodeId(3)
    private val lanes = Lanes().apply { listOf(alice, bob, carol).forEach { open(it) } }
    private val delivered = mutableListOf<ReceivedMessage>()
    private val diagnosed = mutableListOf<DiagnosticEvent>()

    private fun TestScope.floods(
        secured: Boolean = false,
        density: DensityClass = DensityClass.Low,
        holds: Boolean = true,
    ): Floods {
        val tree = Plumtree(lanes, SchedulerClock(testScheduler), backgroundScope) { density }
        return Floods(lanes, broadcastCodec(secured), tree, keptTombstones(holds, diagnosed::add), diagnosed::add) {
            delivered += it
        }
    }

    private suspend fun waiting(): Map<NodeId, List<ByteArray>> =
        listOf(alice, bob, carol).associateWith { peer ->
            lanes.drain(peer).map {
                it.render()
            }
        }

    @Test
    fun aNewBroadcastIsDeliveredAndFloodedToEveryOtherLinkWithOneHopLess() =
        runTest {
            // Arrange
            val floods = floods()
            val frame = broadcast(hopLimit = 5)

            // Act
            floods.received(alice, frame, NOW)

            // Assert
            val relayed = frame.copyOf().also { it[1] = 4 }
            val waiting = waiting()
            assertContentEquals(SENDER, delivered.single().sender.toByteArray())
            assertEquals("hello", delivered.single().text())
            assertEquals(emptyList(), waiting.getValue(alice))
            listOf(bob, carol).forEach { assertContentEquals(relayed, waiting.getValue(it).single()) }
        }

    @Test
    fun aMessageIdSeenBeforeIsDroppedThroughItsLastTimelySecond() =
        runTest {
            // Arrange
            val floods = floods()
            floods.received(alice, broadcast(), NOW)
            waiting()

            // Act
            floods.received(bob, broadcast(), NOW + LIFETIME + SKEW)

            // Assert
            assertEquals(1, delivered.size)
            assertEquals(listOf(alice, bob, carol).associateWith { emptyList<ByteArray>() }, waiting())
        }

    @Test
    fun aBroadcastWhoseNextHopLimitWouldBeZeroIsDeliveredButNotForwarded() =
        runTest {
            // Arrange
            val floods = floods()

            // Act
            floods.received(alice, broadcast(hopLimit = 1), NOW)

            // Assert
            assertEquals(1, delivered.size)
            assertEquals(listOf(alice, bob, carol).associateWith { emptyList<ByteArray>() }, waiting())
        }

    @Test
    fun aFrameThisNodeMustNotProcessIsDroppedWithoutStateChange() =
        runTest {
            // Arrange
            val floods = floods()
            val valid = broadcast()
            val dropped =
                listOf(
                    valid.copyOf().also { it[1] = 0 },
                    valid.copyOf(valid.size - 1),
                    valid.copyOf(FloodHeader.LENGTH - 1),
                    broadcast(container = Container.Unsecured(SENDER, ByteArray(PAYLOAD_MAX + 1))),
                    broadcast(container = Container.SignedBroadcast(ByteArray(32), byteArrayOf(1), ByteArray(64))),
                    signed(),
                    header() + byteArrayOf(Container.IK_INITIATOR.toByte()) + ByteArray(48),
                )

            // Act
            dropped.forEach { floods.received(alice, it, NOW) }
            floods.received(alice, broadcast(expiry = NOW - SKEW - 1), NOW)
            floods.received(alice, broadcast(expiry = NOW + LIFETIME_MAX + SKEW + 1), NOW)
            val nothing = waiting()
            floods.received(alice, valid, NOW)

            // Assert
            assertEquals(listOf(alice, bob, carol).associateWith { emptyList<ByteArray>() }, nothing)
            assertEquals(1, delivered.size)
            assertEquals(listOf(0, 1, 1), waiting().values.map { it.size })
        }

    @Test
    fun theTimelinessBoundsIncludeTheirEdges() =
        runTest {
            // Arrange
            val floods = floods()

            // Act
            floods.received(alice, broadcast(id = 1, expiry = NOW - SKEW), NOW)
            floods.received(alice, broadcast(id = 2, expiry = NOW + LIFETIME_MAX + SKEW), NOW)

            // Assert
            assertEquals(2, delivered.size)
        }

    @Test
    fun aSecuredNodeNeitherDeliversNorRelaysAnUnsecuredBroadcast() =
        runTest {
            // Arrange
            val floods = floods(secured = true)

            // Act
            floods.received(alice, broadcast(), NOW)

            // Assert
            assertEquals(emptyList(), delivered)
            assertEquals(listOf(alice, bob, carol).associateWith { emptyList<ByteArray>() }, waiting())
        }

    @Test
    fun aSecuredNodeDeliversAndRelaysASignedBroadcastFromItsOriginsNodeId() =
        runTest {
            // Arrange
            val floods = floods(secured = true)
            val frame = signed()

            // Act
            floods.received(alice, frame, NOW)

            // Assert
            val origin = Derivations(SodiumCryptoProvider).nodeId(identityKey(2).publicKey)
            assertContentEquals(origin, delivered.single().sender.toByteArray())
            assertEquals("hello", delivered.single().text())
            assertEquals(listOf(0, 1, 1), waiting().values.map { it.size })
        }

    @Test
    fun aForgedSignedBroadcastIsDroppedAndDoesNotShadowTheGenuineOne() =
        runTest {
            // Arrange
            val floods = floods(secured = true)
            val genuine = signed()
            val forged = genuine.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }

            // Act
            floods.received(alice, forged, NOW)
            val nothing = waiting()
            floods.received(alice, genuine, NOW)

            // Assert
            assertEquals(listOf(alice, bob, carol).associateWith { emptyList<ByteArray>() }, nothing)
            assertEquals(1, delivered.size)
            assertEquals(listOf(0, 1, 1), waiting().values.map { it.size })
        }

    @Test
    fun anUnknownFloodTypeIsRelayedOnceWithOneHopLessAndNotDelivered() =
        runTest {
            // Arrange
            val floods = floods()
            val frame = header(type = UNKNOWN_TYPE, hopLimit = 5) + byteArrayOf(9, 9)

            // Act
            floods.received(alice, frame, NOW)
            val waiting = waiting()
            floods.received(bob, frame, NOW)

            // Assert
            val relayed = frame.copyOf().also { it[1] = 4 }
            assertEquals(emptyList(), delivered)
            listOf(bob, carol).forEach { assertContentEquals(relayed, waiting.getValue(it).single()) }
            assertEquals(listOf(alice, bob, carol).associateWith { emptyList<ByteArray>() }, waiting())
            val expected = listOf("ML5003 UnknownRoutedFrameRelayed(type=$UNKNOWN_TYPE) x1")
            assertEquals(expected, diagnosed.map { it.toString() })
        }

    @Test
    fun aRelayedLookupRequestOrBroadcastOrAnUnknownTypeAtItsLastHopIsNotReportedUnknown() =
        runTest {
            // Arrange
            val floods = floods()
            val lookupHeader = FloodHeader(5, messageId(1), (NOW + LIFETIME).toUInt())
            val lookupRequest = LookupRequest(lookupHeader, tag(0x5a), tag(3), ByteArray(32))

            // Act
            floods.received(alice, lookupRequest.encode(), NOW)
            floods.received(alice, broadcast(id = 2), NOW)
            floods.received(alice, header(type = UNKNOWN_TYPE, id = 3, hopLimit = 1), NOW)

            // Assert
            assertEquals(listOf(0, 2, 2), waiting().values.map { it.size }, "the request and the broadcast are relayed")
            assertEquals(emptyList(), diagnosed)
        }

    @Test
    fun aBroadcastOverBudgetIsDeliveredAndRememberedButNeitherRelayedNorHeld() =
        runTest {
            // Arrange
            val floods = floods()
            val frame = broadcast(hopLimit = 5)

            // Act
            floods.received(alice, frame, NOW) { _, _ -> false }
            floods.received(carol, frame, NOW)

            // Assert
            assertEquals(1, delivered.size)
            assertEquals(listOf(0, 0), listOf(bob, carol).map { lanes.drain(it).size })
            assertEquals(emptyList(), floods.holding.broadcasts(wallMillis()))
        }

    @Test
    fun theRelayAsksTheLimitsForBroadcastsWithTheirOriginAndForLookupRequestsOnly() =
        runTest {
            // Arrange
            val unsecured = floods()
            val secured = floods(secured = true)
            val asked = mutableListOf<Pair<Frame, ByteArray?>>()
            val admits = { frame: Frame, origin: NodeId? ->
                asked += frame to origin?.toByteArray()
                frame != Frame.LookupRequest
            }
            val lookupHeader = FloodHeader(5, messageId(2), (NOW + LIFETIME).toUInt())
            val lookup = LookupRequest(lookupHeader, tag(0x5a), tag(3), ByteArray(32))

            // Act
            unsecured.received(alice, broadcast(id = 5), NOW, admits)
            unsecured.received(alice, lookup.encode(), NOW, admits)
            unsecured.received(alice, header(type = UNKNOWN_TYPE, id = 3) + byteArrayOf(9), NOW, admits)
            unsecured.received(alice, broadcast(id = 4, hopLimit = 1), NOW, admits)
            secured.received(bob, signed(), NOW, admits)

            // Assert
            val origin = Derivations(SodiumCryptoProvider).nodeId(identityKey(2).publicKey)
            val expected = listOf(Frame.Broadcast to SENDER, Frame.LookupRequest to null, Frame.Broadcast to origin)
            assertEquals(expected.map { it.first }, asked.map { it.first })
            expected.zip(asked).forEach { (want, got) -> assertContentEquals(want.second, got.second) }
            val types = listOf(bob, carol).flatMap { lanes.drain(it) }.map { it.render()[0].toInt() and 0xff }
            assertEquals(0, types.count { it == LookupRequest.TYPE }, "the lookup request over budget is not relayed")
            assertEquals(3, types.count { it == BroadcastFrame.TYPE })
        }

    @Test
    fun anUnknownFloodTypeAboveTheSmallFrameMaximumIsDroppedWithoutStateChange() =
        runTest {
            // Arrange
            val floods = floods()
            val small = header(type = UNKNOWN_TYPE)
            val large = small + ByteArray(Reassembly.FRAME_SMALL_MAX - small.size + 1)

            // Act
            floods.received(alice, large, NOW)
            val nothing = waiting()
            floods.received(alice, small + ByteArray(Reassembly.FRAME_SMALL_MAX - small.size), NOW)

            // Assert
            assertEquals(listOf(alice, bob, carol).associateWith { emptyList<ByteArray>() }, nothing)
            assertEquals(listOf(0, 1, 1), waiting().values.map { it.size })
        }

    @Test
    fun anOriginsOwnBroadcastComingBackIsDropped() =
        runTest {
            // Arrange
            val floods = floods()
            floods.originate(Parcel(messageId(1), relayed = false, { ByteArray(0) }) {}, NOW + LIFETIME)
            waiting()

            // Act
            floods.received(alice, broadcast(), NOW + LIFETIME + SKEW)

            // Assert
            assertEquals(emptyList(), delivered)
            assertEquals(listOf(alice, bob, carol).associateWith { emptyList<ByteArray>() }, waiting())
        }

    @Test
    fun anOriginatedBroadcastGoesToTheLinksUpThenAndNotToALaterLink() =
        runTest {
            // Arrange
            val floods = floods()
            val dave = nodeId(4)

            // Act
            floods.originate(Parcel(messageId(1), relayed = false, { ByteArray(0) }) {}, NOW + LIFETIME)
            lanes.open(dave)
            floods.linked(dave, NOW * MILLIS_PER_SECOND)

            // Assert
            assertEquals(listOf(1, 1, 1), waiting().values.map { it.size })
            assertEquals(emptyList(), lanes.drain(dave))
        }

    @Test
    fun aDuplicateBroadcastAnswersWithPruneAndADuplicateOfAnotherFloodTypeDoesNot() =
        runTest {
            // Arrange
            val floods = floods(density = DensityClass.Medium)
            val other = header(type = UNKNOWN_TYPE, id = 2)
            floods.received(alice, broadcast(), NOW)
            floods.received(alice, other, NOW)
            waiting()

            // Act
            floods.received(carol, other, NOW)
            val none = waiting()
            floods.received(bob, broadcast(), NOW)

            // Assert
            val prune = LinkFrame.Prune.encode().toList()
            assertEquals(listOf(0, 0, 0), none.values.map { it.size })
            val pruned = waiting().values.map { it.map(ByteArray::toList) }
            assertEquals(listOf(emptyList(), listOf(prune), emptyList()), pruned)
        }

    @Test
    fun anIhaveGraftsOnlyTheIdsNotSeenAndAnArrivalEndsAPendingGraft() =
        runTest {
            // Arrange
            val floods = floods(density = DensityClass.Medium)
            floods.received(alice, broadcast(id = 1), NOW)
            waiting()
            val ihave = LinkFrame.Ihave(listOf(messageId(1), messageId(2), messageId(3)))

            // Act
            floods.plumtree(bob, ihave, NOW * MILLIS_PER_SECOND)
            floods.received(carol, broadcast(id = 3), NOW)
            waiting()
            advanceTimeBy(Plumtree.GRAFT_BASE_MILLIS + 1)

            // Assert
            val graft = LinkFrame.Graft(messageId(2)).encode().toList()
            assertEquals(listOf(graft), lanes.drain(bob).map { it.render().toList() })
        }

    @Test
    fun aGraftIsAnsweredAndAPruneOrUnlinkSetsTheLinkLazyOrEager() =
        runTest {
            // Arrange
            val floods = floods(density = DensityClass.Medium)
            floods.received(alice, broadcast(id = 1), NOW)
            waiting()

            // Act
            floods.plumtree(bob, LinkFrame.Prune, NOW * MILLIS_PER_SECOND)
            floods.plumtree(carol, LinkFrame.Prune, NOW * MILLIS_PER_SECOND)
            floods.unlinked(carol)
            floods.plumtree(alice, LinkFrame.Graft(messageId(1)), NOW * MILLIS_PER_SECOND)
            val answer = waiting()
            floods.received(alice, broadcast(id = 2), NOW)

            // Assert
            assertEquals(listOf(1, 0, 0), answer.values.map { it.size })
            val sizes = waiting().filterKeys { it != alice }.mapValues { (_, frames) -> frames.single().size }
            assertEquals(LinkFrame.Ihave(listOf(messageId(2))).encode().size, sizes.getValue(bob))
            assertEquals(broadcast().size, sizes.getValue(carol))
        }

    @Test
    fun anOriginatedBroadcastAnnouncesItselfOnLazyLinksAndAnswersTheirGraft() =
        runTest {
            // Arrange
            val floods = floods(density = DensityClass.Medium)
            floods.plumtree(bob, LinkFrame.Prune, NOW * MILLIS_PER_SECOND)
            val own = Parcel(messageId(1), relayed = false, { broadcast() }) {}

            // Act
            floods.originate(own, NOW + LIFETIME)
            val first = waiting()
            floods.plumtree(bob, LinkFrame.Graft(messageId(1)), NOW * MILLIS_PER_SECOND)

            // Assert
            val ihave = LinkFrame.Ihave(listOf(messageId(1))).encode().toList()
            assertEquals(listOf(ihave), first.getValue(bob).map { it.toList() })
            assertEquals(listOf(broadcast().toList()), lanes.drain(bob).map { it.render().toList() })
        }

    @Test
    fun theCatchUpOffersTheHeldBroadcastsThenThoseOfTheLastMinuteOldestFirstAndListsTheHeldUnicasts() =
        runTest {
            // Arrange: broadcast 1 is held but out of the tree's last minute; 3 is this node's own.
            val floods = floods()
            floods.received(alice, broadcast(id = 1), NOW)
            advanceTimeBy(Plumtree.HOLD_MILLIS / 2)
            floods.received(alice, broadcast(id = 2), NOW + HALF_MINUTE)
            floods.originate(Parcel(messageId(3), relayed = false, { broadcast(id = 3) }) {}, NOW + LIFETIME)
            floods.holding.hold(HeldFrame(alice, messageId(9), tag(9), NOW + LIFETIME, ByteArray(10)), 5, wallMillis())
            advanceTimeBy(Plumtree.HOLD_MILLIS / 2)

            // Act
            val catchUp = floods.linked(bob, wallMillis())

            // Assert
            assertEquals(listOf(1, 2, 3).map { messageId(it).toList() }, catchUp.offered.map { it.toList() })
            val held = catchUp.held.map { it.messageId.toList() to it.destinationTag.toList() }
            assertEquals(listOf(messageId(9).toList() to tag(9).toList()), held)
            assertEquals(0, catchUp.tombstones.size)
        }

    @Test
    fun aCatchUpsTombstoneDeletesTheHeldCopyItOpensAndLaterCatchUpsOfferIt() =
        runTest {
            // Arrange
            val floods = floods()
            val k = ByteArray(16) { 7 }
            val copy = HeldFrame(alice, messageId(9), tag(9), NOW + LIFETIME, ByteArray(10), tombstoneCommitment(k))
            floods.holding.hold(copy, 5, wallMillis())

            // Act
            val unsolicited = LinkFrame.CatchUp(emptyList(), emptyList(), listOf(Tombstone(messageId(9), k)))
            floods.plumtree(bob, unsolicited, wallMillis())
            val catchUp = floods.linked(carol, wallMillis())

            // Assert
            assertEquals(emptyList(), catchUp.held)
            assertEquals(listOf(messageId(9).toList()), catchUp.tombstones.map { it.messageId.toList() })
        }

    @Test
    fun aRelayedBroadcastIsHeldAsRelayedAndAnotherFloodTypeIsNot() =
        runTest {
            // Arrange
            val floods = floods()
            val frame = broadcast(hopLimit = 5)

            // Act
            floods.received(alice, frame, NOW)
            floods.received(alice, header(type = UNKNOWN_TYPE, id = 2), NOW)

            // Assert
            val held = floods.holding.broadcasts(NOW * MILLIS_PER_SECOND).single()
            assertContentEquals(frame.copyOf().also { it[1] = 4 }, held.bytes)
            assertEquals(alice, held.from)
        }

    @Test
    fun aRelayedBroadcastAndItsHeldCopyAreBroadcastsForBroadcastPriorityAndAnotherFloodTypeIsNot() =
        runTest {
            // Arrange
            val floods = floods()

            // Act
            floods.received(alice, broadcast(id = 1), NOW)
            floods.received(alice, header(type = UNKNOWN_TYPE, id = 2, hopLimit = 5) + byteArrayOf(9, 9), NOW)

            // Assert
            assertEquals(listOf(Parcel.Kind.BROADCAST, Parcel.Kind.OTHER), lanes.drain(bob).map { it.kind })
            assertEquals(
                Parcel.Kind.BROADCAST,
                floods.holding
                    .copy(messageId(1), wallMillis())
                    ?.parcel()
                    ?.kind,
            )
        }

    @Test
    fun aGraftForAFrameHeldButNotInTheTreeIsAnsweredFromTheHold() =
        runTest {
            // Arrange: broadcast 1 left the tree's last minute; unicast 9 was never in it.
            val floods = floods()
            floods.received(alice, broadcast(id = 1), NOW)
            val unicast = HeldFrame(alice, messageId(9), tag(9), NOW + LIFETIME, ByteArray(10) { 9 })
            floods.holding.hold(unicast, 5, wallMillis())
            advanceTimeBy(Plumtree.HOLD_MILLIS)
            waiting()

            // Act
            listOf(1, 9, 8).forEach { floods.plumtree(bob, LinkFrame.Graft(messageId(it)), wallMillis()) }

            // Assert
            val relayed = broadcast(id = 1).also { it[1] = 4 }.toList()
            assertEquals(listOf(relayed, unicast.bytes.toList()), lanes.drain(bob).map { it.render().toList() })
        }

    @Test
    fun aHeldUnicastGoesOnceToAClaimingLinkNeverBackAndLeavesTheTreeAlone() =
        runTest {
            // Arrange: bob's link is lazy; unicast 9 came from alice.
            val floods = floods(density = DensityClass.Medium)
            floods.plumtree(bob, LinkFrame.Prune, NOW * MILLIS_PER_SECOND)
            val unicast = HeldFrame(alice, messageId(9), tag(9), NOW + LIFETIME, ByteArray(10) { 9 })
            floods.holding.hold(unicast, 5, wallMillis())
            waiting()

            // Act
            listOf(alice, bob, bob).forEach { floods.plumtree(it, LinkFrame.Graft(messageId(9)), wallMillis()) }
            val answers = waiting()
            floods.received(carol, broadcast(id = 2), NOW)

            // Assert
            assertEquals(listOf(0, 1, 0), answers.values.map { it.size })
            val ihave = LinkFrame.Ihave(listOf(messageId(2))).encode().size
            assertEquals(ihave, waiting().getValue(bob).single().size)
        }

    @Test
    fun withHoldingOffARelayStillFloodsABroadcastButHoldsNothing() =
        runTest {
            // Arrange
            val floods = floods(holds = false)
            val unicast = HeldFrame(alice, messageId(9), tag(9), NOW + LIFETIME, ByteArray(10) { 9 })

            // Act
            floods.received(alice, broadcast(id = 1, hopLimit = 5), NOW)
            val heldUnicast = floods.holding.hold(unicast, 5, wallMillis())

            // Assert
            val relayed = broadcast(id = 1, hopLimit = 4).toList()
            assertEquals(listOf(relayed), lanes.drain(bob).map { it.render().toList() })
            assertEquals(listOf(relayed), lanes.drain(carol).map { it.render().toList() })
            assertEquals(false, heldUnicast)
            assertEquals(emptyList(), floods.holding.broadcasts(wallMillis()) + floods.holding.unicasts(wallMillis()))
        }

    private fun TestScope.wallMillis() = SchedulerClock(testScheduler).wallClockMillis()

    @Test
    fun aCatchUpGraftsTheOfferedIdsNotSeenFromItsSender() =
        runTest {
            // Arrange
            val floods = floods()
            floods.received(alice, broadcast(id = 1), NOW)
            waiting()
            val catchUp = LinkFrame.CatchUp(listOf(messageId(1), messageId(2), messageId(3)), emptyList(), emptyList())

            // Act
            floods.plumtree(bob, catchUp, NOW * MILLIS_PER_SECOND)
            advanceTimeBy(Plumtree.GRAFT_BASE_MILLIS + 1)

            // Assert
            val grafts = listOf(2, 3).map { LinkFrame.Graft(messageId(it)).encode().toList() }
            assertEquals(grafts, lanes.drain(bob).map { it.render().toList() })
            assertEquals(listOf(0, 0), listOf(alice, carol).map { lanes.drain(it).size })
        }

    @Test
    fun aCatchUpOfTheMostUnknownIdsCostsAGraftEach() =
        runTest {
            // Arrange
            val floods = floods()
            val offered = List(LinkFrame.CatchUp.OFFERED_MAX) { messageId(it + 1) }

            // Act
            floods.plumtree(bob, LinkFrame.CatchUp(offered, emptyList(), emptyList()), NOW * MILLIS_PER_SECOND)
            advanceTimeBy(Plumtree.GRAFT_BASE_MILLIS + 1)

            // Assert
            val grafts = offered.map { LinkFrame.Graft(it).encode().toList() }
            assertEquals(grafts, lanes.drain(bob).map { it.render().toList() })
        }

    private fun header(
        type: Int = BroadcastFrame.TYPE,
        hopLimit: Int = 5,
        id: Int = 1,
        expiry: Long = NOW + LIFETIME,
    ): ByteArray {
        val bytes = FloodHeader(maxOf(hopLimit, 1), messageId(id), expiry.toUInt()).encode(type)
        return bytes.also { it[1] = hopLimit.toByte() }
    }

    private fun broadcast(
        hopLimit: Int = 5,
        id: Int = 1,
        expiry: Long = NOW + LIFETIME,
        container: Container = Container.Unsecured(SENDER, "hello".encodeToByteArray()),
    ): ByteArray = header(BroadcastFrame.TYPE, hopLimit, id, expiry) + container.encode()

    private fun signed(): ByteArray {
        val header = FloodHeader(5, messageId(1), (NOW + LIFETIME).toUInt())
        return BroadcastFrame.sign(SodiumCryptoProvider, header, identityKey(2), "hello".encodeToByteArray()).encode()
    }

    private fun ReceivedMessage.text() = payload.decodeToString()

    private companion object {
        const val NOW = 1_767_225_600L
        const val MILLIS_PER_SECOND = 1_000L
        const val LIFETIME = 300L
        const val HALF_MINUTE = 30L
        const val SKEW = 30L
        const val LIFETIME_MAX = 3_600L
        const val PAYLOAD_MAX = 1_024
        const val UNKNOWN_TYPE = 0xbf
        val SENDER = ByteArray(32) { 7 }
    }
}

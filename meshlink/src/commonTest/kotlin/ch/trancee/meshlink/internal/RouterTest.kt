package ch.trancee.meshlink.internal

import ch.trancee.meshlink.DensityClass
import ch.trancee.meshlink.NodeId
import ch.trancee.meshlink.ReceivedMessage
import ch.trancee.meshlink.crypto.sodium.SodiumCryptoProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// Router's forwarding and origin rules, on lanes to three linked peers.
@OptIn(ExperimentalCoroutinesApi::class)
class RouterTest {
    private val alice = nodeId(1)
    private val bob = nodeId(2)
    private val carol = nodeId(3)
    private val lanes = Lanes().apply { listOf(alice, bob, carol).forEach { open(it) } }
    private val endpoint = FakeEndpoint(OWN)
    private val delivered = endpoint.delivered
    private val broadcasts = mutableListOf<ReceivedMessage>()
    private val floods =
        Floods(lanes, broadcastCodec(), lowTree(lanes), keptTombstones()) { broadcasts += it }

    private var lookups: Lookups? = null

    private fun TestScope.router(kinds: Set<Int> = setOf(Container.UNSECURED)): Router {
        endpoint.kinds = kinds
        val clock = SchedulerClock(testScheduler)
        return Router(clock, lanes, Routes(), { ByteArray(it) }, endpoint, Handoff(floods))
    }

    // A secured node's router, with its lookups.
    private fun TestScope.securedRouter(): Router {
        val clock = SchedulerClock(testScheduler)
        val secured =
            Lookups(
                SodiumCryptoProvider,
                Pace(clock) { DensityClass.Medium },
                backgroundScope,
                WireProfile.CLASSICAL,
                lanes,
                DiagnosticsHub(backgroundScope, debug = true, crypto = SodiumCryptoProvider),
            ).also { it.begin {} }
        lookups = secured
        return Router(clock, lanes, Routes(), { ByteArray(it) }, endpoint, Handoff(floods, secured))
    }

    private fun TestScope.lookupRequest(
        salt: ByteArray = SALT,
        key: ByteArray = SodiumCryptoProvider.x25519KeyPair().publicKey,
    ) = LookupRequest(FloodHeader(5, messageId(20), (nowSeconds() + 60).toUInt()), salt, tag(3), key).encode()

    private fun TestScope.lookupReply(
        id: Int,
        salt: ByteArray = SALT,
        key: ByteArray = ByteArray(32) { 9 },
        sealed: ByteArray = ByteArray(LookupReply.CLASSICAL_LENGTH - 69),
    ) = LookupReply(UnicastHeader(5, messageId(id), (nowSeconds() + 60).toUInt(), salt, tag(id)), key, sealed).encode()

    private fun TestScope.nowSeconds() = SchedulerClock(testScheduler).wallClockMillis() / 1_000

    private fun TestScope.message(
        hopLimit: Int = 5,
        id: Int = 1,
        destination: ByteArray = tag(9),
        source: ByteArray = tag(8),
        container: Container = Container.Unsecured(ByteArray(32), byteArrayOf()),
        commitment: ByteArray = ByteArray(16),
        attempt: Int = 0,
    ) = unicast(
        MessageFrame.TYPE,
        hopLimit,
        messageId(id),
        nowSeconds() + 60,
        destination,
        source,
        messageBody(container, commitment),
        attempt,
    )

    private fun TestScope.receipt(
        id: Int,
        destination: ByteArray,
        container: Container = Container.Unsecured(ByteArray(32), byteArrayOf()),
        tombstones: List<Tombstone> = listOf(Tombstone(messageId(id + 100), ByteArray(16))),
    ): ByteArray {
        val header = UnicastHeader(5, messageId(id), (nowSeconds() + 60).toUInt(), destination, tag(8))
        return DeliveryReceipt(header, tombstones, container).encode()
    }

    private fun TestScope.read(
        id: Int,
        destination: ByteArray,
        container: Container = Container.Unsecured(ByteArray(32), byteArrayOf()),
    ): ByteArray {
        val header = UnicastHeader(5, messageId(id), (nowSeconds() + 60).toUInt(), destination, tag(8))
        return ReadReceipt(header, container).encode()
    }

    // Originates message [id], flooded, whose frame is its hop limit, then room for the attempt at byte 2.
    private fun Router.send(
        id: Int,
        tag: ByteArray,
    ) = originate(tag, OWN, Reach.FLOOD, search = false) {
        Parcel(messageId(id), relayed = false, { byteArrayOf(it.toByte(), 0, 0) }) {}
    }

    private suspend fun waiting(): Map<NodeId, List<ByteArray>> =
        listOf(alice, bob, carol).associateWith { peer ->
            lanes.drain(peer).map {
                it.render()
            }
        }

    @Test
    fun aSmallFrameWithoutARouteFloodsToEveryOtherLinkWithOneHopLess() =
        runTest {
            // Arrange
            val router = router()
            // Hop limit 2 is the lowest that is still forwarded.
            val frame = message(hopLimit = 2)

            // Act
            router.received(alice, frame)

            // Assert
            val relayed = frame.copyOf().also { it[1] = 1 }
            val waiting = waiting()
            assertEquals(emptyList(), waiting.getValue(alice))
            listOf(bob, carol).forEach { assertContentEquals(relayed, waiting.getValue(it).single()) }
        }

    @Test
    fun aFrameOnAnActiveRouteGoesOnThatLinkOnly() =
        runTest {
            // Arrange
            val router = router()
            router.received(bob, message(id = 1, source = tag(9), destination = tag(7)))
            waiting()

            // Act
            router.received(alice, message(id = 2, destination = tag(9)))

            // Assert
            val waiting = waiting()
            assertEquals(1, waiting.getValue(bob).size)
            assertEquals(emptyList(), waiting.getValue(carol))
        }

    @Test
    fun aReverseRouteExpiresAfterSixSeconds() =
        runTest {
            // Arrange
            val router = router()
            router.received(bob, message(id = 1, source = tag(9), destination = tag(7)))
            waiting()
            advanceTimeBy(Routes.REVERSE_MILLIS)

            // Act
            router.received(alice, message(id = 2, destination = tag(9)))

            // Assert
            val waiting = waiting()
            assertEquals(1, waiting.getValue(bob).size)
            assertEquals(1, waiting.getValue(carol).size)
        }

    @Test
    fun anAttemptForwardedWithinTheSeenWindowIsDroppedAndPassesAfterIt() =
        runTest {
            // Arrange
            val router = router()
            router.received(alice, message())
            waiting()
            advanceTimeBy(Router.SEEN_WINDOW_MILLIS - 1)

            // Act
            router.received(carol, message())
            val within = waiting()
            advanceTimeBy(1)
            router.received(carol, message())

            // Assert
            assertTrue(within.values.all { it.isEmpty() })
            assertEquals(1, waiting().getValue(alice).size)
        }

    @Test
    fun aNewAttemptOfAForwardedMessageIdPassesAtOnceAndKeepsItsAttempt() =
        runTest {
            // Arrange
            val router = router()
            router.received(alice, message(attempt = 0))
            waiting()

            // Act
            router.received(carol, message(attempt = 1))

            // Assert
            val waiting = waiting()
            assertEquals(emptyList(), waiting.getValue(carol))
            listOf(alice, bob).forEach { assertEquals(1, waiting.getValue(it).single()[2].toInt()) }
        }

    @Test
    fun eachSendOfAMessageIdCarriesTheNextAttemptModulo256() =
        runTest {
            // Arrange
            val router = router()

            // Act
            val attempts =
                (0..256).map {
                    router.send(1, tag(9))
                    waiting().getValue(alice).single()[2].toInt() and 0xFF
                }

            // Assert
            assertEquals((0..255).toList() + 0, attempts)
        }

    @Test
    fun aDuplicateCopyWithinTheSeenWindowTeachesNoReverseRoute() =
        runTest {
            // Arrange: the first copy came from alice; a later copy over a longer path comes from bob.
            val router = router()
            router.received(alice, message(id = 1, source = tag(9), destination = tag(7)))
            router.received(bob, message(id = 1, source = tag(9), destination = tag(7)))
            waiting()

            // Act
            router.received(carol, message(id = 2, destination = tag(9)))

            // Assert
            assertEquals(listOf(1, 0, 0), waiting().values.map { it.size })
        }

    @Test
    fun aFrameWhoseNextHopLimitWouldBeZeroIsNotForwardedButTeachesItsRoute() =
        runTest {
            // Arrange
            val router = router()

            // Act
            router.received(alice, message(hopLimit = 1, source = tag(4)))

            // Assert
            assertTrue(waiting().values.all { it.isEmpty() })
            router.received(carol, message(id = 2, destination = tag(4)))
            assertEquals(listOf(1, 0, 0), waiting().values.map { it.size })
        }

    @Test
    fun anUntimelyMalformedOrDisallowedFrameIsDroppedWithoutStateChange() =
        runTest {
            // Arrange
            val router = router()
            val now = nowSeconds()
            val drops =
                listOf(
                    message(hopLimit = 1).also { it[1] = 0 },
                    unicast(MessageFrame.TYPE, 5, messageId(1), now - 31, tag(9), tag(8), messageBody(UNSECURED)),
                    unicast(MessageFrame.TYPE, 5, messageId(1), now + 3_631, tag(9), tag(8), messageBody(UNSECURED)),
                    message().copyOf(UnicastHeader.LENGTH - 1),
                    message().copyOf(UnicastHeader.LENGTH + 1),
                    message(container = TRANSPORT),
                    message().also { it[0] = FLOOD_TYPE },
                )

            // Act
            drops.forEach { router.received(alice, it) }

            // Assert
            assertTrue(waiting().values.all { it.isEmpty() })
            router.received(carol, message(id = 2, destination = tag(8), source = tag(5)))
            router.received(alice, message())
            assertEquals(listOf(1, 2, 1), waiting().values.map { it.size }, "no route to tag 8, no message_id seen")
        }

    @Test
    fun theTimelinessBoundsIncludeTheirEdges() =
        runTest {
            // Arrange
            val router = router()
            val now = nowSeconds()

            // Act
            router.received(alice, unicast(UNKNOWN_TYPE, 5, messageId(1), now - 30, tag(9), tag(8)))
            router.received(alice, unicast(UNKNOWN_TYPE, 5, messageId(2), now + 3_630, tag(9), tag(8)))

            // Assert
            assertEquals(2, waiting().getValue(bob).size)
        }

    @Test
    fun aSecuredMeshRelaysItsContainerKindsOnly() =
        runTest {
            // Arrange
            val router = router(kinds = setOf(Container.IK_INITIATOR, Container.TRANSPORT))

            // Act
            router.received(alice, message(id = 1, container = TRANSPORT))
            router.received(alice, message(id = 2, container = Container.IkInitiator(ByteArray(48))))
            router.received(alice, message(id = 3, container = UNSECURED))

            // Assert
            assertEquals(2, waiting().getValue(bob).size)
        }

    @Test
    fun aLargeFrameTravelsOnARouteOnly() =
        runTest {
            // Arrange
            val router = router()
            val large = ByteArray(Reassembly.FRAME_SMALL_MAX)
            val now = nowSeconds()

            // Act
            router.received(alice, unicast(UNKNOWN_TYPE, 5, messageId(1), now, tag(9), tag(8), large))
            val unrouted = waiting()
            router.received(bob, message(id = 2, source = tag(9), destination = tag(7)))
            router.received(alice, unicast(UNKNOWN_TYPE, 5, messageId(3), now, tag(9), tag(8), large))

            // Assert
            assertTrue(unrouted.values.all { it.isEmpty() })
            assertEquals(1, waiting().getValue(bob).size)
        }

    @Test
    fun aFrameCutInsideItsHeaderIsDropped() =
        runTest {
            // Arrange
            val router = router()
            val frame = message(destination = OWN)

            // Act
            router.received(alice, frame.copyOf(UnicastHeader.LENGTH - 1))

            // Assert
            assertTrue(delivered.isEmpty())
            assertTrue(waiting().values.all { it.isEmpty() })
        }

    @Test
    fun aFrameOfTheSmallMaximumFloodsWithoutARoute() =
        runTest {
            // Arrange
            val router = router()
            val now = nowSeconds()
            val header = unicast(UNKNOWN_TYPE, 5, messageId(1), now, tag(9), tag(8)).size
            val body = ByteArray(Reassembly.FRAME_SMALL_MAX - header)
            val frame = unicast(UNKNOWN_TYPE, 5, messageId(1), now, tag(9), tag(8), body)

            // Act
            router.received(alice, frame)

            // Assert
            assertEquals(Reassembly.FRAME_SMALL_MAX, frame.size)
            assertEquals(1, waiting().getValue(bob).size)
        }

    @Test
    fun aMessageForThisNodeIsDeliveredOnceAndNeverForwarded() =
        runTest {
            // Arrange
            val router = router()
            val frame = message(destination = OWN)

            // Act
            router.received(alice, frame)
            router.received(bob, frame)

            // Assert
            assertEquals(1, delivered.size)
            assertContentEquals(frame, delivered.single())
            assertContentEquals(frame, endpoint.repeated.single())
            assertTrue(waiting().values.all { it.isEmpty() })
        }

    @Test
    fun aFrameForThisNodeTeachesTheReverseRouteToItsSource() =
        runTest {
            // Arrange
            val router = router()
            router.received(bob, message(id = 1, destination = OWN, source = tag(9)))

            // Act
            router.received(alice, message(id = 2, destination = tag(9)))

            // Assert
            val waiting = waiting()
            assertEquals(listOf(1, 0), listOf(bob, carol).map { waiting.getValue(it).size })
        }

    @Test
    fun aDeliveryReceiptForThisNodeIsAcknowledgedAndOneForAnotherIsRelayed() =
        runTest {
            // Arrange
            val router = router()
            val mine = receipt(id = 1, destination = OWN)

            // Act
            router.received(alice, mine)
            router.received(alice, receipt(id = 2, destination = tag(9)))

            // Assert
            assertContentEquals(mine, endpoint.acknowledged.single())
            assertEquals(emptyList(), delivered)
            assertEquals(1, waiting().getValue(bob).size)
        }

    @Test
    fun aMalformedOrDisallowedDeliveryReceiptIsDropped() =
        runTest {
            // Arrange
            val router = router(kinds = setOf(Container.IK_RESPONDER, Container.TRANSPORT))
            val malformed = receipt(id = 1, destination = OWN).let { it.copyOf(it.size - 1) }

            // Act
            router.received(alice, malformed)
            router.received(alice, receipt(id = 2, destination = OWN))
            val responder = Container.IkResponder(ByteArray(48))
            router.received(alice, receipt(id = 3, destination = tag(9), container = responder))

            // Assert
            assertEquals(emptyList(), endpoint.acknowledged)
            assertEquals(1, waiting().getValue(bob).size)
        }

    @Test
    fun aReadReceiptForThisNodeIsTakenAndOneForAnotherIsRelayed() =
        runTest {
            // Arrange
            val router = router()
            val mine = read(id = 1, destination = OWN)

            // Act
            router.received(alice, mine)
            router.received(alice, read(id = 2, destination = tag(9)))

            // Assert
            assertContentEquals(mine, endpoint.read.single())
            assertEquals(emptyList(), endpoint.acknowledged)
            assertEquals(1, waiting().getValue(bob).size)
        }

    @Test
    fun aMalformedOrDisallowedReadReceiptIsDropped() =
        runTest {
            // Arrange
            val router = router(kinds = setOf(Container.IK_INITIATOR, Container.TRANSPORT))
            val malformed = read(id = 1, destination = OWN).let { it.copyOf(it.size - 1) }

            // Act
            router.received(alice, malformed)
            router.received(alice, read(id = 2, destination = OWN))
            router.received(alice, read(id = 3, destination = tag(9), container = TRANSPORT))

            // Assert
            assertEquals(emptyList(), endpoint.read)
            assertEquals(1, waiting().getValue(bob).size)
        }

    @Test
    fun aMessageThisNodeDidNotAcceptIsProcessedAgainAndOtherTypesForItAreNot() =
        runTest {
            // Arrange
            val router = router()
            endpoint.accepting = false
            router.received(alice, message(destination = OWN))
            endpoint.accepting = true

            // Act
            router.received(alice, message(destination = OWN))
            router.received(alice, unicast(UNKNOWN_TYPE, 5, messageId(2), nowSeconds(), OWN, tag(8)))

            // Assert
            assertEquals(2, delivered.size)
            assertTrue(waiting().values.all { it.isEmpty() })
        }

    @Test
    fun aDeliveredMessageIdIsRememberedThroughTheLastSecondItsFrameIsTimely() =
        runTest {
            // Arrange
            val router = router()
            val frame = message(destination = OWN)
            router.received(alice, frame)

            // Act: the last millisecond of expiry plus clock skew.
            advanceTimeBy((60 + 30) * 1_000L + 999)
            router.received(alice, frame)

            // Assert
            assertEquals(1, delivered.size)
        }

    @Test
    fun anOriginsOwnMessageIdComingBackWithinTheSeenWindowIsNotRelayed() =
        runTest {
            // Arrange
            val router = router()
            router.send(1, tag(9))
            waiting()

            // Act
            router.received(alice, message(id = 1))

            // Assert
            assertTrue(waiting().values.all { it.isEmpty() })
        }

    @Test
    fun aFloodTypeOtherThanARouteRequestGoesToFloodForwarding() =
        runTest {
            // Arrange
            val router = router()
            val header = FloodHeader(5, messageId(1), (nowSeconds() + 60).toUInt())
            val frame = BroadcastFrame(header, Container.Unsecured(ByteArray(32), byteArrayOf(1))).encode()

            // Act
            router.received(alice, frame)

            // Assert
            assertEquals(1, broadcasts.size)
            assertEquals(listOf(0, 1, 1), waiting().values.map { it.size })
        }

    @Test
    fun aClosedLinksRoutesGo() =
        runTest {
            // Arrange
            val router = router()
            router.received(bob, message(id = 1, source = tag(9), destination = tag(7)))
            waiting()

            // Act
            router.unlinked(bob)
            router.received(alice, message(id = 2, destination = tag(9)))

            // Assert
            assertEquals(1, waiting().getValue(carol).size)
        }

    @Test
    fun aSecuredNodeFloodsALookupRequestOnAndRoutesItsRepliesBackByTheSalt() =
        runTest {
            // Arrange
            val router = securedRouter()
            router.received(alice, lookupRequest())
            val flooded = waiting()

            // Act
            router.received(bob, lookupReply(id = 1))

            // Assert: the request left a reverse route keyed by its salt, which the reply took alone.
            assertEquals(listOf(0, 1, 1), flooded.values.map { it.size })
            assertEquals(listOf(1, 0, 0), waiting().values.map { it.size })
        }

    @Test
    fun onlyANewWellFormedLookupRequestLeavesAReverseRoute() =
        runTest {
            // Arrange
            val router = securedRouter()
            val request = lookupRequest()
            router.received(alice, request)

            // Act
            router.received(bob, request)
            router.received(carol, request.copyOf(LookupRequest.LENGTH - 1))
            waiting()
            router.received(bob, lookupReply(id = 1))

            // Assert: the reply took the route the first request left.
            assertEquals(listOf(1, 0, 0), waiting().values.map { it.size })
        }

    @Test
    fun anUnsecuredNodeRelaysLookupFramesByTheirHeaders() =
        runTest {
            // Arrange
            val router = router()
            router.received(alice, lookupRequest())
            val flooded = waiting()

            // Act
            router.received(bob, lookupReply(id = 1))

            // Assert: no reverse route by salt, so the small reply floods.
            assertEquals(listOf(0, 1, 1), flooded.values.map { it.size })
            assertEquals(listOf(1, 0, 1), waiting().values.map { it.size })
        }

    @Test
    fun aRelayPassesOnlyTheFirstLookupReplyPerSalt() =
        runTest {
            // Arrange
            val router = securedRouter()
            router.received(alice, lookupRequest())
            waiting()
            router.received(bob, lookupReply(id = 1))
            val first = waiting()

            // Act
            router.received(carol, lookupReply(id = 2))

            // Assert
            assertEquals(listOf(1, 0, 0), first.values.map { it.size })
            assertTrue(waiting().values.all { it.isEmpty() })
        }

    @Test
    fun aLookupReplyWithoutARouteOrMalformedIsDropped() =
        runTest {
            // Arrange
            val router = securedRouter()
            router.received(alice, lookupRequest())
            waiting()
            val malformed = lookupReply(id = 2).copyOf(LookupReply.CLASSICAL_LENGTH - 1)

            // Act
            router.received(bob, lookupReply(id = 1, salt = tag(4)))
            router.received(bob, malformed)

            // Assert
            assertTrue(waiting().values.all { it.isEmpty() })
        }

    @Test
    fun aReplyToThisNodesLookupIsTakenAndNotRelayed() =
        runTest {
            // Arrange: the reply's salt also has a route through alice.
            val router = securedRouter()
            val crypto = SodiumCryptoProvider
            val identity = identityKey(9)
            val target = NodeId(Derivations(crypto).nodeId(identity.publicKey))
            assertNotNull(lookups).find(target, SchedulerClock(testScheduler).wallClockMillis() + 60_000)
            runCurrent()
            val decoded = LookupRequest.decode(waiting().getValue(alice)[0])
            val request = assertIs<Decoded.Valid<LookupRequest>>(decoded).value
            router.received(alice, lookupRequest(salt = request.salt))
            waiting()
            val clock = SchedulerClock(testScheduler)
            val keys = StaticKeys(crypto.x25519KeyPair().publicKey, null)
            val certificate = IdentityCertificate.issue(crypto, clock, identity, keys)
            val key = crypto.x25519KeyPair()
            val (salt, lookupTag) = request.salt to request.lookupTag
            val sealed = LookupSeal(crypto).seal(key, request.ephemeralKey, salt, lookupTag, certificate.encode())

            // Act
            val reply = lookupReply(id = 1, salt = request.salt, key = key.publicKey, sealed = assertNotNull(sealed))
            router.received(bob, reply)

            // Assert
            assertTrue(waiting().values.all { it.isEmpty() })
            assertContentEquals(certificate.encode(), lookups?.certificate(target)?.encode())
        }

    @Test
    fun aSmallMessageOrReceiptRelayedWithoutARouteIsHeldAsRelayed() =
        runTest {
            // Arrange
            val router = router()
            val frames = listOf(message(hopLimit = 2, id = 1), receipt(2, tag(9)), read(3, tag(9)))

            // Act
            frames.forEach { router.received(alice, it) }

            // Assert
            val held = floods.holding.unicasts(wallMillis())
            assertEquals(listOf(1, 2, 3).map { messageId(it).toList() }, held.map { it.messageId.toList() })
            assertContentEquals(frames[0].copyOf().also { it[1] = 1 }, held[0].bytes)
            assertTrue(held.all { it.from == alice })
        }

    @Test
    fun aRelayedMessageAndItsHeldCopyAreMessagesForBroadcastPriorityAndReceiptsAreNot() =
        runTest {
            // Arrange
            val router = router()
            val frames = listOf(message(hopLimit = 2, id = 1), receipt(2, tag(9)), read(3, tag(9)))

            // Act
            frames.forEach { router.received(alice, it) }

            // Assert
            val kinds = listOf(Parcel.Kind.MESSAGE, Parcel.Kind.OTHER, Parcel.Kind.OTHER)
            assertEquals(kinds, lanes.drain(bob).map { it.kind })
            assertEquals(kinds, floods.holding.unicasts(wallMillis()).map { it.parcel().kind })
        }

    @Test
    fun aRelayedDeliveryReceiptsTombstoneDeletesTheHeldCopyItOpensAndIsKept() =
        runTest {
            // Arrange
            val router = router()
            router.received(alice, message(id = 1, commitment = tombstoneCommitment(TOMBSTONE_K)))

            // Act
            router.received(bob, receipt(2, tag(7), tombstones = listOf(Tombstone(messageId(1), TOMBSTONE_K))))

            // Assert
            val held = floods.holding.unicasts(wallMillis()).map { it.messageId.toList() }
            assertEquals(listOf(messageId(2).toList()), held)
            val kept = floods.tombstones.offered(wallMillis())
            assertEquals(listOf(messageId(1).toList()), kept.map { it.messageId.toList() })
        }

    @Test
    fun aRelayHoldsNoMessageThatAKeptTombstoneOpens() =
        runTest {
            // Arrange
            val router = router()
            router.received(bob, receipt(2, tag(7), tombstones = listOf(Tombstone(messageId(1), TOMBSTONE_K))))

            // Act
            router.received(alice, message(id = 1, commitment = tombstoneCommitment(TOMBSTONE_K)))
            router.received(alice, message(id = 3, commitment = tombstoneCommitment(TOMBSTONE_K)))

            // Assert
            val held = floods.holding.unicasts(wallMillis()).map { it.messageId.toList() }
            assertEquals(listOf(messageId(2).toList(), messageId(3).toList()), held)
        }

    @Test
    fun aFrameRelayedOnARouteARouteReplyAndAnUnknownTypeAreNotHeld() =
        runTest {
            // Arrange
            val router = router()
            router.received(bob, message(id = 1, source = tag(9), destination = OWN))
            val header = UnicastHeader(5, messageId(3), (nowSeconds() + 60).toUInt(), tag(6), tag(4))
            val reply = RouteReply(header, tag(4), 5u, 0)

            // Act
            router.received(alice, message(id = 2, destination = tag(9)))
            router.received(alice, reply.encode())
            router.received(alice, unicast(UNKNOWN_TYPE, 5, messageId(4), nowSeconds() + 60, tag(9), tag(8)))

            // Assert
            assertEquals(emptyList(), floods.holding.unicasts(wallMillis()))
        }

    @Test
    fun aCatchUpIsClaimedForOwnTagsAndActiveRoutesNotThroughItsSenderOnceEach() =
        runTest {
            // Arrange: a route to tag 9 through bob and to tag 6 through alice; message 5 was delivered here.
            // From alice, tag 6 is not claimed: its route leads back through alice.
            val router = router()
            router.received(bob, message(id = 1, source = tag(9), destination = tag(2)))
            router.received(alice, message(id = 2, source = tag(6), destination = tag(2)))
            router.received(bob, message(id = 5, destination = OWN))
            waiting()
            val held = listOf(OWN, tag(9), tag(7), tag(6), OWN).mapIndexed { index, tag -> held(10 + index, tag) }
            val delivered = LinkFrame.CatchUp.Held(messageId(5), OWN)

            // Act
            router.handOver.caughtUp(alice, held + delivered)
            router.handOver.caughtUp(carol, held)

            // Assert
            val grafts = waiting()
            assertEquals(
                listOf(10, 11, 14).map { LinkFrame.Graft(messageId(it)).encode().toList() },
                grafts.getValue(alice).map { it.toList() },
            )
            val graft = LinkFrame.Graft(messageId(13)).encode().toList()
            assertEquals(listOf(graft), grafts.getValue(carol).map { it.toList() })
        }

    @Test
    fun aClaimIsRepeatedOnceTheCatchUpWindowPassed() =
        runTest {
            // Arrange
            val router = router()
            router.handOver.caughtUp(alice, listOf(held(1, OWN)))
            waiting()
            advanceTimeBy(HandOver.CLAIM_WINDOW_MILLIS - 1)
            router.handOver.caughtUp(alice, listOf(held(1, OWN)))
            val within = waiting().getValue(alice)
            advanceTimeBy(1)

            // Act
            router.handOver.caughtUp(alice, listOf(held(1, OWN)))

            // Assert
            assertEquals(emptyList(), within)
            assertEquals(1, waiting().getValue(alice).size)
        }

    @Test
    fun aHeldFrameGoesOnARouteFoundToItsDestinationOnceAndNeverBackToItsLink() =
        runTest {
            // Arrange: the frame came from alice, which then shows a reverse route to tag 9.
            val router = router()
            router.received(alice, message(id = 1, destination = tag(9)))
            router.received(alice, message(id = 2, source = tag(9), destination = tag(2)))
            waiting()
            val held =
                floods.holding
                    .toward(tag(9), wallMillis())
                    .single()
                    .bytes
            val header = UnicastHeader(5, messageId(3), (nowSeconds() + 60).toUInt(), OWN, tag(9))
            val reply = RouteReply(header, tag(9), 5u, 0)

            // Act
            router.received(carol, reply.encode())
            val found = waiting()
            router.received(carol, message(id = 4, source = tag(9), destination = tag(2)))

            // Assert
            assertEquals(emptyList(), found.getValue(alice))
            assertContentEquals(held, found.getValue(carol).single())
            assertTrue(waiting().getValue(carol).none { it.contentEquals(held) })
        }

    @Test
    fun aHeldFrameGoesAtOnceWhenItsDestinationsRouteRequestPasses() =
        runTest {
            // Arrange
            val router = router()
            router.received(alice, message(id = 1, destination = tag(9)))
            waiting()
            val held =
                floods.holding
                    .unicasts(wallMillis())
                    .single()
                    .bytes
            val header = FloodHeader(5, messageId(2), (nowSeconds() + 60).toUInt())
            val request = RouteRequest(header, tag(4), tag(9), 4u, 0u, 2)

            // Act
            router.received(bob, request.encode())

            // Assert
            assertContentEquals(held, waiting().getValue(bob).single())
        }

    @Test
    fun aHeldFrameGoesAtOnceWhenAFrameFromItsDestinationPassesOrArrives() =
        runTest {
            // Arrange
            val router = router()
            router.received(alice, message(id = 1, destination = tag(9)))
            router.received(alice, message(id = 2, destination = tag(7)))
            waiting()
            val held = floods.holding.unicasts(wallMillis()).map { it.bytes }

            // Act
            router.received(bob, message(id = 3, source = tag(9), destination = tag(2)))
            router.received(carol, message(id = 4, source = tag(7), destination = OWN))

            // Assert
            val waiting = waiting()
            assertTrue(waiting.getValue(bob).any { it.contentEquals(held[0]) })
            assertTrue(waiting.getValue(carol).any { it.contentEquals(held[1]) })
        }

    private fun TestScope.wallMillis() = SchedulerClock(testScheduler).wallClockMillis()

    private fun held(
        id: Int,
        destination: ByteArray,
    ) = LinkFrame.CatchUp.Held(messageId(id), destination)

    private companion object {
        val SALT = tag(0x5a)
        val OWN = tag(0x55)
        val UNSECURED = Container.Unsecured(ByteArray(32), byteArrayOf())
        val TRANSPORT = Container.Transport(0u, ByteArray(17))
        val FLOOD_TYPE: Byte = 0x80.toByte()
        const val UNKNOWN_TYPE = 0x4e
        val TOMBSTONE_K = ByteArray(16) { 7 }
    }
}

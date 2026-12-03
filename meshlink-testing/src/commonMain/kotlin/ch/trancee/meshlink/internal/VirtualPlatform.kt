package ch.trancee.meshlink.internal

import ch.trancee.meshlink.InternalMeshLinkApi
import ch.trancee.meshlink.Limitation
import ch.trancee.meshlink.MeshPlatform
import ch.trancee.meshlink.Requirement
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull

/**
 * A [MeshPlatform] whose radio is [radio] on a [VirtualAir] and whose clock and randomness are the
 * air's. Its identity store draws each new identity's seed from [identities], so seeded tests get
 * the same node identities on every run. Nodes do their work on [dispatcher], which a test sets to
 * a dispatcher of its virtual-time scheduler.
 */
internal class VirtualPlatform(
    override val radio: VirtualRadio,
    override val clock: Clock,
    override val random: RandomSource,
    identities: RandomSource,
    override val dispatcher: CoroutineDispatcher,
) : PlatformPort {
    override val requirements: Flow<Set<Requirement>> = radio.requirements.filterNotNull()

    /** What a node on this platform runs without; tests set it. */
    override val limitations: MutableStateFlow<Set<Limitation>> = MutableStateFlow(emptySet())

    /** Whether the app runs in the background; tests set it. */
    override val background: MutableStateFlow<Boolean> = MutableStateFlow(false)

    /** Whether the device is in Doze; tests set it. */
    override val doze: MutableStateFlow<Boolean> = MutableStateFlow(false)

    /** The app's suspensions; tests emit them. */
    override val suspensions: MutableSharedFlow<Long> = MutableSharedFlow()

    override val identityStore: IdentityStore = SeededIdentityStore(identities)

    /** The lines written to [log], each `severity|shown|hidden`. */
    val logged: MutableList<String> = mutableListOf()

    override val log: PlatformLog = PlatformLog { severity, shown, hidden -> logged += "$severity|$shown|$hidden" }

    override val platformName: String = "Virtual"

    override val osVersion: String = "1"

    @OptIn(InternalMeshLinkApi::class)
    val meshPlatform: MeshPlatform = MeshPlatform.of(this)
}

/**
 * An [InMemoryIdentityStore] whose new identity is the Ed25519 key pair of a 32-byte seed drawn from
 * [random]; deleting the identity still gives the next node a new one.
 */
internal class SeededIdentityStore(
    private val random: RandomSource,
) : IdentityStore {
    private val stored = InMemoryIdentityStore()

    override fun loadOrCreate(crypto: CryptoProvider): Ed25519KeyPair =
        stored.loadOrCreate(
            object : CryptoProvider by crypto {
                override fun ed25519KeyPair(): Ed25519KeyPair =
                    crypto.ed25519KeyPair(ByteArray(SEED_BYTES) { random.nextInt(0, BYTE_VALUES).toByte() })
            },
        )

    override fun delete(): Boolean = stored.delete()

    private companion object {
        const val SEED_BYTES = 32
        const val BYTE_VALUES = 256
    }
}

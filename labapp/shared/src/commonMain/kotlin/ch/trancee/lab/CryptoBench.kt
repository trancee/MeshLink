package ch.trancee.lab

import ch.trancee.meshlink.crypto.sodium.SodiumCryptoProvider
import ch.trancee.meshlink.internal.CertificateCheck
import ch.trancee.meshlink.internal.CryptoProvider
import ch.trancee.meshlink.internal.CryptoResult
import ch.trancee.meshlink.internal.Derivations
import ch.trancee.meshlink.internal.IdentityCertificate
import ch.trancee.meshlink.internal.NoiseHandshake
import ch.trancee.meshlink.internal.NoiseKeys
import ch.trancee.meshlink.internal.NoisePattern
import ch.trancee.meshlink.internal.NoiseResult
import ch.trancee.meshlink.internal.NoiseRole
import ch.trancee.meshlink.internal.StaticKeys
import ch.trancee.meshlink.internal.SystemClock
import ch.trancee.meshlink.internal.WireProfile
import ch.trancee.meshlink.vectors.checkVectorFiles
import ch.trancee.meshlink.vectors.vectorFileNames
import kotlin.time.Duration
import kotlin.time.TimeMark

/**
 * The `crypto-bench` scenario (ticket 26): runs the spec [vectorFiles] on this phone, times each
 * primitive and each side of every link handshake (`XX`, `XXpsk3`, `XXhfs`, `XXhfs+psk3`) with [repetitions] on
 * [markNow]'s monotonic clock, and records the nearest-rank median and p95 in nanoseconds. A handshake
 * side does what bar C1 counts: its `writeMessage`/`readMessage` calls with fresh ephemeral keys, issuing
 * its certificate (one Ed25519 sign), validating the peer's (one verify) and `split`.
 *
 * Stops before the first step that starts after [deadline], so the phone reports `done` inside the run's duration.
 *
 * Returns the failures: a vector mismatch, a failed handshake, and bars C1 (`XXhfs` side median and p95
 * at most 50 ms) and C3 (ChaCha20-Poly1305 seal of 244 B and 2 KB, median at most 0.5 ms).
 */
internal class CryptoBench(
    private val recorder: Recorder,
    private val markNow: () -> TimeMark,
    private val repetitions: Repetitions = Repetitions(),
    private val vectorFiles: Set<String> = vectorFileNames,
    private val crypto: CryptoProvider = SodiumCryptoProvider,
    private val deadline: Duration = Duration.INFINITE,
) {
    private val failures = mutableListOf<String>()

    fun run(): List<String> {
        val start = markNow()
        val steps =
            listOf<Pair<String, () -> Unit>>("vectors" to ::checkVectors) +
                operations().map { (name, operation) -> name to { bench(name, operation) } } +
                PATTERNS.map { (label, pattern) -> label to { handshake(label, pattern) } }
        for ((name, step) in steps) {
            if (start.elapsedNow() >= deadline) {
                failures += "deadline: stopped after $deadline at $name"
                break
            }
            step()
        }
        return failures.toList()
    }

    private fun checkVectors() {
        try {
            recorder.record("vectors", "result" to "pass", "files" to checkVectorFiles(vectorFiles))
        } catch (failure: AssertionError) {
            failures += "vectors: ${failure.message}"
            recorder.record("vectors", "result" to "fail", "message" to failure.message)
        }
    }

    private fun bench(
        name: String,
        operation: () -> Unit,
    ) {
        val sample = measure(repetitions, markNow, operation)
        recorder.record(
            "bench",
            "operation" to name,
            "median_ns" to sample.medianNanos,
            "p95_ns" to sample.p95Nanos,
            "runs" to repetitions.timed,
        )
        if (name in SEAL_BAR_OPERATIONS && sample.medianNanos > SEAL_BAR_NANOS) {
            failures += "C3 $name: median ${sample.medianNanos} ns over $SEAL_BAR_NANOS ns"
        }
    }

    private fun operations(): List<Pair<String, () -> Unit>> {
        val x25519 = crypto.x25519KeyPair()
        val peer = crypto.x25519KeyPair()
        val identity = crypto.ed25519KeyPair()
        val signature = crypto.ed25519Sign(identity.seed, SHORT)
        val key = crypto.randomBytes(KEY_LENGTH)
        val nonce = ByteArray(NONCE_LENGTH)
        val small = ByteArray(SMALL_PAYLOAD)
        val large = ByteArray(LARGE_PAYLOAD)
        val mlKem = crypto.mlKem768KeyPair()
        val mlKemCiphertext = crypto.mlKem768Encapsulate(mlKem.publicKey).ok().ciphertext
        val xWing = crypto.xWingKeyPair()
        val xWingCiphertext = crypto.xWingEncapsulate(xWing.publicKey).ok().ciphertext
        return listOf(
            "x25519-keypair" to { crypto.x25519KeyPair() },
            "x25519-scalarmult" to { crypto.x25519(x25519.secretKey, peer.publicKey).ok() },
            "ed25519-sign" to { crypto.ed25519Sign(identity.seed, SHORT) },
            "ed25519-verify" to { check(crypto.ed25519Verify(identity.publicKey, SHORT, signature)) },
            "chacha20poly1305-seal-244" to { crypto.chaCha20Poly1305Seal(key, nonce, small, EMPTY) },
            "chacha20poly1305-seal-2048" to { crypto.chaCha20Poly1305Seal(key, nonce, large, EMPTY) },
            "sha256-2048" to { crypto.sha256(large) },
            "blake2b-2048" to { crypto.blake2b(KEY_LENGTH, large) },
            "hkdf-sha256" to { crypto.hkdfSha256Expand(crypto.hkdfSha256Extract(key, key), SHORT, KEY_LENGTH * 2) },
            "mlkem768-keypair" to { crypto.mlKem768KeyPair() },
            "mlkem768-encapsulate" to { crypto.mlKem768Encapsulate(mlKem.publicKey).ok() },
            "mlkem768-decapsulate" to { crypto.mlKem768Decapsulate(mlKem.secretKey, mlKemCiphertext) },
            "xwing-keypair" to { crypto.xWingKeyPair() },
            "xwing-encapsulate" to { crypto.xWingEncapsulate(xWing.publicKey).ok() },
            "xwing-decapsulate" to { crypto.xWingDecapsulate(xWing.secretKey, xWingCiphertext).ok() },
        )
    }

    private fun handshake(
        label: String,
        pattern: NoisePattern,
    ) {
        val postQuantum = pattern == NoisePattern.XX_HFS || pattern == NoisePattern.XX_HFS_PSK3
        val withPsk = pattern == NoisePattern.XX_PSK3 || pattern == NoisePattern.XX_HFS_PSK3
        val psk = crypto.randomBytes(KEY_LENGTH).takeIf { withPsk }
        val initiator = Party(postQuantum)
        val responder = Party(postQuantum)
        val runs =
            try {
                List(repetitions.warmUp + repetitions.timed) { handshakeOnce(pattern, psk, initiator, responder) }
                    .drop(repetitions.warmUp)
            } catch (failure: IllegalStateException) {
                failures += "handshake $label: ${failure.message}"
                return
            }
        listOf("initiator", "responder").forEachIndexed { index, side ->
            val sample = Sample.of(runs.map { it.nanos[index] })
            recorder.record(
                "handshake",
                "pattern" to label,
                "side" to side,
                "median_ns" to sample.medianNanos,
                "p95_ns" to sample.p95Nanos,
                "sent_bytes" to runs.first().sentBytes[index],
                "runs" to repetitions.timed,
            )
            val worst = maxOf(sample.medianNanos, sample.p95Nanos)
            if (postQuantum && worst > HANDSHAKE_BAR_NANOS) {
                failures +=
                    "C1 $label $side: median ${sample.medianNanos} ns, p95 ${sample.p95Nanos} ns " +
                    "over $HANDSHAKE_BAR_NANOS ns"
            }
        }
    }

    private fun handshakeOnce(
        pattern: NoisePattern,
        psk: ByteArray?,
        initiator: Party,
        responder: Party,
    ): HandshakeRun {
        val nanos = LongArray(2)
        val sent = IntArray(2)
        lateinit var initiatorHandshake: NoiseHandshake
        lateinit var responderHandshake: NoiseHandshake
        lateinit var message: ByteArray

        fun side(
            index: Int,
            step: () -> Unit,
        ) {
            nanos[index] += nanosOf(markNow, step)
        }
        side(INITIATOR) {
            initiatorHandshake = initiator.handshake(pattern, NoiseRole.INITIATOR, psk)
            message = initiatorHandshake.writeMessage(EMPTY).value()
        }
        sent[INITIATOR] += message.size
        side(RESPONDER) {
            responderHandshake = responder.handshake(pattern, NoiseRole.RESPONDER, psk)
            responderHandshake.readMessage(message).value()
            message = responderHandshake.writeMessage(responder.certificate()).value()
        }
        sent[RESPONDER] += message.size
        side(INITIATOR) {
            initiator.validate(initiatorHandshake.readMessage(message).value(), responder.nodeId)
            message = initiatorHandshake.writeMessage(initiator.certificate()).value()
            initiatorHandshake.split().value()
        }
        sent[INITIATOR] += message.size
        side(RESPONDER) {
            responder.validate(responderHandshake.readMessage(message).value(), initiator.nodeId)
            responderHandshake.split().value()
        }
        return HandshakeRun(nanos.toList(), sent.toList())
    }

    /** One side's long-lived keys; ephemeral and KEM keys are drawn fresh by each handshake. */
    private inner class Party(
        postQuantum: Boolean,
    ) {
        private val identity = crypto.ed25519KeyPair()
        private val static = crypto.x25519KeyPair()
        private val keys = StaticKeys(static.publicKey, if (postQuantum) crypto.xWingKeyPair().publicKey else null)
        private val profile = if (postQuantum) WireProfile.POST_QUANTUM else WireProfile.CLASSICAL
        val nodeId: ByteArray = Derivations(crypto).nodeId(identity.publicKey)

        fun handshake(
            pattern: NoisePattern,
            role: NoiseRole,
            psk: ByteArray?,
        ) = NoiseHandshake(crypto, pattern, role, EMPTY, NoiseKeys(static, psk))

        fun certificate(): ByteArray = IdentityCertificate.issue(crypto, SystemClock, identity, keys).encode()

        fun validate(
            certificate: ByteArray,
            peerNodeId: ByteArray,
        ) {
            val check = IdentityCertificate.validate(crypto, certificate, profile, peerNodeId, SystemClock)
            check(check is CertificateCheck.Valid) { "certificate refused: $check" }
        }
    }

    private class HandshakeRun(
        val nanos: List<Long>,
        val sentBytes: List<Int>,
    )

    private fun <T> NoiseResult<T>.value(): T =
        when (this) {
            is NoiseResult.Ok -> value
            is NoiseResult.Failed -> error("noise step failed: $failure")
        }

    private fun <T> CryptoResult<T>.ok(): T =
        when (this) {
            is CryptoResult.Ok -> value
            is CryptoResult.Failed -> error("crypto step failed: $reason")
        }

    private companion object {
        /** The link handshakes, each with its recorded label. */
        private val PATTERNS =
            listOf(
                "xx" to NoisePattern.XX,
                "xx+psk3" to NoisePattern.XX_PSK3,
                "xxhfs" to NoisePattern.XX_HFS,
                "xxhfs+psk3" to NoisePattern.XX_HFS_PSK3,
            )
        private val SEAL_BAR_OPERATIONS = setOf("chacha20poly1305-seal-244", "chacha20poly1305-seal-2048")
        private const val SEAL_BAR_NANOS = 500_000L
        private const val HANDSHAKE_BAR_NANOS = 50_000_000L
        private const val INITIATOR = 0
        private const val RESPONDER = 1
        private const val KEY_LENGTH = 32
        private const val NONCE_LENGTH = 12
        private const val SMALL_PAYLOAD = 244
        private const val LARGE_PAYLOAD = 2_048
        private val SHORT = "meshlink-lab".encodeToByteArray()
        private val EMPTY = ByteArray(0)
    }
}

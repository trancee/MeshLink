# 0004: libsodium as the crypto provider; Rust only as a test-only reference

Status: accepted (2026-11-01; ticket "Which crypto provider is approved, and is Rust part of it?"). Version: 9 (amended 2026-11-03, iPhone SE (2016) benchmark; 2026-11-14, native gates; 2026-11-14, Swift export list; 2026-11-15, full binding; 2026-11-29, host-test shims; 2026-12-06, MeshLink device benchmark; 2026-12-11, Linux host resource suffix; 2027-01-01, libsodium 1.0.23).

## Context

[ADR 0002](0002-noise-suites-and-handshake-patterns.md) and [ADR 0003](0003-installation-identity-key-model.md) need these primitives: X25519, Ed25519, ChaCha20-Poly1305, SHA-256/HKDF, ML-KEM-768, X-Wing, and HPKE with X-Wing. They must work at Android minSdk 26 and iOS 15, built with Xcode 16.4.

Facts verified 2026-11-01:

- **Platform crypto falls short.**
  - On Android, X25519 and Ed25519 need API 33, and ChaCha20-Poly1305 needs API 28.
  - Android has no ML-KEM, and `javax.crypto.KEM` is not in the public SDK.
  - Android's platform HPKE (API 37) offers only DHKEM-X25519.
  - Unbundled Conscrypt 2.8.0 has X-Wing, but adds 2.79 MB per arm64 ABI.
  - CryptoKit's ML-KEM and X-Wing need the iOS 26 SDK, which Xcode 16.4 doesn't have.
- **libsodium 1.0.22** (2026-04-09, ISC license) covers every primitive above:
  - `crypto_scalarmult`, `crypto_sign`, `crypto_aead_chacha20poly1305_ietf`, `crypto_hash_sha256` and `crypto_kdf_hkdf_sha256`;
  - `crypto_kem_mlkem768_*` and `crypto_kem_xwing_*`, each with deterministic variants for known-answer tests.
  
  Its X-Wing keeps a 32-byte seed, expands it with SHAKE256 and uses the SHA3-256 combiner. It has no HPKE and no Noise. HPKE is an open item on the [libsodium 1.0.x roadmap](https://doc.libsodium.org/roadmap). In [issue #1044](https://github.com/jedisct1/libsodium/issues/1044), the maintainer's conditions for accepting HPKE were: no heap allocation, capped inputs, and keys that can be exported.
- **Rust options:**
  - rust-hpke 0.15.1 tracks `draft-ietf-hpke-pq-04` and X-Wing draft-10.
  - RustCrypto `ml-kem` 0.3.4 and `x-wing` 0.1.1 (draft-06) are unaudited.
  - libcrux-ml-kem's formal verification covers its portable and AVX2 code, not the ARM NEON path.
  - aws-lc-rs has no X-Wing and needs a jitter-entropy workaround (cairn ADR 0024).
- **Noise libraries:** no maintained Kotlin Multiplatform Noise library exists. snow's `hfs` supports only Kyber1024, and clatter implements PQNoise rather than `hfs`.
- **HPKE draft:** `draft-ietf-hpke-pq-05` defines MLKEM768-X25519 (codepoint 0x647a) and ships test vectors in Appendix A.5. X-Wing itself is `draft-connolly-cfrg-xwing-kem-11`, an Independent Submission.
- **Cost:** ML-KEM-768 decapsulation takes about 140k cycles on a Cortex-A55 ([mlkem-native benchmarks](https://pq-code-package.github.io/mlkem-native/dev/bench/)), so speed doesn't decide the provider.

## Decision

- **Shipped provider: libsodium 1.0.23**, through an internal `CryptoProvider` interface in common code.
- **Binding:** a thin binding of our own: a JNI shim on Android and cinterop on iOS. It exposes only the functions MeshLink calls.
- **Build:**
  - Built from the pinned 1.0.23 source, with checksum and signature verification, using the upstream `dist-build` scripts.
  - Linked statically with symbols hidden, so it cannot clash with a host app's own copy of libsodium.
- **Protocol code in Kotlin common:**
  - Noise (`XX`, `XXpsk3`, `IK`, `XXhfs`, `XXhfspsk3`, `IKhfs`), HPKE base mode and the identity certificate are written once, over `CryptoProvider`.
  - No per-platform protocol logic.
- **Rust is not part of the shipped library.** It is approved only as a **test-only reference implementation**, never published or linked into an artifact. That implementation produces the second, independent set of vectors that ADR 0002 requires for `hfs`, the certificate and the nested seal. It uses:
  - rust-hpke;
  - RustCrypto `ml-kem`;
  - `x25519-dalek` and `ed25519-dalek`;
  - `chacha20poly1305`, `sha2` and `hkdf`.

  The toolchain baseline pins exact versions and records an E3 rationale for each crate.
- **X-Wing pin:** MLKEM768-X25519 (0x647a) as specified in `draft-ietf-hpke-pq-05`. Its Appendix A.5 vectors are a conformance gate for the provider. A failure goes back to the project owner rather than being patched around.
- **Gates:**
  - Native code is at most 1 MB per ABI.
  - Microbenchmarks of the primitives on the oldest Android and the oldest iPhone in the lab, recorded as T9 evidence.
  - Wycheproof, cacophony and hpke-pq vectors, plus MeshLink's own two-implementation vectors.
- **Provider swaps stay internal.** CryptoKit post-quantum on iOS 26+, a FIPS-validated module or a later signature suite may replace libsodium behind `CryptoProvider`. A swap never changes the wire format.
- **Upstream:**
  - **HPKE:** MeshLink implements HPKE itself and never waits for libsodium. After our HPKE passes the hpke-pq vectors, we draft an offer to contribute HPKE base mode to libsodium: X-Wing 0x647a, ChaCha20-Poly1305, capped inputs, no allocation. It goes in libsodium's Discussions as an "Ideas" thread, and posting needs the project owner's explicit approval. If libsodium releases HPKE, it replaces ours behind `CryptoProvider`.
  - **Noise:** not upstreamed. It is a protocol framework, `hfs` is unofficial, and it does not match libsodium's planned key-exchange API. Whether to publish MeshLink's Noise as a standalone artifact is decided with the module layout.
  - **X-Wing:** already in libsodium, so there is nothing to upstream.

## Dependency rationale (E3): libsodium

| Field | Rationale |
|---|---|
| Need | X25519, Ed25519, ChaCha20-Poly1305, SHA-256/HKDF, ML-KEM-768 and X-Wing on Android 26+ and iOS 15+ from one implementation |
| Maintenance | Active since 2013. Point release 1.0.22 came out 2026-04, plus frequent stable maintenance releases. Builds for Android and Apple XCFrameworks are maintained upstream. |
| License | ISC |
| Security | Third-party audit of the 1.0.x core (roadmap: "Security audit by a 3rd party [DONE]"). The ML-KEM and X-Wing code is new and unaudited, as it is in every candidate. Coverage comes from Wycheproof and hpke-pq vector gates plus the independent Rust reference. |
| Size | About 283 KB for an older arm64 build. The 1.0.22 size is unverified; the gate is at most 1 MB per ABI. |
| Transitives | None |
| Why platform or existing fails | Platform floors (above). The existing Kotlin libsodium wrapper lacks the KEM API and exposes the whole libsodium surface. |

## Alternatives

- **Rust core (RustCrypto + rust-hpke) through UniFFI:**
  - Pro: ready-made HPKE.
  - Rejected for the shipped library because of its costs: a Rust toolchain, UniFFI and cargo-ndk, a second language for contributors, larger artifacts and cairn-level binding proofs.
  - It stays as the test-only reference.
- **aws-lc-rs:** no X-Wing, and a jitter-entropy abort on real phones without a workaround.
- **Platform split with a bundled fallback:** two to three implementations to keep in agreement, plus Conscrypt's 2.79 MB.
- **libcrux:** verified ML-KEM, but its X-Wing tracks draft-06 and it publishes no size numbers.
- **Existing Kotlin wrappers** (cryptography-kotlin 0.6.0 has no ML-KEM; the libsodium Kotlin wrapper has no KEM API): coverage gaps.

## Consequences

- We own the JNI and cinterop glue, the HPKE code and the Noise state machine. They need their own tests, fuzzing and S6 review.
- The libsodium build joins the toolchain baseline: NDK/CMake, cinterop definitions and XCFramework packaging.
- Results from the X-Wing vector gate can reopen this decision.

## Amendments

2026-11-03, iPhone SE (2016) benchmark ([evidence](../evidence/2026-11-se2016-bench/README.md)):

- **Hidden symbols need an explicit export list.** A plain static link does not hide them: the benchmark's `MeshLinkKit` framework exported 228 libsodium symbols. The XCFramework and the Android shared library therefore build with an export allow-list (`-exported_symbols_list` on Apple, a version script on Android) that exports only MeshLink's own API. A CI gate inspects the built binaries with `nm` and fails if any `sodium_` or `crypto_` symbol is exported.
- **Speed on the slowest supported iPhone (T9):** on the SE 2016 with iOS 15.8, all crypto of one post-quantum link handshake (`XXhfs`) took under 0.8 ms median per side, and a post-quantum first message (`IKhfs` plus HPKE X-Wing, 1 KB) under 0.8 ms per side. ChaCha20-Poly1305 took 1.8 µs for 244 B. The X-Wing and hpke-pq vectors matched on the device. Crypto cost is negligible against the radio budgets of ADR 0008.

2026-11-14, native gates (0.1.0 backlog ticket "Hash, generate identities and draw randomness through a minimal `CryptoProvider`"):

- **What "1 MB" measures.** 1,000,000 bytes, the stricter decimal reading.
  - Android: the stripped JNI shim per ABI, the whole native payload MeshLink adds to an app. Measured 2026-11-14: arm64-v8a 144,632 B, armeabi-v7a 188,252 B, x86_64 229,008 B.
  - iOS: the sum of every member's segments (`size`, `dec` column) in each slice's `libsodium.a`. Dead-code stripping keeps a framework's share smaller, so this is an upper bound that doesn't change as `:meshlink` starts calling crypto. Measured 2026-11-14: `ios-arm64` 235,397 B, `ios-arm64-simulator` 247,105 B.
- **Symbol rule.** A binary fails if it exports a symbol starting with `sodium_`, `crypto_` or `randombytes_` (an optional leading `_` for Mach-O), or exports or imports a symbol matching `aes`, `aegis` or `ipcrypt` at the start or after `_`, ignoring case. `randombytes_` widens the 2026-11-03 rule: it is libsodium API too.
- **Where the gates run.** `check` runs the Android shim gates on Linux CI with the NDK's `llvm-nm`. The macOS job checks the iOS archives' size and the release `MeshLinkKit` slices' symbols with `xcrun nm`. The framework's export allow-list is `meshlink/MeshLinkKit.exports`: its Objective-C classes and Swift module symbols only.
- **Klib ABI dump.** `:meshlink`'s iOS klibs now need the libsodium cinterop, which runs only on a Mac. `meshlink/gradle.properties` sets `kotlin.native.enableKlibsCrossCompilation=false` for that module only, so off-Mac hosts infer the iOS dump from the committed one instead of writing an empty dump. `:meshlink-testing`, whose main code depends on `:meshlink`, sets the same in `meshlink-testing/gradle.properties`. The macOS job runs `checkKotlinAbi` against the real klibs.

2026-11-14, Swift export list (0.1.0 backlog ticket "Create, start, stop and close a node through the public API"):

- **Which Swift symbols are the module's.** A Swift symbol whose mangled name contains an `MLK` class or `MeshLinkKit`. SKIE's Swift extensions on the Objective-C classes mangle with a compressed module name (`$sSo11MLKMeshLinkC04MeshB3KitE5startyyYaKF`), so the earlier `$s11MeshLinkKit` prefix left them out and a Swift app that called `start()` failed to link. The export list now admits `_$s*MLK*` and `_$s*11MeshLinkKit*`. Measured on both release slices: 708 Swift symbols, every other export an `MLK` Objective-C class or metaclass.

2026-11-15, full binding (0.1.0 backlog ticket "Complete `CryptoProvider` with every profile's primitives"):

- **Bound functions.** The shim and the iOS cinterop now bind X25519 (`crypto_scalarmult`), Ed25519 detached sign and verify and seeded key pairs, IETF ChaCha20-Poly1305, SHA-256, HKDF-SHA-256 extract and expand, ML-KEM-768 and X-Wing key generation, encapsulation and decapsulation, each also from a seed. Nothing else in libsodium is reachable from Kotlin.
- **Typed failures.** A wrong-length key, nonce, seed or ciphertext throws `IllegalArgumentException` before any native call: that is a caller bug. A refusal caused by peer data returns `CryptoResult.Failed`: `INVALID_PUBLIC_KEY` for a low-order X25519 key or an ML-KEM public key that fails its modulus check, `INVALID_CIPHERTEXT` for an X-Wing ciphertext whose X25519 share has low order, and `AUTHENTICATION_FAILED` for an AEAD tag that doesn't verify or a ciphertext shorter than the tag. A tampered ML-KEM or X-Wing ciphertext otherwise decapsulates by implicit rejection to a key different from the sender's. An Ed25519 signature that isn't 64 bytes verifies as `false`.
- **X-Wing vector scope.** The draft-ietf-hpke-pq-05 Appendix A.5.1 test covers only the KEM fields (seeds, keys, ciphertext, shared secret); the HPKE fields wait for the HPKE ticket. ML-KEM vectors come from ACVP-Server commit `975de31eb83d87039ec88934fdc47d8c312b892d`.
- **One binding object per family.** `CryptoProvider` extends `Hashing`, `Signatures`, `KeyAgreement`, `Aead`, `KeyEncapsulation` and `RandomBytes`, and `SodiumCryptoProvider` delegates each to one internal object with its own `expect`/`actual` files and, on Android, its own JNI class (`SodiumHashingJni`, `SodiumClassicalJni`, `SodiumKemsJni`, `SodiumRandomJni`) registered in `JNI_OnLoad` and kept by the consumer R8 rules. This keeps every file, object and interface within detekt's `TooManyFunctions` limit without a suppression. The interfaces declare no default methods: Kotlin compiles them to `DefaultImpls` bridges that no test executes, which breaks Kover's 100 %.
- **Measured size, 2026-11-15.** Android shim: arm64-v8a 201,672 B, armeabi-v7a 311,888 B, x86_64 295,520 B. iOS `libsodium.a`: unchanged at `ios-arm64` 235,397 B and `ios-arm64-simulator` 247,105 B. All stay below 1,000,000 B.

2026-11-29, host-test shims (0.1.0 backlog ticket 84 "Ship the libsodium host shims for app JVM tests"):

- **Problem.** An app's JVM host test that runs MeshLink through the published `meshlink-testing` failed with `UnsatisfiedLinkError: no meshlink_sodium in java.library.path`: the Android AAR carries only the Android ABIs' shims, and MeshLink's own host tests find theirs through the build's `java.library.path`.
- **Where the shims ship.** `meshlink-testing`'s Android artifact carries the macOS arm64 and Linux x86_64 shims as Java resources under `ch/trancee/meshlink/crypto/sodium/host/<host>/`. They never go into `meshlink-crypto-sodium`'s AAR, because an AAR's Java resources are merged into the app's APK. The `meshlink.sodium-host-shims` build plugin packs them: the build's own host shim from `:meshlink-crypto-sodium`, plus the `<host>/` directories under `-Pmeshlink.hostShims=DIR`. With `meshlink.publish` set, a missing host fails the build, so the release's Linux job hands its shim to the macOS job.
- **How they load.** One `SodiumLibrary` object loads the library once for all four JNI classes: first `System.loadLibrary("meshlink_sodium")`, then, on failure, the matching resource extracted to a temporary file and `System.load`. Another host, or no `meshlink-testing` on the classpath, throws `UnsatisfiedLinkError` that names the supported hosts or the missing dependency, with the original error as its cause.
- **Proof.** `tools/maven-consumer/test.sh` runs a consumer's JVM host test that delivers one message between two `VirtualMesh` nodes from the published artifacts. See [release preflight](0019-release-versioning-and-api-compatibility.md) for both host checks.

2026-12-06, MeshLink device benchmark (0.1.0 backlog ticket 26 "Prove the secured profiles and crypto speed on real phones", [evidence](../evidence/2026-12-06-crypto-bench/README.md)):

- **Measured, not prototyped.** The `crypto-bench` lab scenario timed MeshLink's own `CryptoProvider` and handshakes, through JNI and Kotlin/Native, on `se2016` (iOS 15.8) and `p10lite` (Android 8.0). Every on-device vector matched on both phones: X-Wing A.5, Wycheproof, hpke-pq, cacophony and MeshLink's own.
- **Corrects the 2026-11-03 figure.** On `se2016`, all crypto of one post-quantum link handshake (`XXhfs`) takes under 1 ms median per side: 971 µs as initiator and 889 µs as responder, against 790 and 729 µs for the prototype. The classical `XX` handshake takes about 745 µs per side. Single primitives are slower than in the prototype: ed25519 signing is 2.3× slower and ML-KEM-768 about 1.6×. On `p10lite`, one side of a handshake takes 2.0–2.5 ms.
- **Owner accepted the numbers (2026-12-06).** Crypto cost stays negligible against the radio: in the paired device runs, app start to first secured link took about 0.8–9 s ([evidence](../evidence/2026-12-06-secured-profiles/README.md)). ADR 0002's latency safeguard is not triggered.

2026-12-11, Linux host resource suffix ([PR #268](https://github.com/trancee/MeshLink/pull/268)):

- **Problem.** Android Gradle Plugin drops `.so` files from Java resources. The signed Android artifact was missing the Linux host shim even though staging contained it.
- **Decision.** Package the Linux shim as `libmeshlink_sodium.so.bin` and extract its unchanged bytes to a temporary `.so` for the JVM to load. Keep it a classpath resource, not an Android ABI library. The input filename and macOS resource name stay unchanged.
- **Migration.** Rebuild and test the paired `meshlink-testing` and `meshlink-crypto-sodium` artifacts before publication. No published versions used the old resource name.

2027-01-01, libsodium 1.0.23 (ADR 0005, 2027-01-01 amendment):

- **Update.** The pin moves to 1.0.23 (`libsodium.properties`). Its minisign signature verifies against the pinned key, and the build still checks the tarball's SHA-256.
- **No change to MeshLink's primitives.** 1.0.23 adds ML-DSA-44, SLH-DSA and hardware SHA-256, and drops WASI. MeshLink binds none of these, and every provider vector runs on the new build.

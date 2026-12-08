# 0011: Modules, feature toggles and presets

Status: accepted (2026-11-03; ticket "How are modules cut, and how do feature toggles and presets work?"). Version: 16 (amended 2026-11-02, ADR 0013; 2026-11-03, ADRs 0014 and 0015; 2026-11-08, ADRs 0017 and 0019, and the stage F simulation; 2026-11-13, coordinates and names; 2026-11-13, toolchain decision; 2026-11-13, 0.1.0 scope; 2026-11-14, libsodium size; 2026-11-14, test-only edge; 2026-11-15, dependency-only internal artifacts; 2026-11-19, density classes built; 2026-11-25, presets and toggles built; 2026-12-08, lab test edge).

## Context

MeshLink must be modular and configurable, yet easy to use. Earlier decisions constrain how:

- **Relaying is universal (ADR 0008):** every node receives and relays every frame type, and density classes change only local forwarding behavior. A feature can therefore never be optional on the wire.
- **Compatibility (ADR 0007):** only the mesh ID, security profile and mesh key must match across a mesh; presets are local to a node.
- **Crypto (ADR 0004):** libsodium is the only native dependency (static, symbols hidden, at most about 1 MB per Android ABI). Every other feature (routing, broadcast, receipts, store-and-forward, L2CAP CoC) is pure Kotlin, so splitting it into its own artifact saves no dependency and little size.
- **Thin platform code (Constitution C2, T3):** logic lives in common code; platform code is adapters.
- **Simplicity (Constitution D1, D2):** no speculative extension points or splits.

Verified sources:

- Kotlin docs, [Swift package export setup](https://kotlinlang.org/docs/multiplatform/multiplatform-spm-export.html): several Kotlin modules for Swift must be combined into one umbrella module, exported as one XCFramework. The recommended layout keeps `Package.swift` in a separate Git repository, because SwiftPM versions packages by Git tags, which can conflict with the project's own tags.
- Kotlin docs, [Apple framework export](https://kotlinlang.org/docs/multiplatform/multiplatform-build-native-binaries.html): "Usage of several Kotlin/Native frameworks in a Swift application is limited"; the remedy is an umbrella framework that exports the modules. Exporting a dependency disables dead-code elimination for it.
- Apple, [Distributing binary frameworks as Swift packages](https://developer.apple.com/documentation/xcode/distributing-binary-frameworks-as-swift-packages): a remote `binaryTarget` points to a ZIP archive with the XCFramework at its root, verified by a checksum from `swift package compute-checksum`.

Consequence of the second source: a separate `meshlink-testing` Kotlin framework next to the production framework is the limited setup the docs warn against; putting it inside the umbrella would ship test code in production (Constitution E5). ADR 0007 decision 15 is amended below.

## Decision

1. **Published artifacts (v1):**

   | Artifact | Channel | Contents |
   |---|---|---|
   | `meshlink` | Maven | Every feature and the libsodium binding (Android and Kotlin/Native klibs) |
   | `meshlink-testing` | Maven | The in-memory fake mesh for Kotlin and Android tests |
   | `MeshLinkKit.xcframework` | ZIP release asset | One umbrella framework with every feature and libsodium |
   | `MeshLink` Swift package | `meshlink-swift` repository | `binaryTarget` for the XCFramework, the Swift overlay and `MeshLinkTesting` |

   There is no crypto-free artifact and no per-feature artifact in v1. The internal module boundaries (decision 2) allow a later split without breaking callers.

2. **Internal Gradle modules:**

   | Module | Holds | Depends on |
   |---|---|---|
   | `:meshlink-core` | Platform-free logic: protocol, routing, density, Noise, `CryptoProvider` interface, config and presets | Kotlin standard library, kotlinx.coroutines |
   | `:meshlink-crypto-sodium` | The libsodium binding (JNI and cinterop) and its native build | `:meshlink-core` |
   | `:meshlink` | Android and iOS adapters (BLE, lifecycle) and the public API; the published umbrella | `:meshlink-core`, `:meshlink-crypto-sodium` |
   | `:meshlink-testing` | The fake mesh | `:meshlink` |

   `:meshlink-core` and `:meshlink-crypto-sodium` are not published on their own. A build check enforces the dependency direction (see the 2026-11-13 toolchain amendment).

3. **Noise:** no standalone Noise artifact in v1. Noise lives in `:meshlink-core` behind `CryptoProvider` as internal API.

4. **Swift testing:** `meshlink-testing` serves Kotlin and Android tests only. Swift apps get `MeshLinkTesting`, a pure Swift SwiftPM target with a protocol-based fake. It contains no Kotlin and is never linked into an app target. A test-variant XCFramework was rejected: it doubles the binary hosting, CI and versions.

5. **Swift package location:** `Package.swift`, the Swift overlay and `MeshLinkTesting` live in a separate repository, `meshlink-swift`. The main repository's release publishes the XCFramework ZIP and checksum; CI then updates `meshlink-swift`. Development uses a path-based `Package.swift` under `swift/` in the main repository. Creating the repository needs explicit approval.

6. **Build logic:** an included build, `build-logic/`, holds the convention plugins (Kotlin Multiplatform targets, detekt, Kover, Dokka, publishing) and the docs and governance tasks of ADR 0006 (`checkDependencyRegister`, region sync, reference generation).

7. **Hashing in the unsecured profile:** every profile links libsodium (decision 1), so mesh tags use libsodium's BLAKE2b in every profile. There is no platform SHA-256 path.

8. **Toggle rule:** a toggle governs only local origination, holding of other nodes' messages, or local radio use. It never changes relaying, parsing or the wire format: a node with a feature off still parses and relays that feature's frames.

9. **No relay-off mode:** v1 has no leaf or relay-off mode, because it would break ADR 0008's assumption that every node relays, on which the simulation evidence rests. Revisit only with new simulation evidence.

10. **Toggles (v1):**

    | Toggle | Default | Notes |
    |---|---|---|
    | Routed unicast | on | Off means direct-only sending |
    | Broadcast origination | on | Relaying is unaffected |
    | Receipts requested | from the preset | Per-send options override it; semantics are decided later |
    | Holding for others | from the preset | ADR 0008 limits apply |
    | L2CAP CoC upgrade | on | ADR 0009; Android 8 and 9 stay GATT only |
    | Extended advertising | off | ADR 0010; deferred beyond 0.1.0 (see Amendments) |
    | iOS Live Activity hook | off | Opt-in; the host app owns the activity (ADR 0010); deferred beyond 0.1.0 (see Amendments) |
    | Density | automatic | An app may pin a class (ADR 0008) |
    | Default message lifetime | from the preset | Validation rejects values under 120 s |

11. **Preset mechanism:** a preset is a named set of default values. The DSL block overrides them, and validation runs on the merged result. `describe()` prints every effective value with its source: `preset`, `override` or `default`. The preset reference table is generated from code (ADR 0006).

12. **Built-in presets (draft):** only the decided knobs. Lifetime, size cap and power values are filled in by later tickets.

    | Preset | Density | Sending | Holding | Receipts |
    |---|---|---|---|---|
    | `OfflineChat` | automatic | unicast and broadcast | on | on |
    | `EmergencyBroadcast` | automatic | broadcast first, unicast on | on | off |
    | `ProximityDiscovery` | automatic | direct-only unicast | off | off |
    | `LocalMultiplayer` | pinned low | unicast and broadcast | off | off |
    | `FieldTeams` | automatic | unicast and broadcast | on | on |

13. **Background behavior:** not a preset value. The host app owns background modes and Android foreground services; MeshLink documents per-preset recommendations in a how-to guide. A preset never requests permissions or modes.

## Alternatives

- **One artifact per feature (routing, broadcast, store-and-forward):** every feature's frames must be parsed and relayed anyway (ADR 0008), so the code ships regardless; the split only adds versions to align.
- **A crypto-free artifact for the unsecured profile:** saves libsodium's size, but doubles the iOS framework and the test matrix. Deferred until an app asks for it; decision 2 keeps the split possible.
- **A standalone Noise artifact:** no consumer needs it in v1, and publishing it freezes an internal API.
- **A second Kotlin framework for Swift tests:** the limited multi-framework setup the Kotlin docs warn against.
- **A test-variant XCFramework:** works, but doubles binary hosting, CI and versioning.
- **`Package.swift` at the main repository's root:** simpler, but SwiftPM tags then share the project's tag namespace, and SwiftPM clones the whole Kotlin repository.
- **A leaf or relay-off mode:** saves battery on a few nodes, but invalidates the routing evidence.
- **Presets that fix a density class:** rejected by ADR 0008; only `LocalMultiplayer` pins low, for latency.

## Risks

- **Size without crypto:** unsecured-only apps carry libsodium. Mitigation: measure the size with the first build; split later if it matters.
- **Swift fake drift:** `MeshLinkTesting` is hand-written Swift and can diverge from the Kotlin fake. Mitigation: both run the same reference scenarios (ADR 0007) in CI.
- **Two repositories:** a release must update `meshlink-swift` atomically with the XCFramework ZIP. Mitigation: one release workflow does both, and a smoke test resolves the published package.
- **Draft presets:** values depend on open tickets (receipts, store-and-forward, size cap, power).

## Consequences

- The first Gradle code creates the four modules of decision 2 and `build-logic/`.
- The Swift overlay of ADR 0007 decision 14 gains a Swift protocol that `MeshLink` conforms to, so `MeshLinkTesting` can fake it. The overlay stays idioms only (T3).
- The receipts, store-and-forward, message size and power tickets fill the preset table; the generated reference replaces the draft.
- The release ticket designs the two-repository release and the `meshlink-swift` smoke test.

## Amendments

2026-11-02, message lifecycle ([ADR 0013](0013-message-lifecycle-and-receipts.md)):

- **Toggles (decision 10):** "Receipts requested" becomes two values, `readReceipts.requestByDefault` and `readReceipts.send`. Delivery receipts are always on.
- **Presets (decision 12):** the Receipts column means read receipts, with both values on for `OfflineChat` and `FieldTeams` and off for the rest.

2026-11-03, store-and-forward ([ADR 0014](0014-store-and-forward.md)):

- **Default message lifetime (decision 10):** validation also rejects values over 1 h. Preset defaults: `OfflineChat` 30 min; `FieldTeams` and `EmergencyBroadcast` 1 h; `ProximityDiscovery` and `LocalMultiplayer` 120 s.

2026-11-03, message size ([ADR 0015](0015-message-size-and-compression.md)):

- **Toggles (decision 10):** `limits.maxUnicastPayload` (4 KiB to 128 KiB) and `limits.maxBroadcastPayload` (at most 1 KiB) may only lower the protocol caps.
- **Presets (decision 12):** unicast cap 128 KiB for `OfflineChat`, `LocalMultiplayer` and `FieldTeams`; 4 KiB for `EmergencyBroadcast` and `ProximityDiscovery`. Broadcast cap 1 KiB for all.

2026-11-08, testing architecture ([ADR 0017](0017-testing-architecture.md)):

- **`meshlink-testing` (decision 1):** holds `VirtualAir`, the seeded in-memory radio, and runs real MeshLink nodes over it. MeshLink's own multi-node tests live in its `commonTest` and use the same fake; Kover merges it with `:meshlink`.

2026-11-08, release and versioning ([ADR 0019](0019-release-versioning-and-api-compatibility.md)):

- **Swift package (decision 5):** the release workflow updates `meshlink-swift`'s `Package.swift` with the URL and checksum through a GitHub App token, tags the same version, and runs a fresh SwiftPM consumer build as the smoke test. All artifacts share one version.

2026-11-08, power policy ([stage F evidence](../evidence/2026-11-routing-simulation/README.md#stage-f-store-and-forward-conversation-routes-lookups-and-power), simulated; ADR 0008):

- **Built-in presets (decision 12):** a new knob, `power`, with two values: `Balanced` and `Responsive`. Each sets the scan schedule per density class (ADR 0008). `ProximityDiscovery` and `LocalMultiplayer` use `Responsive`; `OfflineChat`, `EmergencyBroadcast` and `FieldTeams` use `Balanced`. `LocalMultiplayer` is pinned to the low class, so it always scans 4 s on / 2 s off. Apps can override the knob. Background scanning is set by the operating system, so no preset promises background discovery latency.

2026-11-13, coordinates and names (0.1.0 map ticket "What are MeshLink's Maven coordinates, Kotlin package and Swift module names?"):

- **Maven Central (decision 1):** namespace `ch.trancee`, verified through a DNS TXT record on `trancee.ch` ([Sonatype: register a namespace](https://central.sonatype.org/register/namespace/); a domain namespace covers every groupId under it). groupId `ch.trancee.meshlink`; artifact IDs `meshlink` and `meshlink-testing`. The Kotlin Multiplatform plugin adds the per-target artifacts. The domain must stay registered: if it lapses, someone else could claim the namespace.
- **Kotlin packages (decision 1):** the public API lives in `ch.trancee.meshlink`, the test kit in `ch.trancee.meshlink.testing`, and internals under `ch.trancee.meshlink.internal`. The Android library `namespace` is `ch.trancee.meshlink`.
- **Apple binary (decision 1):** the XCFramework `baseName` is `MeshLinkKit`, so its Swift module is `MeshLinkKit`; its bundle ID is `ch.trancee.meshlink.kit` (ADR 0005 sets it through `binaryOption("bundleId", …)`).
- **Swift package (decision 5):** repository `trancee/meshlink-swift`, package name `MeshLink`, products and modules `MeshLink` (the overlay, which re-exports `MeshLinkKit`) and `MeshLinkTesting`.
- These names are fixed from 0.1.0. Renaming any of them breaks every consumer and needs a new major version (ADR 0019).

2026-11-13, toolchain decision (0.1.0 map ticket "Which toolchain and build checks does the first build start on?"):

- **Dependency-direction check (decision 2):** a convention plugin in `build-logic/`, with no new dependency, applied to every module. It reads each configuration's `ProjectDependency.path` (including KMP source-set and test configurations) and fails `check` when a module depends on a project outside its allow-list: `:meshlink-core` → none; `:meshlink-crypto-sodium` → `:meshlink-core`; `:meshlink` → both; `:meshlink-testing` → `:meshlink`. One test proves that a forbidden edge fails (T1).
- **Rejected:** modules-graph-assert (a new dependency and E3 row for four rules; KMP configurations must be listed by hand); dependency-analysis-gradle-plugin, Konsist and ArchUnit (they don't check the Gradle module graph).

2026-11-13, 0.1.0 scope (owner decision, 0.1.0 backlog review):

- **Toggles (decision 10):** the iOS Live Activity hook and the extended-advertising toggle are deferred beyond 0.1.0. 0.1.0 has neither toggle and uses legacy advertising only ([ADR 0010](0010-discovery-and-advertising.md) amendment). Both return, off by default, in the release that implements them.

2026-11-14, libsodium size (0.1.0 backlog ticket "Build libsodium from verified source for the host, Android and iOS"; [ADR 0005](0005-toolchain-and-dependency-baseline.md), same-date amendment):

- **Risk "Size without crypto" answered:** libsodium 1.0.22 (`-Os`, `--enable-minimal`) adds, linked with every primitive MeshLink uses (ML-KEM-768, X-Wing, X25519, Ed25519, ChaCha20-Poly1305 IETF, HKDF-SHA256, SHA-256, BLAKE2b, `randombytes_buf`) and stripped: 189 KB to an arm64-v8a shared object, 302 KB on armeabi-v7a, 284 KB on x86_64, and 150 KB to an `ios-arm64` app (150 KB on the simulator). Each is under ADR 0004's limit of about 1 MB per Android ABI.
- **Decision 2 holds:** an unsecured-only app pays at most about 0.3 MB per Android ABI and 0.15 MB on iOS, so a crypto-free artifact stays deferred until an app asks for it.
- **Method:** a probe C file calling those functions, linked with `-Os` and `--gc-sections` (`-dead_strip` on Apple), stripped, minus the same link with an empty function.

2026-11-14, test-only edge (owner decision, 0.1.0 backlog ticket "Open an `Unsecured` link with `PLAIN_HELLO`"):

- **Dependency-direction check (decision 2):** test configurations of `:meshlink-testing` may also depend on `:meshlink-crypto-sodium`. Its multi-node tests build fake peers whose mesh digests, NodeIds and advertisements need the real crypto provider. Main configurations keep the allow-list above, and test configurations never publish, so consumers see no new edge. TestKit cases prove the edge passes in tests and fails in main code.
- **Rejected:** `@InternalMeshLinkApi` crypto helpers in `:meshlink` (public ABI used only by tests); fakes that learn values from real helper nodes (more complex, brittle tests).

2026-11-15, dependency-only internal artifacts (owner decision 2026-11-13; 0.1.0 backlog ticket "Prove Maven-local consumer resolution of every artifact"):

- **Published artifacts (decision 1):** `meshlink-core` and `meshlink-crypto-sodium` are also published to Maven, with the same groupId and version, because the `meshlink` POM and Gradle module metadata name them and a consumer can't resolve `meshlink` without them. They are dependency-only internal artifacts: no API guarantee, outside the ABI and SemVer promise of [ADR 0019](0019-release-versioning-and-api-compatibility.md), with an empty javadoc JAR and no ABI dump or Dokka. Their POM descriptions say so. Consumers depend on `ch.trancee.meshlink:meshlink` only.
- **Decision 2 reconciled:** "not published on their own" now means that they are never a consumer's entry point, not that they are absent from Maven. The `meshlink.internal-library` convention plugin in `build-logic/` applies the shared Maven publishing to them.
- **Proof:** `tools/maven-consumer/test.sh` publishes every module into a temporary repository, checks each POM, and fails unless a generated Kotlin Multiplatform consumer that depends only on `meshlink` resolves `meshlink-core` and `meshlink-crypto-sodium` on Android and both iOS targets. CI runs it in the macOS job.

2026-11-19, density classes built (ticket 36; ADR 0008):

- **Built-in presets (decision 12):** `Responsive` low scans 4 s on / 2.5 s off, so `LocalMultiplayer`, pinned to the low class, scans 4 s on / 2.5 s off, not 4/2. Scan starts stay under AOSP's limit of 5 per 30 s (library rule R11).

2026-11-25, presets and toggles built (ticket 53; owner decisions):

- **Broadcast priority (decision 12):** `EmergencyBroadcast`'s "broadcast first" is the new toggle `broadcastPriority`. It is off by default, on in `EmergencyBroadcast`, and an app may set it either way.
  - With it on, a node queues each broadcast, its own or relayed, just ahead of the first unicast message waiting on a link. It stays behind every frame queued ahead of that message, such as earlier broadcasts, receipts and control frames.
  - A waiting message lets at most 3 broadcasts go ahead of it, so unicast messages keep at least one write in four on a busy link.
  - It only reorders this node's writes. Nothing is dropped and the wire is unchanged, so decision 8 holds.
- **Flood (decision 12):** a seeded `VirtualAir` prototype tested whether one member flooding broadcasts can turn priority against unicast ([evidence](../evidence/2026-11-broadcast-priority/README.md), simulated only).
  - It can't. A flood harmed unicast and honest broadcasts about equally with priority on or off.
  - A per-link budget deciding which relayed broadcasts get priority changed nothing measurable, so it is not built.
  - Only dropping relayed broadcasts over a per-link budget restored delivery. It also cut honest broadcasts that share the flooded link, so per-neighbor admission control is decided separately (ticket 74).
  - Priority does help honest broadcasts on an overloaded mesh: in low-density cells their coverage rose from 0.38–0.80 to 0.53–0.96.
- **Toggles (decision 10):** the L2CAP CoC upgrade is the public `l2capUpgrade` setting, on by default and not a preset value; the internal `MeshLink.coc` switch is removed. The read receipt values are `readReceipts.requestByDefault` and `readReceipts.send`. Density is `Density.Automatic` or `Density.Pinned(DensityClass)`.
- **Preset mechanism (decision 11):** `Preset.Custom(name, base) { … }` starts from `base`'s values, and its block sets them with the same `PresetSettings` properties as the `meshLinkConfig` block. `describe()` labels a value `default` only for settings that no preset sets (`meshKey`, `l2capUpgrade`).
- **Generated reference (decision 12 and Consequences):** `ConfigReferenceTest` generates [`configuration.md`](../reference/configuration.md) and [`presets.md`](../reference/presets.md) from the Kotlin source and fails when they differ; `./gradlew updateReference` rewrites them. [`presets.md`](../reference/presets.md) replaces the draft table of decision 12, and the "Draft presets" risk is closed.

2026-12-08, lab test edge (ticket 43):

- **Dependency-direction check (decision 2):** test configurations of `:labapp-shared` may also depend on `:meshlink-testing`. Its tests run the `mesh-line-*` lab scenarios on a `VirtualMesh` before they run on phones. Nothing depends on the lab apps and test configurations never publish, so no consumer sees the edge.

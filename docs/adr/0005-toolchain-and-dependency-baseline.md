# 0005: Toolchain and dependency baseline

Status: accepted (2026-11-01; ticket "What is the toolchain and dependency baseline?"). Version: 17 (amended 2026-11-08, ADRs 0017 and 0019; 2026-11-13, toolchain refresh; 2026-11-14, quality gates; 2026-11-14, Robolectric proof; 2026-11-14, libsodium build; 2026-11-14, lifecycle opt-ins; 2026-11-15, lab apps; 2026-11-16, Rust reference; 2026-11-21, self-hosted runner; 2026-11-22, Fedora runners; 2026-11-24, security floors; 2026-11-27, dependency refresh; 2026-12-07, release hold; 2026-12-30, Xcode 27.3; 2027-01-01, dependency refresh).

## Context

MeshLink is a Kotlin Multiplatform library for Android (minSdk 26) and iOS 15+. Xcode 16.4 was the only Apple toolchain (hard constraint, ticket "Is the device lab ready?"); the 2026-11-13 amendment replaces it with Xcode 27.2 locally and Xcode 26.4.1 in CI. [ADR 0004](0004-crypto-provider-libsodium.md) adds a libsodium 1.0.22 native build and a test-only Rust reference. E1–E3 require pinned, mutually compatible, stable releases, and every dependency needs a rationale.

Two throwaway smoke builds on 2026-11-01 (outside the repository) proved the tuple below.

**Kotlin tuple: all of these passed.**

- `build` with the configuration cache;
- Robolectric on SDK 26 and 37, under JDK 21 and 25;
- `iosSimulatorArm64Test`;
- a release XCFramework (minos 15.0) consumed by a SwiftPM `binaryTarget` test that calls SKIE suspend, Flow and sealed APIs;
- Kover at 100% on common and Android;
- Dokka, Spotless, detekt, KGP `abiValidation` (which failed correctly on an API change) and `publishToMavenLocal`.

**libsodium:**

- Source sha256 and minisign signature verified.
- `--enable-minimal` keeps every primitive MeshLink needs.
- Stripped shim at `-Os`: arm64 194 KB, armv7 306 KB, x86_64 289 KB; iOS arm64 280 KB.
- Only shim symbols are exported.
- X-Wing matches `draft-connolly-cfrg-xwing-kem-11` Appendix C and `draft-ietf-hpke-pq-05` A.5/A.12 byte for byte on lab phones.
- Upstream `make check` passes 87/87.

Facts verified 2026-11-01:

- **Kotlin compatibility:** Kotlin 2.4.21 documents Gradle up to 9.7.0 and AGP up to 9.3.1. Gradle 9.8.2 and AGP 9.5.0 are released but not listed. Kotlin 2.4.21 with Xcode 16.4 builds, links and runs without a KGP warning, so the Kotlin 2.2.20 fallback is unneeded.
- **SKIE:** SKIE 0.10.16 (tag 2026-10-27, "Add support for Kotlin 2.4.21", touchlab/SKIE#211) supports Kotlin 2.4.21. The SKIE intro page still says "up to 2.4.10" and is stale. SKIE uploads build analytics by default.
- **detekt:** stable 1.23.8 is built against Kotlin 2.0.21. Only `2.0.0-alpha.6` (`dev.detekt`) runs on 2.4.x.
- **Kotlin/Native coverage:** no CI tool measures it. Kover does not support native targets (kotlinx-kover#293, open), and Kotlin 2.4.21 rejects `-Xcoverage`.
- **ABI validation:** KGP built-in `abiValidation` is `@ExperimentalAbiValidation` and covers Android and klib. The legacy binary-compatibility-validator is in maintenance mode.
- **Robolectric 4.17 on SDK 37** needs `--add-exports=java.base/jdk.internal.access=ALL-UNNAMED` and `--add-opens=java.base/java.io=ALL-UNNAMED`. One SDK 37 run hung once.
- **libsodium's arm64 flag:** the upstream arm64 Android script uses `-march=armv8-a+crypto`, and that compiles out libsodium's runtime check for AES and PMULL (`runtime.c`). AES/PMULL instructions appear only in the AES-GCM, AEGIS and ipcrypt objects. MeshLink's primitives contain none. The lab has no arm64 phone without the crypto extensions; all 29 online phones report `aes pmull sha1 sha2`.
- **libsodium on Apple:** the upstream Apple script (`apple-xcframework.sh`) builds every Apple platform in about 16 minutes.
- **CI runners:** GitHub's `macos-15` arm64 runner image (20261028) has Xcode 16.4 as default, plus JDK 21 and 25.
- **Apple signing:** both lab signing teams (`apple-team-1`, `apple-team-2`) are free personal teams. Profiles expire after 7 days, each team covers at most 3 devices, and each device allows 3 free-provisioned apps.
- **snow#210** (ML-KEM-768 `hfs`) is open; head `dc18c06c28fbdeaa6ffae7347e650c805e9b932e`.

## Decision

**Version tuple** (source of truth: `gradle/libs.versions.toml`; rationale per entry in the [dependency register](../reference/dependencies.md)):

| Component | Version | Note |
|---|---|---|
| Kotlin (KGP, compiler, stdlib) | 2.4.21 | Builds with Xcode 16.4 and 27.2 |
| Gradle | 9.7.1 | Newest patch in the minor that KGP lists |
| AGP + `com.android.kotlin.multiplatform.library` | 9.3.3 | Newest patch in the minor that KGP lists |
| Gradle daemon JDK / compile toolchain / test runtime | 25 / 21 / 21 | |
| compileSdk / minSdk | 37.2 / 26 | Minor SDK since the 2026-11-27 amendment |
| Xcode / iOS deployment target | 27.2 local, 26.4.1 CI / 15.0 | See the 2026-11-13 amendment |
| Android NDK | 30.0.16248370 | Used for the libsodium build and the JNI shim |
| kotlinx-coroutines | 1.11.0 | |
| SKIE | 0.10.17 | Supports Kotlin 2.4.21 and 2.5.0 |
| Kover | 0.9.11 | |
| Spotless + ktlint | 8.12.0 + 1.8.0 | |
| detekt | 2.0.0-alpha.6 | E2 hold |
| Dokka | 2.3.1 | |
| vanniktech maven-publish | 0.37.0 | |
| Robolectric / JUnit 4 / androidx.test core | 4.18.1 / 4.13.2 / 1.7.0 | Test only; 4.18 proven on SDK 26 and 37 (2026-11-14 amendment); 4.18.1 loads the same android-all jars |
| libsodium | 1.0.23 | ADR 0004 |
| Rust (test-only reference) | 1.100.0 | |

Version rules:

- **Moving to a newer minor:** for Gradle, AGP or Kotlin, only after KGP's compatibility table (or, for SKIE, its release) lists the combination.
- **Patch releases** within a listed minor are allowed after the smoke gates pass.

**Targets:**

- **Android ABIs:** `arm64-v8a`, `armeabi-v7a` (the lab has v7a-only API 28 phones) and `x86_64` (emulators). No `x86`.
- **iOS:** `iosArm64` and `iosSimulatorArm64`; no `iosX64` (Tier 3, Intel Macs only).
  - The simulator slice ships so that host apps can build and run their UI in the simulator, where MeshLink reports "Bluetooth unsupported" through its normal state API.
  - The slice also runs non-radio tests in CI: crypto vectors, the libsodium binding and the Swift API.
  - Every radio test runs on hardware only (T9).

**Tools:**

- **E2 holds:**

  | Tool | Blocker | Removed when | Wiring |
  |---|---|---|---|
  | detekt 2.0.0-alpha.6 | Prerelease | detekt 2.0 stable supports the Kotlin version | Per-source-set tasks wired into `check`, because the plain task finds no sources in KMP |
  | KGP built-in `abiValidation` | Experimental | It becomes stable | `@OptIn(ExperimentalAbiValidation::class)`; wired into `check` |
  | Kover 0.9.11 | Beta | A stable release | The root report merges every module's Android host-test run; `koverVerify` is in `check` by default |
  | Gradle `ArtifactView.withVariantReselection()` | `@Incubating` | It becomes stable | `meshlink.sodium-host-jni` resolves the JVM host's libsodium JNI shim from `:meshlink-crypto-sodium` for the host tests of the modules that depend on it |
  | Kotlin `@HiddenFromObjC` | `@ExperimentalObjCRefinement` | It becomes stable | File-level `@OptIn` on the `:meshlink` files that hide internal-API types and functions from the Swift API |

- **SKIE:** analytics upload disabled (`skie { analytics { disableUpload.set(true) } }`). The Swift API shape belongs to the public-API ticket.
- **Robolectric:** `Test` tasks carry no extra JVM flags (2026-11-14 amendment). Test classes carry a JUnit `Timeout` rule, and every test task has a 10-minute timeout ([ADR 0017](0017-testing-architecture.md) decision 13).
- **Native bundle ID:** set explicitly through `binaryOption("bundleId", …)`.

**libsodium build:**

- Unmodified upstream `dist-build` scripts, `-Os`, `--enable-minimal`, with the tarball's sha256 and minisign signature verified in CI.
- The iOS XCFramework build runs in full, with its output cached in CI and keyed by the tarball's sha256.
- Keep the upstream `-march=armv8-a+crypto`. **Invariant:** the shim never exposes AES-GCM, AEGIS, ipcrypt or any other API whose hardware path is selected by libsodium's compile-time CPU detection. A CI check fails if the shim's exported or imported symbol set includes an `aes`, `aegis` or `ipcrypt` function.

**Coverage:**

- T3 as amended by Constitution 4.0.0: Kover measures `commonMain` and `androidMain` at 100% line and branch coverage.
- `iosMain` holds only thin platform adapters. Each one is listed in a CI-named file and exercised by on-target tests.

**Test-only Rust reference** (`tools/reference/`; never published, never linked into an artifact):

- `rust-toolchain.toml` pins Rust 1.100.0, and `Cargo.lock` is committed.
- Crates:
  - rust-hpke 0.15.1, RustCrypto `ml-kem` 0.3.4;
  - `x25519-dalek` and `ed25519-dalek` 3.0.0, `chacha20poly1305` 0.11.0;
  - `sha2` 0.11.1 and `hkdf` 0.13.0;
  - snow pinned to snow#210 head `dc18c06c28fbdeaa6ffae7347e650c805e9b932e`, for an independent `XXhfs` cross-check. Move to a crates.io release once #210 merges.

**Dependency register:**

- `gradle/libs.versions.toml` is the only version source.
- `docs/reference/dependencies.md` holds one E3 row per catalog entry, plus the native and Rust entries.
- A CI check fails if any catalog entry has no register row.

**CI:**

- GitHub, with GitHub Actions; every action is pinned to a commit SHA with a version comment.
- Required macOS jobs and the release workflow run on `macos-26` arm64 with Xcode 26.4.1 selected explicitly (`/Applications/Xcode_26.4.1.app`). A scheduled, non-required job runs on the `xcode-27` preview image with Xcode 27.2.
- NDK 30.0.16248370 is installed explicitly with `sdkmanager`, because the runner images don't ship it.
- The repository has no remote yet. Creating it is an external change and needs explicit approval.

**Publishing:**

- vanniktech 0.37.0 is configured, with `publishToMavenLocal` as the local proof.
- Maven Central credentials, the GPG key and XCFramework/SwiftPM hosting belong to the release process.

**Device-lab signing:**

- One shared lab bundle ID per free team: `ch.trancee.lab.host` plus its UI-test runner. MeshLink, cairn and sqisign all use it, so every install replaces the previous app and uses at most 2 of a device's 3 free slots.
- A local script re-signs within the 7-day expiry before lab runs.
- If the free tier keeps blocking device tests, revisit a paid team.
- The libsodium iPhone benchmark runs on the iPhone SE (2016, iOS 15.8) as low-end T9 evidence. Done 2026-11-02 ([evidence](../evidence/2026-11-se2016-bench/README.md)).

## Alternatives

- **Kotlin 2.2.20 with Gradle 8.14 and AGP 8.11:** officially tested with Xcode 16.4, but unnecessary because 2.4.21 works. Rejected as older.
- **Gradle 9.8 and AGP 9.5:** newest, but outside KGP's documented range (E2).
- **detekt 1.23.8:** stable, but built against Kotlin 2.0.21. **ktlint only:** loses static analysis. Rejected.
- **The legacy binary-compatibility-validator:** in maintenance mode, and its klib support is experimental too.
- **`-O2` libsodium:** about 25% faster ML-KEM/X-Wing, at +78 KB on arm64 and a modified script. Rejected, because `-Os` already decapsulates X-Wing in 0.74 ms on the slowest phone (P10 lite).
- **`-march=armv8-a`:** keeps libsodium's runtime CPU check for +152 B, but needs a modified script and cannot be proven on lab hardware. The symbol-set check guards the same risk.
- **No simulator slice:** breaks simulator builds of host apps, and removes iOS non-radio tests from CI.
- **A paid Apple team:** removes the app and expiry limits, but is not needed while the shared bundle ID fits.
- **llvm-cov for Kotlin/Native:** no supported compiler flag exists in 2.4.21.

## Risks

- **Out-of-range patches:** Gradle 9.7.1 and AGP 9.3.3 are newer patches than KGP's table lists. The smoke gates are the evidence, and a regression means rolling back to 9.7.0 / 9.3.1.
- **Prerelease tools** (detekt alpha, experimental ABI validation, Kover Beta) may break on upgrade; the holds above track them.
- **Unexposed AES paths:** a phone without ARMv8 crypto extensions would crash if an AES path were ever exposed. The symbol check enforces the invariant.
- **Unmeasured iOS code:** iOS adapter code has no line coverage, so the thin-adapter rule and the on-target test list carry that risk.
- **Free signing:** expiry and per-device limits can interrupt lab runs.

## Migration

None: greenfield. Scaffolding the build applies this baseline. Bumping the Constitution to 4.0.0 changes no existing code.

## Amendments

2026-11-08, testing architecture ([ADR 0017](0017-testing-architecture.md)):

- **libsodium build:** libsodium and the JNI shim are also built for the host (macOS arm64, Linux x64) from the same verified tarball and flags. The build is test-only, never published, and cached by the tarball's sha256.
- **Test tools:** Jazzer 0.30.0, as the standalone `jazzer` driver, runs coverage-guided fuzzing of the decoders in a scheduled job.
- **CI:**
  - Pull requests: docs gates, detekt, ABI checks, JVM and Robolectric tests with Kover, and iOS simulator tests. Target: at most 15 min.
  - Scheduled: Jazzer, large density meshes, the Rust reference cross-check and a dependency freshness check.
  - Devices: manual only.
  - No automatic retries; every test has a timeout.

2026-11-08, release and versioning ([ADR 0019](0019-release-versioning-and-api-compatibility.md)):

- **ABI validation:** rechecked 2026-11-08; still Experimental, so the hold stays. Dumps cover JVM and klib, with `explicitApi()` strict.
- **CI:** a tag-triggered release workflow on `macos-15`, behind an environment that requires manual approval. It covers Maven Central with `automaticRelease`, the attested XCFramework ZIP, a GitHub Release through `gh`, Dokka on Pages, and the `meshlink-swift` update through a GitHub App token. `actions/attest-build-provenance` and `actions/create-github-app-token` gain register rows when the workflow is written.

2026-11-13, toolchain refresh (0.1.0 map ticket "Which toolchain and build checks does the first build start on?"; research on `research/toolchain-refresh`, smoke test in map ticket "Does Kotlin 2.4.21 build with Xcode 27.2, and do its builds run on iOS 15 and 16 phones?"):

- **Facts:**
  - Kotlin 2.4.21 is still the newest stable. It lists Gradle up to 9.7.0, AGP up to 9.3.1 and Xcode 26.4; Gradle 9.8–9.9 and AGP 9.4–9.5 are outside that range.
  - Kotlin 2.4.21 with SKIE 0.10.16 and libsodium 1.0.22 builds with Xcode 27.2 for iOS 15.0, without a Kotlin Xcode warning, and the app runs on iOS 15.8.8, 16.7.16, 17.6.1, 18.7.8 and 27.2 with every vector matching.
  - Xcode 27 debugs only iOS 17+ devices, but libimobiledevice installs, launches and pulls results on iOS 15/16. Apple supports Xcode 16.4 only up to macOS Tahoe 26.1.x.
  - No generally available runner image has Xcode 27: `xcode-27` is a preview. `macos-26` is generally available and ships Xcode 26.4.1 (image 20261102).
  - detekt 2.0 is not stable, Kover is still Beta, and KGP's ABI validation is still Experimental.
- **Hold Kotlin 2.4.21, Gradle 9.7.1 and AGP 9.3.3.** Moving to Kotlin 2.5.x needs a stable release, a KGP compatibility-table entry and a SKIE release that supports it (touchlab/SKIE#213).
- **Stable updates:** Dokka 2.3.0 (fixes CVEs in its bundled libraries), Spotless 8.11.0, Rust 1.100.0.
- **Robolectric 4.18**, released the day of this decision: the scaffold ticket proves it on SDK 26 and 37 and checks whether the two JVM flags are still needed; if it fails, the pin returns to 4.17.
- **Xcode:**
  - Local builds use Xcode 27.2; Xcode 16.4 is no longer required. iOS 15/16 lab phones use libimobiledevice (`docs/agents/lessons.md`).
  - Kotlin's Xcode compatibility warning is not suppressed (`kotlin.apple.xcodeCompatibility.nowarn` stays unset).
  - CI: see the CI section above. Everything moves to Xcode 27 once a generally available macOS 27 image and a Kotlin release that lists Xcode 27 both exist.
- **Unchanged:** compileSdk 37 (not the 37.x minor SDKs until a 37.x API is needed), NDK 30.0.16248370, and the E2 holds on detekt 2.0.0-alpha.6, Kover 0.9.11 and KGP ABI validation.
- **Dependency direction** ([ADR 0011](0011-modules-toggles-and-presets.md) decision 2): a check in `build-logic/` with no new dependency.
- **Rejected:** Gradle 9.9 and AGP 9.5 (outside KGP's range); Xcode 16.4 in CI (no longer matches local builds and is unsupported on macOS 27); every job on the `xcode-27` preview image (not generally available, and Kotlin 2.4.21 doesn't list Xcode 27); modules-graph-assert (a new dependency with partial KMP support).

2026-11-14, quality gates (0.1.0 backlog ticket "Gate the build with Kover, detekt, Spotless, ABI validation and Dokka"):

- **detekt test code:** detekt 2.0.0-alpha.6 exempts test code from 15 rules (for example `MagicNumber`) by directory name, but its list predates AGP 9's `androidHostTest` and the KMP hierarchy (`appleTest`, `nativeTest`). `config/detekt/detekt.yml` widens those excludes to `**/*Test/**`; production source sets keep every rule, and nothing is baselined or suppressed.
- **ABI dumps:** KGP writes `<module>/api/android/<module>.api` and `<module>/api/<module>.klib.api`. `checkChangelog` treats any `api/**/*.api` change as an ABI change.
- **Test timeouts:** see the Robolectric line above and the ADR 0017 amendment of the same date.

2026-11-14, Robolectric proof (0.1.0 backlog ticket "Prove Robolectric 4.18 on SDK 26 and 37"):

- **Robolectric 4.18 stays.** `RobolectricHarnessTest` passes on SDK 26 and 37 ten runs in a row, with outbound network blocked by `sandbox-exec` and the `~/.m2` android-all cache moved aside.
- **android-all pins:** `8.0.0_r4-robolectric-r1-i7` (SDK 26) and `17-robolectric-16653203-i7` (SDK 37), the versions Robolectric 4.18's `DefaultSdkProvider` asks for. The `meshlink.robolectric` plugin resolves each in its own Gradle configuration and passes the jar paths through the `robolectric-deps.properties` system property, which Robolectric reads before any Maven fetch. Without it, the sandboxed run fails with `Failed to fetch maven artifact org.robolectric:android-all-instrumented:8.0.0_r4-robolectric-r1-i7`.
- **JVM flags dropped:** with both `--add-exports=java.base/jdk.internal.access=ALL-UNNAMED` and `--add-opens=java.base/java.io=ALL-UNNAMED` removed, both SDKs pass and print no warning. The host-test JVM is the JDK 21 toolchain, whether Gradle itself runs on JDK 21 or 25. A flag returns only with a failing run that needs it.
- **Timeouts:** a JUnit `Timeout` rule fires under Robolectric on both SDKs (a seeded 1 s limit against a 3 s sleep failed with `TestTimedOutException`).

2026-11-14, libsodium build (0.1.0 backlog ticket "Build libsodium from verified source for the host, Android and iOS"):

- **Facts:**
  - Upstream's `apple-xcframework.sh` has no switch to build only iOS. It builds every Apple platform at a hardcoded `-O3`, took 15.5 min on an M1 with Xcode 16.4, and fails on Xcode 27.2 with `ld: -arch armv7k is no longer supported` (32-bit watchOS).
  - The Android `dist-build` scripts already use `-Os` and `--enable-minimal`; all three ABIs build in about 90 s with NDK 30.0.16248370.
  - minisign signatures on libsodium releases are prehashed (BLAKE2b-512, then Ed25519). The JDK has no BLAKE2b; Ubuntu 24.04's `minisign` 0.11 and Homebrew's 0.12 both verify the 1.0.22 tarball.
  - `ubuntu-24.04` ships NDK 30.0.16248370, but not as the default; `macos-26` doesn't ship it. The "CI" line above, "the runner images don't ship it", is out of date; the explicit install stays.
- **Android:** the upstream scripts run unmodified (`NDK_PLATFORM=android-26`, NDK from the catalog's `android-ndk`); only `libsodium.a` and the headers are kept, never the `.so`.
- **Apple and hosts, replacing "unmodified `dist-build`" and "the iOS XCFramework build runs in full":** `meshlink-crypto-sodium/native/build-libsodium.sh` configures each slice with the flags upstream's `apple-xcframework.sh` uses, except `-Os` for `-O3`: `-arch arm64 -isysroot <sdk>`, `--host=aarch64-apple-darwin23 --enable-minimal --disable-shared`, with `-mios-version-min=15.0` (`ios-arm64`), `-mios-simulator-version-min=15.0` (`ios-arm64-simulator`) and `-mmacosx-version-min=11.0` (host `macos-arm64`). The Linux x86_64 host uses `CFLAGS=-Os ./configure --enable-minimal --disable-shared --with-pic`, because the host JNI shim links it into a shared object.
- **Build:** the `meshlink.libsodium` plugin in `build-logic/` reads `libsodium.properties` (version, base URL, sha256, upstream minisign public key: the only pin) and registers `downloadLibsodium`, `verifyLibsodium` (SHA-256, then `minisign -V`; copies the tarball to `verified/` only after both pass) and `buildLibsodium<Target>`, which extracts only the verified copy. `minisign` is a build prerequisite.
- **Cache, replacing "keyed by the tarball's sha256":** each output directory holds a stamp: the hash of the tarball, the script, the target and the toolchain identity. A matching stamp skips the build, so a restored `actions/cache` directory skips it without Gradle's task history. The CI key adds the job, the toolchain and the hashes of the pin file, the script and the version catalog.
- **Rejected:** running the full upstream Apple script (15.5 min, `-O3`, fails on Xcode 27); patching it (a fork to maintain); verifying minisign in the JVM with a hand-written BLAKE2b (more crypto code to prove); the Gradle build cache for the outputs (the host toolchain the script finds is not a Gradle input, so a cache hit could return an archive from another compiler; the stamp includes it).

2026-11-14, lifecycle opt-ins (0.1.0 backlog ticket "Create, start, stop and close a node through the public API"):

- **E2 holds:** two rows join the table: Gradle's `@Incubating` `ArtifactView.withVariantReselection()`, which lets the `meshlink.sodium-host-jni` plugin pick the host JNI shim variant from `:meshlink-crypto-sodium`, and Kotlin's `@ExperimentalObjCRefinement` `@HiddenFromObjC`, which keeps internal-API declarations out of the Swift API. Each hold ends when its API is stable.

2026-11-15, lab apps (0.1.0 backlog ticket "Drive the lab apps from `tools/lab/`"):

- **Lab-only dependencies:** the Android lab app (`:labapp-android`) uses Jetpack Compose through the Compose BOM 2026.09.00 (`ui` 1.12.1, `material3` 1.4.0), `activity-compose` 1.13.0 and Kotlin's Compose compiler plugin, versioned with Kotlin. They are the newest stable releases on 2026-11-15 and appear only in `labapp/`; `DependencyDirectionPlugin` lets `:labapp-shared` depend on `:meshlink` and `:labapp-android` on `:labapp-shared`, so no published module can reach them. The [dependency register](../reference/dependencies.md#lab-apps-never-published) lists them with the lab host tools.
- **Lab host tools:** XcodeGen 2.46.0 generates the iOS lab project from `labapp/ios/project.yml`; libimobiledevice 1.4.0 and ideviceinstaller 1.2.0 drive iOS 15 and 16 phones; adb from platform-tools drives Android phones. `tools/lab/lab.py` uses the Python standard library only.
- **Android lint:** AGP's `check` lints the lab app, the first application module, with `checkDependencies = false`, so only its own sources are gated; the library modules stay outside Android lint. Its lint tasks also run each library's `lintAnalyze*` tasks, so `meshlink.spec-vectors` makes them depend on `generateSpecVectors`, whose output they read.
- **libsodium archiver, refining the libsodium build's "Android" line:** the upstream Android scripts still run unmodified, but `build-libsodium.sh` now sets `AR`, `RANLIB`, `NM` and `STRIP` to the NDK's `llvm-*` tools. The NDK ships no target-prefixed `ar`, so configure fell back to the host `ar` and `ranlib`. Under Xcode 27.2, these dropped every ELF member and left a 96-byte archive, which the stamp then kept. The script now also fails any build whose archive doesn't define `sodium_init`, before writing the stamp.
- **Rejected:** Android Views for the lab app (ADR 0017 names Compose); a checked-in Xcode project (generated files churn and hide the settings that matter); SwiftUI dependencies beyond the SDK.

2026-11-16, Rust reference (0.1.0 backlog ticket "Cross-check tier 2 vectors with the Rust reference"):

- **Added crate:** `blake2` 0.11.0 (MIT OR Apache-2.0), because MeshLink's `H` is BLAKE2b-256 and the reference recomputes certificate NodeIds, mesh digests and psks.
- **Features:** rust-hpke 0.15.1 with `default-features = false` and `alloc`, `chacha`, `hkdfsha2`, `mlkem` and `x25519`; its `XWing` KEM needs both `mlkem` and `x25519`. `ml-kem` 0.3.4 with default features: `DecapsulationKey::from_seed` and `EncapsulationKey::encapsulate_deterministic` are public without a feature (its `hazmat` feature only shows them in the docs).
- **`chacha20poly1305` 0.11.0, refining the crate list:** it stays pinned in `Cargo.lock`, but through hpke's `chacha` feature, not as a direct dependency; no reference code calls it directly.
- **Duplicates:** snow at the pinned commit brings `chacha20poly1305` 0.10.1, `blake2` 0.10.6 and `curve25519-dalek` 4.1.3 beside the 0.11.0, 0.11.0 and 5.0.0 the other crates use. Both copies are test-only; the duplicates go when snow moves to the newer RustCrypto releases.
- **CI, refining "Scheduled: … the Rust reference cross-check":** `.github/workflows/reference-vectors.yml` runs weekly and on demand: `rustup toolchain install` from `rust-toolchain.toml`, then `cargo clippy -- -D warnings`, `cargo test`, `cargo run`, and a diff of `docs/spec/vectors/`. It is not a required check.
- **Rejected:** a fork of snow with a seedable ML-KEM (the crate supplies its own KEM through snow's resolver instead, see the [vectors README](../spec/vectors/README.md#tier-2-published)); vendoring snow (a pinned git commit is reproducible through `Cargo.lock`).

2026-11-21, self-hosted runner (owner request: use the self-hosted Mac mini for macOS workflows; [ADR 0017](0017-testing-architecture.md) has the security side):

- **CI Xcode ("CI"):** the required Apple phases of pushes, same-repository pull requests and manual dispatches run on a self-hosted Mac mini (labels `self-hosted`, `macOS`, `ARM64`) with Xcode 27.2 (`/Applications/Xcode-27.2.0.app`), the Xcode of local builds. A fork's pull request runs them on `macos-26` with Xcode 26.4.1, as before. The owner chose Xcode 27.2 over installing 26.4.1 on the Mac mini, accepting that Kotlin 2.4.21 lists Xcode only up to 26.4; local builds and the 2026-11-13 smoke test already run on 27.2.
- **Preview job removed:** the weekly, non-required `xcode-27` job and its schedule are deleted, because the required phases now build with Xcode 27.2. The 2026-11-13 rejection of "every job on the `xcode-27` preview image" stands: the required phases use the self-hosted Mac, not that image.
- **JDKs and Android SDK:** the runner's `.env` sets the hosted image's variable names, `JAVA_HOME_21_arm64`, `JAVA_HOME_25_arm64` and `ANDROID_HOME`, so the workflow has no machine paths; the workflow checks both JDKs and installs the catalog's NDK only when it is missing.
- **Release workflow (ADR 0019 decision 7):** unchanged; it doesn't exist yet and stays planned for `macos-26`.

2026-11-22, Fedora runners (owner request: run Linux CI on two hosts):

- **Linux CI:** pushes, same-repository PRs and dispatches use the Fedora runners; fork PRs select `ubuntu-24.04`. The runner account supplies JDK 21 and 25, `minisign`, Android SDK platform 37.0 and the catalog's NDK. The hosted job installs `minisign`; either runner installs the pinned NDK only if missing.
- **Cache:** each self-hosted account retains its Gradle home and skips the Gradle Actions cache; GitHub-hosted jobs keep it. The libsodium Actions cache stays enabled; its Linux key includes the compiler version and OS release so Fedora 44, Fedora 45 and Ubuntu do not share native outputs.
- **Alternatives and risk:** GitHub-hosted Linux avoids persistent-host exposure; Fedora's system packages and shared SDK require separate maintenance. The security decision and migration are in [ADR 0017](0017-testing-architecture.md).

2026-11-24, security floors (owner request: fix the Dependabot alerts):

- **Finding:** the 60 open Dependabot alerts were all in build tooling, never in a published artifact or a test runtime: the plugin classpath (Dokka's Jackson 2.22.2, Kover's FreeMarker 2.3.32, AGP's Guava 33.4.0, commons-lang3 3.16.0, httpclient 4.5.6, jose4j 0.9.5, jdom2 2.0.6 and BouncyCastle 1.79), AGP's `androidLintTool` and `unified-test-platform-*` configurations (Netty 4.1.93 and 4.1.110 through gRPC), Dokka's generator and KGP's `swiftExportClasspathResolvable` (OpenTelemetry 1.41.0). No plugin release inside this ADR's held range fixes them: Dokka 2.3.0 and Kover 0.9.11 are the newest, and AGP 9.5 is outside KGP's range.
- **Decision:** the version catalog's `floor-*` libraries are the lowest version any configuration may resolve for a module that build tooling pulls in transitively. Each floor is the newest patched release in the line the tooling already uses (Netty 4.1, Jackson 2.22). `build-logic` adds them as constraints to its runtime classpath, which is the main build's plugin classpath, and `meshlink.root`, `meshlink.kmp-library` and `meshlink.lab-app` raise any lower request in their projects' configurations (`SecurityFloors`). A request at or above its floor is kept, so a plugin that moves past a floor wins without a catalog edit, and a floor is never a direct dependency.
- **Effect on tests:** Robolectric's test runtime moves from Guava 33.7.2-jre and BouncyCastle 1.86 to the floors, 33.8.0-jre and 1.87.
- **Upkeep:** a new alert in build tooling adds or raises a floor and its register row. A floor whose module no configuration resolves below it any more is removed.
- **Not floored:** `kotlin-dsl` 6.7.3, embedded in Gradle 9.7.1, brings KGP 2.4.0 to `build-logic`'s own buildscript (GHSA-r937-wjx7-w2jp, unsafe deserialization of build-cache metadata, fixed in 2.4.20). Raising it makes Gradle warn on every build that `kotlin-dsl` relies on its embedded Kotlin, so the alert is dismissed as tolerable risk: the build has no remote build cache, and writing to the local one already needs code execution. It closes when Gradle 9.9, which embeds Kotlin 2.4.21, enters KGP's range.
- **Rejected:** a `dependency-submission` workflow that hides tool configurations from Dependabot (it removes visibility, not the vulnerable code); dismissing every alert (nothing fixed, and new versions reopen them); a strict version (it would downgrade a plugin's newer request).

2026-11-27, dependency refresh (0.1.0 backlog ticket "Update the eight dependencies the first freshness report found"):

- **Updated:** Spotless 8.12.0, Robolectric 4.18.1, the Compose BOM 2026.11.01 (`ui` 1.13.0, `material3` 1.5.0), `markdownlint-cli2-action` 25.1.0 (bundling `markdownlint-cli2` 0.24.2) and `typos` 1.52.2. Robolectric 4.18.1's `DefaultSdkProvider` asks for the same android-all jars as 4.18, so the SDK 26 and 37 pins stay.
- **compileSdk 37.2:** Compose `ui` 1.13.0 declares `minCompileSdk=37` with `minCompileMinorSdk=1` and `minAndroidGradlePluginVersion=9.1.0`, so `:labapp-android:checkDebugAarMetadata` fails against android-37.0. Every module now compiles against 37.2, the newest stable minor, through AGP's `compileSdk { version = release(37) { minorApiLevel = 2 } }`. The catalog's `android-compileSdk` is `37.2`; `targetSdk` stays 37 and `minSdk` 26, so neither runtime behavior nor supported devices change. The self-hosted runners need platform 37.2 (`platforms;android-37.2`).
- **Rejected:** compileSdk 37.2 for the lab app alone (the lab app and the library would compile against different SDKs); holding the Compose BOM at 2026.09.00 (no BOM between it and 2026.11.01 exists, and the hold would have no end).
- **Held:** Gradle 9.9.3 and AGP 9.5.3 stay outside KGP 2.4.21's documented range (Gradle 9.7.0, AGP 9.3.1), so Gradle 9.7.1 and AGP 9.3.3 stay. The Jackson floor stays 2.22.4: no GitHub advisory affects it, and floors move only for an alert (2026-11-24 amendment).
- **Freshness report:** `tools/check_freshness.py` lists the held versions in their own table without failing, skips the security floors, reads both Maven Central and Google Maven (Maven Central's stale AGP copy stops at 2.3.0, which hid every AGP release) and counts minor SDK platforms such as 37.2.

2026-12-07, release hold (owner decision, option B: the scheduled freshness report found four newer releases while the 0.1.0 device proofs were running):

- **Updated:** the Compose BOM 2026.12.00 (`ui` 1.13.1, `material3` 1.5.0; the lab app only) and `typos` 1.53.0 (a dictionary update).
- **Held until 0.1.0 ships:** Kotlin 2.5.0 and NDK 31.0.16996043. Tickets 33, 43 and 61–63 prove the library on phones with Kotlin 2.4.21 and the NDK 30 libsodium build. A new compiler or native toolchain would change the code under proof, and Kotlin 2.5 must also be checked against SKIE and against KGP's Gradle and AGP range. Ticket 118 updates both after release 64.
- **Freshness report:** `tools/check_freshness.py` lists `kotlin` and `android-ndk` as held, so the weekly job no longer fails for them.

2026-12-30, Xcode 27.3 (owner decision, option A: the App Store updated the self-hosted Mac mini's Xcode, and every required Apple phase failed on the missing `/Applications/Xcode-27.2.0.app`):

- **CI Xcode:** the required Apple phases of pushes, same-repository pull requests and manual dispatches select Xcode 27.3 (build 27C47) at `/Applications/Xcode-27.3.0.app`, a symlink to the App Store's `/Applications/Xcode.app`. Local builds use the same Xcode. Fork pull requests keep Xcode 26.4.1 on `macos-26`, and the release workflow is unchanged.
- **Proof:** the full local gate (`check` with the iOS simulator tests, `checkKotlinAbi`, the doc checks) passed under Xcode 27.3 on the ticket 141 branch.
- **Rejected:** pointing the old `Xcode-27.2.0.app` name at 27.3 (the pin would then name the wrong version); selecting `/Applications/Xcode.app` directly (every App Store update would change CI's toolchain unannounced).

2027-01-01, dependency refresh (owner decision, option B: update every release the freshness report found that no decision holds):

- **Updated:** libsodium 1.0.23 (ADR 0004), SKIE 0.10.17, Dokka 2.3.1, `androidx.activity` 1.13.1, `gradle/actions` 6.5.0, `create-github-app-token` 3.5.0, `upload-pages-artifact` 5.0.1, `typos` 1.54.0 and `lychee` 0.25.0. SKIE 0.10.17's support matrix lists Kotlin 2.4.21 and 2.5.0. lychee 0.25.0 removes `--exclude-file` and `--base`, which MeshLink doesn't use.
- **Held:** `markdownlint-cli2` 0.25.0. CI runs it through `markdownlint-cli2-action`, whose newest release (v25.1.0) bundles 0.24.2; the action's `main` moved to 0.25.0 on 2026-12-19 but no release carries it, and actions are pinned to releases only. Both versions lint with `markdownlint` 0.42.2, so results don't differ; 0.25.0 adds only `--no-modules`, `inherit` in `overrides` and ANSI-free output. `tools/check_freshness.py` lists it as held until an action release bundles it.
- **Proof scope:** the 0.1.0 device proofs (tickets 26, 33, 43, 61, 62 and 135–140) ran on libsodium 1.0.22 and SKIE 0.10.16. Ticket 63's fleet run is the first on these versions.

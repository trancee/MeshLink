# 0019: Release, versioning and API compatibility

Status: accepted (2026-11-08; ticket "What is the release, versioning and API-compatibility process?"). Version: 7 (amended 2026-11-13, toolchain decision; 2026-11-13, errata; 2026-11-29, release workflow; 2026-11-30, release infrastructure; 2026-11-30, live wiring; 2026-12-11, release preflight).

## Context

- **Constitution:**
  - Q6: SemVer. While the major version is 0, a breaking change bumps the MINOR version.
  - Q7: public API removal needs at least one MINOR of deprecation. Immediate removal is allowed only for a security incident.
  - C6 and C7: released wire IDs are never reused, and a breaking wire change needs a MAJOR version, a migration and compatibility tests.
  - E1: reproducible releases.
  - G4: public changes carry docs, compatibility artifacts and their SemVer impact.
- **Artifacts ([ADR 0011](0011-modules-toggles-and-presets.md)):**
  - `meshlink` and `meshlink-testing` on Maven Central.
  - `MeshLinkKit.xcframework` as a ZIP release asset.
  - A separate `meshlink-swift` repository holding `Package.swift`, the Swift overlay and `MeshLinkTesting`.

  One release must update both repositories.
- **Wire versioning ([ADR 0012](0012-wire-format-and-codec.md)):** one protocol version byte, exchanged in the capability read and bound into the Noise prologue. Unknown routed frame types are relayed, and unknown non-critical TLVs are ignored.
- **Tools, verified 2026-11-08:**
  - **KGP `abiValidation`** is still Experimental: the docs carry the label, and it needs `@OptIn(ExperimentalAbiValidation)`. It writes JVM and klib dumps; `checkKotlinAbi` runs in `check`, and `updateKotlinAbi` rewrites the dumps.
  - **`swift-api-digester`** ships in the Xcode 16.4 toolchain, with `-dump-sdk` and `-diagnose-sdk`.
  - **vanniktech maven-publish 0.37.0** supports `publishToMavenCentral(automaticRelease = true)`.
  - **Maven Central** requires PGP signatures, and its releases are immutable.
  - **Actions:** `actions/attest-build-provenance` is at v4.2.2 and `actions/create-github-app-token` at v3.3.0. `gh` is preinstalled on GitHub runners.
- **Testing ([ADR 0017](0017-testing-architecture.md)):** every release needs a device evidence record.

## Decision

1. **Library version.** One SemVer version covers every artifact: `meshlink`, `meshlink-testing`, the XCFramework and the `meshlink-swift` tag.
   - The first release is 0.1.0.
   - 1.0.0 follows once the protocol spec is written, the release device evidence exists and the public API has been reviewed.
2. **Protocol version.**
   - The protocol version byte is independent of the library version. It changes only on an incompatible wire change.
   - Compatible additions use new frame types or non-critical TLVs, and keep the byte.
   - `docs/reference/compatibility.md` maps each library release to the protocol versions it speaks. It is created with the first release.
3. **Protocol transitions.**
   - A release that introduces protocol N+1 also speaks N, for at least one library MINOR.
   - The capability read selects the highest version both sides speak.
   - Each overlap has compatibility tests between N and N+1 nodes (C7).
4. **API compatibility checks.**
   - **Kotlin:** committed KGP ABI dumps, JVM and klib, plus `explicitApi()` in strict mode.
   - **Swift overlay:** release preflight and `meshlink-swift` CI use the same Swift API check (see the release preflight amendment).
   - Any change to a dump needs a changelog entry stating its SemVer impact.
5. **Deprecation.**
   - Kotlin: `@Deprecated` at `WARNING` for at least one MINOR, then `ERROR`, then removal.
   - Swift: `@available(*, deprecated)` on the same schedule.
   - Immediate removal is allowed only for a security incident (Q7).
6. **Changelog.**
   - A hand-written `CHANGELOG.md` in the Keep a Changelog style. Each PR adds an entry under "Unreleased" with its SemVer impact.
   - A build-logic task, `checkChangelog`, wired into `check`, fails if an API dump changed without a changelog change.
   - No changelog tool and no new dependency.
7. **Release workflow.** Pushing a `vX.Y.Z` tag on `main` starts a GitHub Actions workflow on `macos-26` (originally `macos-15`; see Amendments):
   1. Run every gate, and check that the changelog has a section for the version and that the device evidence record linked from it exists.
   2. Wait in a GitHub environment that requires the owner's manual approval. Nothing irreversible happens before this step.
   3. Sign the Maven artifacts with PGP, upload them to Maven Central, and release them automatically once Central has validated them (vanniktech `automaticRelease`).
   4. Build the XCFramework ZIP, compute its SwiftPM checksum, attest its provenance with `actions/attest-build-provenance`, and create the GitHub Release with `gh`, with the changelog section as notes.
   5. Publish the Dokka API reference to GitHub Pages (ADR 0006).
   6. Update `meshlink-swift`'s `Package.swift` with the URL and checksum, run its CI, and tag the same version there.
   7. Run the smoke tests: a fresh Gradle consumer resolves `meshlink` from Central and runs a reference scenario; a fresh SwiftPM consumer resolves the `meshlink-swift` tag and builds for the iOS simulator.
8. **Cross-repository credentials.**
   - A GitHub App installed only on `meshlink-swift`, with contents write access. The workflow takes a short-lived token from it with `actions/create-github-app-token`.
   - The PGP key, the Central token and the App's private key are secrets of the release environment only.
   - Creating the App and the secrets is part of the 0.1.0 backlog's release infrastructure ticket (58).
9. **Support before 1.0.** Only the latest release is supported, and fixes ship as new releases.

## Alternatives

- **Separate versions per artifact:** the artifacts are released together and depend on each other exactly; separate versions only add a matrix. Rejected.
- **Protocol version equal to the library version:** every library release would look like a wire change. Rejected.
- **A hard protocol cut:** mixed meshes would split while phones update. Rejected.
- **The legacy binary-compatibility-validator:** in maintenance mode, with experimental klib support (ADR 0005).
- **A generated changelog** (git-cliff, Conventional Commits): a new dependency, and commit subjects aren't release notes. Rejected.
- **Manual releases from a laptop:** neither reproducible nor attested (E1). Rejected.
- **A long-lived personal access token for `meshlink-swift`:** broader and longer-lived than an App token. Rejected.
- **Staging Central uploads for a manual release in the portal:** a second manual step after the approval gate adds nothing. Rejected.

## Risks

- **Experimental ABI validation:** it may change. The ADR 0005 hold tracks it.
- **Partial releases:** Maven Central is immutable. If a later step fails after its upload, the fix is the next PATCH, not a re-release. Steps 5–7 can be rerun.
- **Two-repository drift:** preflight catches Swift incompatibilities before publication, but cross-repository publication is not atomic. A later infrastructure or consumer failure can still leave Central ahead of `meshlink-swift`.
- **Protocol overlap cost:** speaking two versions doubles parts of the codec for one MINOR. This is accepted, because mixed meshes are the normal case during updates.
- **Free Apple team:** the release builds an unsigned XCFramework, so signing limits apply only to device runs.

## Migration

None: greenfield. The first release creates `CHANGELOG.md`, `docs/reference/compatibility.md`, the ABI dumps and the release workflow.

## Consequences

- **[ADR 0005](0005-toolchain-and-dependency-baseline.md):** the CI section gains the release workflow, and the register gains the two actions when the workflow is written.
- **[ADR 0011](0011-modules-toggles-and-presets.md):** the `meshlink-swift` update and its smoke test are defined here.
- **Ticket 30:** unblocked. It creates both repositories, the release environment, the GitHub App and the secrets, with approval.

## Amendments

2026-11-13, toolchain decision (0.1.0 map ticket "Which toolchain and build checks does the first build start on?"; [ADR 0005](0005-toolchain-and-dependency-baseline.md) v4):

- **Release workflow (decision 7):** runs on `macos-26` with Xcode 26.4.1 selected, not `macos-15`.
- **`swift-api-digester`:** ships in Xcode 27.2 (verified locally 2026-11-13); the release workflow uses the one in Xcode 26.4.1.

2026-11-13, errata (0.1.0 backlog review):

- **Runner (decision 7):** the decision text now names `macos-26`, as the toolchain amendment above decided.
- **Ticket number (decision 8):** "ticket 30" referred to the retired v1 map. The 0.1.0 backlog creates the App and the secrets in its release infrastructure ticket (58).

2026-11-29, release workflow (ticket 60a; owner decisions 2026-11-29):

- **Approvals (decision 7, step 2):** the `release` environment gates two jobs: the publish job (steps 3 and 4) and the swift job (step 6). The order of the steps is unchanged. A second approval lets the owner check the Central release and the GitHub Release before `meshlink-swift` moves.
- **Gates (decision 7, step 1):** the tag run and every dry run rerun all gates on a clean `macos-26` image with Xcode 26.4.1, not on the self-hosted runners.
- **Dry run:** `workflow_dispatch` with `dry_run: true` and pull requests touching the release files run steps 1, 3 (local signed publish with a throwaway key) and 4 (ZIP and checksum) without the environment, and render `meshlink-swift` against the local ZIP. They upload, tag, deploy and push nothing.
- **Tag:** `meshlink-swift` tags the bare version (`0.1.0`), as SwiftPM expects; MeshLink keeps `v0.1.0`.
- **Swift API baseline (decision 4):** `meshlink-swift` CI rebuilds the previous release tag in a worktree and dumps it, rather than storing a dump: workflow artifacts expire. `swift-api-digester -diagnose-sdk` exits 0 even when it reports a breaking change, so CI fails on any reported line unless the version bump allows the break (MAJOR, or MINOR while the major version is 0).
- **Smoke (decision 7, step 7):** the smoke job waits up to 120 min for the artifacts to appear on Central, then runs `tools/release/verify_release.py`.
- **App permissions (decision 8):** pushing `.github/workflows/ci.yml` to `meshlink-swift` needs the App's workflows write access, and waiting for its CI needs actions read, besides contents write. Ticket 58 sets them.

2026-11-30, release infrastructure (ticket 58; owner decisions 2026-11-30; [Release infrastructure](../reference/release-infrastructure.md)):

- **Signing key (decision 8):** releases reuse the owner's existing Ed25519 key `596A24955720DDF556C233F8C9E0F0E1681C9AF1`, which also signs the MeshLink-crypto releases. It has no expiry, unlike ticket 58's original criterion; a consumer pins one long-lived fingerprint. It is on `keyserver.ubuntu.com`, not on `keys.openpgp.org`.
- **App permissions (decision 8):** the App `meshlink-release` has contents and workflows write, actions read and metadata read, installed on `meshlink-swift` only, as the 2026-11-29 amendment requires.

2026-11-30, live wiring (ticket 60b; owner decision 2026-11-30):

- **First `meshlink-swift` push (decision 7, step 6):** the 0.1.0 release's swift job makes it. Nothing is pushed earlier: `meshlink-swift` CI needs a `Package.swift` that names a released ZIP, the App key is reachable only from `v*` tags, and the rulesets keep any test branch forever. A failed first push leaves the Central release in place; the idempotent swift job is fixed and rerun.
- **Signing key check (decision 8):** the publish job proves that `SIGNING_KEY` and `SIGNING_KEY_PASSWORD` sign as the recorded fingerprint before any upload.

2026-12-11, release preflight:

- **Swift API (decisions 4 and 7):** before the first approval, build the API dump from the rendered Swift package and the exact XCFramework ZIP that passed the simulator tests. Use the same `swift/ci/check_api.py` in `meshlink-swift` CI; the release renders and commits it with the managed package files. Both compare against the numerically newest eligible bare-version tag. A release candidate uses strictly earlier versions; distribution CI also considers the current version on a later commit, excluding tags that name the checked-out commit. When no eligible tag exists, keep the dump without comparison. A breaking change without the version bump required by Q6 fails preflight, not just the later distribution job. Rebuild the tagged baseline rather than relying on expiring workflow artifacts.
- **Maven host shims (decision 7):** signing requires both exact host shim files in `meshlink-testing`. Before the first approval, macOS arm64 and Linux x86_64 consume the same throwaway-signed Maven repository, with no installed-library search path available to their JVM test. The Linux job downloads the repository artifact from the candidate build; it does not build its own shims or republish. The live signing key and Central upload still belong to the approved publish job.

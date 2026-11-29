# Write the release workflow and prove its dry run

Status: in-progress
Type: AFK
Blocked by: 57

Split from [60](60-release-workflow.md) (owner 2026-11-29): everything that needs no release account. [60b](60b-release-live-wiring.md) wires the live release once ticket 58 exists.

## Behavior

Pushing a `vX.Y.Z` tag on `main` starts `.github/workflows/release.yml` on `macos-26`. It runs every gate, waits for the owner's approval in the `release` environment, then signs and publishes to Maven Central, attaches the XCFramework ZIP to a GitHub Release, deploys Pages, updates and tags `meshlink-swift`, and runs consumer smoke tests. A dry-run mode runs every step that is reversible and none that is not: it signs with a throwaway key, publishes to a local Maven repository, builds and checks the ZIP, and renders the `meshlink-swift` update without pushing. This ticket writes the whole workflow and proves the dry run; the live jobs run first in ticket 64.

Owner decisions 2026-11-29:

- A dry run builds as the `meshlink.version` without `-SNAPSHOT`, runs every check, and reports a missing changelog section or evidence record as a warning; a tag run fails on them. Fixture unit tests prove the failing paths.
- Release and dry run both run on GitHub-hosted `macos-26` with Xcode 26.4.1 (ADR 0019), never on the self-hosted Mac.
- `swift/` is the `meshlink-swift` source. The release renders `Package.swift` with the binary target's URL and checksum and pushes `Package.swift`, `Sources/`, `Tests/` and `.github/workflows/ci.yml` from `swift/`. The App's `workflows` permission is ticket 58's to decide.
- `tools/maven-consumer/test.sh` also runs a JVM host test that starts a `VirtualMesh` from the published `meshlink-testing` and delivers one message (ADR 0019 decision 7, step 7).

## Spec and ADR references

- [ADR 0019](../../../docs/adr/0019-release-versioning-and-api-compatibility.md#decision) decisions 1 (one version for every artifact), 2 (`docs/reference/compatibility.md`), 4 (ABI dumps; `swift-api-digester` in `meshlink-swift` CI), 6 (`CHANGELOG.md`, `checkChangelog`), 7 (the seven workflow steps) and 8 (App token, release-environment secrets), with its 2026-11-13 [amendment](../../../docs/adr/0019-release-versioning-and-api-compatibility.md#amendments): `macos-26`, Xcode 26.4.1.
- [ADR 0011](../../../docs/adr/0011-modules-toggles-and-presets.md#decision) decision 5 and its [amendments](../../../docs/adr/0011-modules-toggles-and-presets.md#amendments): `Package.swift` with URL and checksum, a fresh SwiftPM consumer as smoke test, the fixed coordinates and names.
- [ADR 0005](../../../docs/adr/0005-toolchain-and-dependency-baseline.md#decision), "CI" and "Publishing": vanniktech 0.37.0, SHA-pinned actions, register rows for `actions/attest-build-provenance` and `actions/create-github-app-token`.
- [ADR 0017](../../../docs/adr/0017-testing-architecture.md#decision) decision 7: every release needs a device evidence record.
- [Ticket 02](02-quality-gates.md) for `CHANGELOG.md` and the `checkChangelog` task in `check`; this ticket uses them and adds neither. [Ticket 04](04-apple-packaging-proof.md) for the license in every POM.
- [Ticket 58](58-release-infrastructure.md) for the environment, secret names and App; [ticket 59](59-pages-workflow.md) for the reusable Pages workflow.

## Acceptance criteria

- [x] `docs/reference/compatibility.md` maps each library release to its protocol versions, starting with 0.1.0 → protocol 1.
- [x] The tag job fails before the approval gate if the tag differs from the build's version, if any gate fails, if `CHANGELOG.md` has no section for the version, or if that section's evidence-record link does not resolve.
- [x] After the gate, in ADR 0019's order: sign and upload with `automaticRelease`; build `MeshLinkKit.xcframework.zip`, compute its checksum with `swift package compute-checksum`, attest it, and create the GitHub Release with `gh` using the changelog section as notes; call `pages.yml`; push `Package.swift`, `Sources/`, `Tests/` and the CI workflow from `swift/` to `meshlink-swift` with the binary target's URL and checksum, wait for its CI, and tag the same version; run the smoke tests.
- [x] Secrets are read only by jobs in the `release` environment. Default permissions are `contents: read`; each job widens only what it needs.
- [x] `meshlink-swift` CI, kept in `swift/`, builds and tests the package on the iOS simulator, writes a `swift-api-digester -dump-sdk` dump of `MeshLink`, and diagnoses it against the previous release's dump. With no earlier release, it stores the dump as the baseline.
- [x] `tools/release/verify_release.py --version <X.Y.Z>` (standard library only) downloads every Maven artifact from Central, checks its PGP signature against the fingerprint in `docs/reference/release-infrastructure.md` and its published checksums, resolves `meshlink-swift` at the tag in a fresh SwiftPM consumer under `build/`, recomputes the ZIP checksum, compares it with `Package.swift` and the GitHub Release, and runs `gh attestation verify`. Its parsing has unit tests against fixture files.
- [x] The Gradle smoke consumer runs a `VirtualMesh` scenario from the published `meshlink-testing`.
- [ ] Dry run: `workflow_dispatch` with `dry_run: true`, and `pull_request` runs touching the release files, use a throwaway signing key and no environment. They upload nothing, create no release or tag, deploy nothing and push nothing. They render the `meshlink-swift` update and build a consumer against the local ZIP. A dry run on this PR passes.
- [x] Every action is pinned to its latest stable release by SHA with a version comment, verified when written, and registered. `actionlint` passes.

## Proof commands

```sh
actionlint
./gradlew check
tools/maven-consumer/test.sh
tools/swiftpm-consumer/test.sh
python3 -m unittest discover tools/release
```

The dry run on this PR's `release.yml` run.

## Docs to update

- `CHANGELOG.md`: the release workflow entry.
- `docs/reference/compatibility.md` (new).
- `docs/how-to/release-meshlink.md` (new): tag, approve, verify, rerun steps 5–7 after a partial failure.
- [`docs/reference/dependencies.md`](../../../docs/reference/dependencies.md): release actions.
- [`PROJECT.md`](../../../PROJECT.md): the release workflow and `tools/release/`.

## Devices needed

None.

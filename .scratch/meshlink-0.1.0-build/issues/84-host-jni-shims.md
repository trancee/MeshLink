# Ship the libsodium host shims for app host tests

Status: done
Type: AFK
Blocked by: none
Blocks: 60a, the dry-run half of [60](60-release-workflow.md)

## Behavior

An app's Android host test (a JVM unit test) that runs `VirtualMesh` from the published `ch.trancee.meshlink:meshlink-testing` fails at the first node: `java.lang.UnsatisfiedLinkError: no meshlink_sodium in java.library.path` (found by ticket 60a's consumer probe against a full signed local publish, 2026-11-29). This repository's own host tests pass only because `meshlink.sodium-host-jni` puts a locally built shim on `java.library.path` through a project-only variant. [Test your app without phones](../../../docs/how-to/test-your-app.md) tells Kotlin users to do exactly this.

Owner decision (2026-11-29, option A):

- `meshlink-testing`'s Android variant carries the macOS arm64 and Linux x86_64 shims as Java resources. The test artifact is the only one that holds them, so they never reach an app's APK.
- `meshlink-crypto-sodium` loads its library through one Android loader. When `System.loadLibrary` fails, the loader extracts the shim for the JVM's host from the classpath and loads it with `System.load`. On any other host, or without `meshlink-testing`, it fails with a message that names the supported hosts or the missing dependency.
- Publishing (`-Pmeshlink.publish`) fails unless both shims are packaged. The release workflow builds the Linux shim in an ubuntu job and hands it to the macOS job (ticket 60a).

## Spec and ADR references

- [ADR 0004](../../../docs/adr/0004-crypto-provider-libsodium.md) "Binding"; [ADR 0011](../../../docs/adr/0011-modules-toggles-and-presets.md) (module roles); [ADR 0019](../../../docs/adr/0019-release-versioning-and-api-compatibility.md) decision 7.

## Acceptance criteria

- [x] Loader unit tests: a working `System.loadLibrary` loads nothing else; on failure the host's shim resource is extracted and loaded; an unsupported host and a missing resource fail with their messages.
- [x] `meshlink-testing`'s Android jar holds `ch/trancee/meshlink/crypto/sodium/host/<host>/<shim>` for every shim built or supplied (`-Pmeshlink.hostShims=DIR`); with `meshlink.publish` set, a missing host fails the build.
- [x] `tools/maven-consumer/test.sh` runs a consumer Android host test that delivers one `VirtualMesh` message from the published artifacts.
- [x] Docs: ADR 0004 amendment, `test-your-app.md` names the supported test hosts, lessons.md.
- [x] Kover stays at 100 %, detekt clean.

## Proof commands

- `./gradlew :meshlink-crypto-sodium:testAndroidHostTest --tests '*SodiumLibraryTest'`
- `tools/maven-consumer/test.sh`
- `./gradlew check`

## Docs to update

ADR 0004, `docs/how-to/test-your-app.md`, `docs/agents/lessons.md`, `CHANGELOG.md`.

## Devices needed

None.

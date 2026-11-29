# Compatibility

Which protocol versions each MeshLink release speaks, and which artifacts make up a release. [ADR 0019](../adr/0019-release-versioning-and-api-compatibility.md) defines the rules.

## Protocol versions

Two nodes link only when they speak a common protocol version; the capability read selects the highest one both speak ([link spec](../spec/link.md)). The protocol version changes only on an incompatible wire change, independently of the library version. A release that introduces version N + 1 also speaks N for at least one MINOR release.

| Release | Protocol versions | Links with |
|---|---|---|
| 0.1.0 | 1 | 0.1.0 |

## Release artifacts

One version covers every artifact of a release.

| Artifact | Where | Name for 0.1.0 |
|---|---|---|
| Kotlin library | Maven Central | `ch.trancee.meshlink:meshlink:0.1.0` |
| Test harness (`VirtualMesh`) | Maven Central | `ch.trancee.meshlink:meshlink-testing:0.1.0` |
| Internal dependencies, no API guarantee | Maven Central | `ch.trancee.meshlink:meshlink-core:0.1.0`, `ch.trancee.meshlink:meshlink-crypto-sodium:0.1.0` |
| XCFramework | GitHub Release `v0.1.0` of `trancee/MeshLink` | `MeshLinkKit.xcframework.zip`, with a build-provenance attestation |
| Swift package | `trancee/meshlink-swift`, tag `0.1.0` | product `MeshLink` |

## API compatibility

While the major version is 0, a breaking API change bumps the MINOR version, and a release can break the API of the previous one. The Kotlin ABI dumps and the Swift API dump of `meshlink-swift` CI record every change; the [changelog](../../CHANGELOG.md) states each change's SemVer impact. Only the latest release is supported.

# Update Kotlin to 2.5 and the NDK to 31 after 0.1.0

Status: ready-for-agent
Type: AFK
Blocked by: [ticket 64](64-release-0-1-0.md)

## Behavior

On 2026-12-07 the weekly freshness report found Kotlin 2.5.0 and NDK 31.0.16996043. The owner held both until 0.1.0 ships, because the device proofs run on Kotlin 2.4.21 and the NDK 30 libsodium build (ADR 0005, 2026-12-07 amendment). This ticket updates both and removes the hold.

## Acceptance criteria

- [ ] Read each release's notes and record any breaking change in the PR. Check SKIE's supported Kotlin versions and KGP 2.5's documented Gradle and AGP range; a range that admits Gradle 9.9 or AGP 9.5 ends that hold too.
- [ ] Update `kotlin` and `android-ndk` in `gradle/libs.versions.toml`, their rows in `docs/reference/dependencies.md`, and remove both from `HELD` in `tools/check_freshness.py`.
- [ ] The libsodium and JNI shim builds pass with NDK 31, and the self-hosted runners have it installed.
- [ ] `python3 tools/check_freshness.py` reports no held `kotlin` or `android-ndk`.

## Proof commands

- `./gradlew check koverVerify dokkaGenerate checkAgentDocs --continue`
- `python3 tools/check_freshness.py`

## Docs to update

ADR 0005 (amendment), `docs/reference/dependencies.md`.

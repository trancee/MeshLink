# Release MeshLink

This guide publishes a MeshLink version: the Kotlin artifacts to Maven Central, the XCFramework to a GitHub Release, the API reference to GitHub Pages, and the Swift package to `trancee/meshlink-swift`. One tag starts `.github/workflows/release.yml`; you approve it twice. [ADR 0019](../adr/0019-release-versioning-and-api-compatibility.md) defines the process.

## Before you start

- You are the repository owner: only you can approve the `release` environment.
- The release infrastructure exists: the `release` environment with its required reviewer, the Maven Central token and PGP key secrets, the GitHub App installed on `trancee/meshlink-swift`, and the signing key fingerprint. [Release infrastructure](../reference/release-infrastructure.md) lists them and how to read them back.
- `main` holds everything the release ships, and its CI is green.

## Prepare the release

1. On a branch, set the version in `gradle.properties` without `-SNAPSHOT`, for example `meshlink.version=0.1.0`.
2. In `CHANGELOG.md`, rename `## [Unreleased]` to `## [0.1.0]` and add a new empty `## [Unreleased]` above it. The section must link at least one device evidence record under `docs/evidence/`.
3. Add the release's row to [Compatibility](../reference/compatibility.md), with the protocol versions it speaks.
4. Merge the branch through a pull request. Its `release.yml` dry run, if the PR touches the release files, shows any finding as a warning; the tag run fails on it.

To try the whole workflow first, run it by hand from `main` with `dry_run` checked:

```sh
gh workflow run release.yml --ref main -f dry_run=true
```

A dry run runs every gate and every reversible step with a throwaway signing key, and publishes nothing. Its `release-candidate` artifact holds the signed Maven repository, the ZIP, and the rendered `meshlink-swift` tree.

A dry run can't reach the `release` environment, so it never uses the real signing key. To check that key before tagging, export it and its passphrase from wherever you keep them and run:

```sh
SIGNING_KEY="$(cat release-key.asc)" SIGNING_KEY_PASSWORD="…" python3 tools/release/check_signing_key.py
```

It signs a fixed message in a throwaway GnuPG home and prints `SIGNING_KEY signs as the recorded key …`, or an error. It never prints the key or the passphrase. The publish job runs the same check on the environment secrets before it uploads anything.

## Tag and approve

1. Tag the merged commit on `main` and push the tag:

   ```sh
   git switch main && git pull --ff-only
   git tag -a v0.1.0 -m "MeshLink 0.1.0"
   git push origin v0.1.0
   ```

2. Wait for the build job (60 to 90 minutes). It checks the tag against `gradle.properties` and `main`, checks the changelog section and its evidence link, reruns every gate on `macos-26`, signs into a local repository, and tests the XCFramework ZIP and the rendered Swift package.
3. Approve the **Publish to Maven Central and GitHub** job in the run's review panel. From here on the release can't be undone: Central versions are immutable. The job checks that the signing secrets sign as the recorded fingerprint, uploads to Central, attests the ZIP, and creates the GitHub Release with the changelog section as notes. The Pages job follows without approval.
4. Check the [GitHub Release](https://github.com/trancee/MeshLink/releases) and the Central deployment, then approve **Update and tag meshlink-swift**. The job pushes `Package.swift`, `Sources/`, `Tests/` and the CI workflow to `meshlink-swift`, waits for its CI, and tags the bare version, such as `0.1.0`. The first release is also the first push to `meshlink-swift`, and its API dump becomes the baseline that later releases are checked against.
5. The smoke job waits up to 120 minutes for the artifacts on Central, verifies the release, and builds a Gradle consumer and a SwiftPM consumer from what a user downloads.

## Verify the release yourself

From a clone of `main`, with `gh` signed in:

```sh
python3 tools/release/verify_release.py --version 0.1.0 --checksums --swift
```

It downloads every Maven artifact from Central and checks its PGP signature against the documented fingerprint and its checksums, then resolves `meshlink-swift` at the tag in a fresh consumer under `build/release/0.1.0/`, recomputes the ZIP checksum, and compares it with `Package.swift`, the GitHub Release digest, and the build-provenance attestation. It prints `verified` lines, or every error and exits 1.

## Recover from a failed job

Fix the cause, then choose **Re-run failed jobs** in the run. The jobs skip work a previous attempt finished, so a rerun never publishes twice:

| Failed job | What a rerun does |
|---|---|
| Build | Nothing was published. Fix the cause on `main`, delete the tag (`git push origin :refs/tags/v0.1.0`), and tag again. |
| Publish | Asks for approval again. If **Check the signing key** failed, nothing was uploaded: replace `SIGNING_KEY` or `SIGNING_KEY_PASSWORD` in the `release` environment and rerun. It skips the Central upload once the version is on Central, and keeps an existing GitHub Release whose ZIP matches. If the upload went through but the version isn't on Central yet, wait until it is before rerunning. |
| Pages | Deploys the reference again. |
| Update and tag meshlink-swift | Asks for approval again. It skips the commit if `meshlink-swift` already has the package, and the tag if it already points at that commit. |
| Smoke | Waits for Central again. After 120 minutes without the artifacts, rerun it later. |

A failure after the publish job can't change what users download from Central. If the published release is broken, ship a fixed version; only the latest release is supported.

## After the release

On a branch, set `gradle.properties` to the next development version, such as `meshlink.version=0.2.0-SNAPSHOT`, and merge it.

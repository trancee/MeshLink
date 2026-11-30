# Release infrastructure

The accounts, secrets and repositories that a MeshLink release uses outside this repository's code. [ADR 0019](../adr/0019-release-versioning-and-api-compatibility.md) decisions 7 and 8 set the rules; [Release MeshLink](../how-to/release-meshlink.md) uses them. This page names every secret, never its value. Read back on 2026-11-30.

## Facts

| Item | Value |
|---|---|
| Maven Central namespace | `ch.trancee`, verified (DNS TXT record on `trancee.ch`) |
| Maven Central group | `ch.trancee.meshlink`, shared with the separate MeshLink-crypto project's `meshlink-crypto*` artifacts; no artifact ID overlaps |
| Signing key fingerprint | `596A24955720DDF556C233F8C9E0F0E1681C9AF1` |
| Signing key | Ed25519, created 2026-03-01, no expiry; the same key signs the MeshLink-crypto releases |
| Signing key keyserver | `keyserver.ubuntu.com` (Maven Central reads it); not on `keys.openpgp.org` |
| Swift package repository | [`trancee/meshlink-swift`](https://github.com/trancee/meshlink-swift), public, default branch `main` |
| GitHub App | `meshlink-release`, private to the `trancee` account |

## Environment `release` in `trancee/MeshLink`

| Rule | Setting |
|---|---|
| Required reviewer | `trancee`; self-review allowed, as the sole reviewer |
| Deployments | tags matching `v*` only |

| Name | Kind | Purpose | Used by |
|---|---|---|---|
| `MAVEN_CENTRAL_USERNAME` | secret | Central Portal user token name | `publish` job, as `ORG_GRADLE_PROJECT_mavenCentralUsername` |
| `MAVEN_CENTRAL_PASSWORD` | secret | Central Portal user token password | `publish` job, as `ORG_GRADLE_PROJECT_mavenCentralPassword` |
| `SIGNING_KEY` | secret | private signing key | `publish` job, as `ORG_GRADLE_PROJECT_signingInMemoryKey` |
| `SIGNING_KEY_PASSWORD` | secret | passphrase of `SIGNING_KEY` | `publish` job, as `ORG_GRADLE_PROJECT_signingInMemoryKeyPassword` |
| `RELEASE_APP_PRIVATE_KEY` | secret | private key of the `meshlink-release` App | `swift` job, `actions/create-github-app-token` |
| `RELEASE_APP_CLIENT_ID` | variable | client ID of the `meshlink-release` App | `swift` job, `actions/create-github-app-token` |

No repository-level or organization-level copy of any of these exists.

## GitHub App `meshlink-release`

| Setting | Value |
|---|---|
| Installed on | `trancee/meshlink-swift` only (selected repositories) |
| Repository permissions | Contents read and write (push `main`, tag); Workflows read and write (push `.github/workflows/ci.yml`); Actions read (wait for `meshlink-swift` CI); Metadata read |
| Webhook | off |

## `trancee/meshlink-swift` rulesets

| Ruleset | Target | Rules | Bypass |
|---|---|---|---|
| `protect-branches` | every branch | block deletion, block force-push | none |
| `protect-tags` | every tag | block deletion, block force-push | none |

A pushed release tag such as `0.1.0` can never move or disappear.

## Read it back

These commands print names and settings, never secret values:

```sh
gh api repos/trancee/MeshLink/environments/release
gh secret list --env release --repo trancee/MeshLink
gh variable list --env release --repo trancee/MeshLink
gh secret list --repo trancee/MeshLink
gh api repos/trancee/meshlink-swift
gh api repos/trancee/meshlink-swift/rulesets
curl -s "https://keyserver.ubuntu.com/pks/lookup?op=index&options=mr&search=0x596A24955720DDF556C233F8C9E0F0E1681C9AF1"
```

The App is private, so its installation scope and permissions show only on its settings page, `https://github.com/settings/installations`.

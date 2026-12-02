# Wire the live release to its accounts

Status: done
Type: HITL
Blocked by: 58, 60a

Split from [60](60-release-workflow.md) (owner 2026-11-29): the steps that need ticket 58's accounts.

## Behavior

With the `release` environment, its secrets, the App and `trancee/meshlink-swift` in place (ticket 58), the workflow from ticket 60a gets the facts it reads and its first real runs short of a release.

## Spec and ADR references

- [Ticket 60a](60a-release-dry-run.md) for `release.yml` and `tools/release/`; [ticket 58](58-release-infrastructure.md) for the environment, secrets, App and `docs/reference/release-infrastructure.md`.
- [ADR 0019](../../../docs/adr/0019-release-versioning-and-api-compatibility.md#decision) decisions 7 and 8.

## Acceptance criteria

- [x] `verify_release.py` reads the PGP fingerprint from `docs/reference/release-infrastructure.md`; its unit tests cover the recorded format.
- [x] The workflow's secret and variable names match those ticket 58 recorded.
- [x] `verify_release.py` fetches the release key from a keyserver that has it: `keyserver.ubuntu.com` (ticket 58), not only `keys.openpgp.org`; unit tests cover the lookup URL.
- [x] The signed publish proves that the `SIGNING_KEY` secret signs with the recorded fingerprint before anything is uploaded.
- [x] ~~**Owner approval:** the initial `meshlink-swift` content (rendered from `swift/`, including its CI workflow) is pushed once, and its CI passes on the simulator and stores the first digester baseline.~~ Moved to the 0.1.0 release (owner decision A, 2026-11-30; ADR 0019 v6): before a release the CI has no ZIP to name, the App key is reachable only from `v*` tags, and the rulesets keep any test branch.
- [x] **Owner approval:** a dry run on `main` after merge passes (run 46706682241, 2026-11-30).
- [x] No tag is pushed in this ticket (none in `trancee/MeshLink` or `trancee/meshlink-swift`).

## Proof commands

```sh
gh workflow run release.yml --ref main -f dry_run=true
gh run list --repo trancee/meshlink-swift --limit 1
python3 -m unittest discover tools/release
```

## Docs to update

- `docs/how-to/release-meshlink.md`: any step the real environment changes.

## Devices needed

None.

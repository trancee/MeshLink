# Names are full words, not abbreviations

Status: done
Type: AFK

## Behavior

Constitution Q3 asks for full, descriptive names, but nothing enforced it: the code held `conn`, `ref`, `cb`, single-letter parameters and cinterop lambdas such as `{ o -> }`. Owner decision 2026-12-03: full names everywhere (`conn` → `connection`; `id` stays), in production code, tests and Python tools, plus an automated gate.

Owner decisions:

- Keep spec symbols that mirror the Noise and ML-KEM specs: `k`, `n`, `dh`, `ek`, `dk`, `ct`, `ik`, `xx`.
- Keep the `Millis` suffix.
- Rename `PeerRef`/`LinkRef` to `PeerReference`/`LinkReference` (public, pre-1.0), the `Cb*` Core Bluetooth types to `CoreBluetooth*`, and `DocRegions` to `DocumentationRegions`, with the Gradle tasks `checkDocumentationRegions` and `updateDocumentationRegions` (owner 2026-12-03).
- Rename the cinterop pointer lambdas (`{ o -> }` → `{ outputPointer -> }`).

## Spec and ADR references

- Constitution Q3 (no amendment; this adds V4 automation).

## Acceptance criteria

- [x] `checkNames` (root, part of `check`) fails on short or abbreviated Kotlin, Swift and Python declarations; `NamesTest` proves it.
- [x] detekt naming patterns reject single-letter names outside the allowed set.
- [x] Every module, test source set and Python tool passes both; spec vectors unchanged.

## Proof commands

- `./gradlew check`
- `python3 tools/spec/gen_vectors.py && python3 tools/spec/check_spec.py`

## Docs to update

`PROJECT.md` gates, `CHANGELOG.md`, ADRs 0006, 0007 and 0020 (renamed types).

## Devices needed

None.

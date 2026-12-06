# A lab rerun never reads an earlier run's results

Status: done
Type: AFK

## Behavior

Ticket 26's pixel6 + nothing2 post-quantum open run was archived after the chunk failure (ticket 116) and rerun under the same run id. The lab app appended to `results/<run>.jsonl`, and `adb install -r` keeps app data, so pixel6 still held the earlier attempt's `done`/`fail` record. `lab.py` read a finished outcome at once and reported "no peer linked", while nothing2's record shows the new run linked to pixel6 and delivered both ways.

Fix: the lab app's `resultsFile` writer replaces the file with a run's first line and appends the rest, on Android and iOS.

## Acceptance criteria

- [x] `ResultsFileTest`: a second writer for the same run id leaves only its own lines; red before the fix with the stale `done` line first.

## Proof commands

- `./gradlew :labapp-shared:testAndroidHostTest :labapp-shared:iosSimulatorArm64Test`

## Docs to update

`docs/agents/lessons.md` (Device lab root causes).

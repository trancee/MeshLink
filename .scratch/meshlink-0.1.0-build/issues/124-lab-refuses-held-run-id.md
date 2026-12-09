# A lab run refuses a reused run id and an app from another commit

Status: done
Type: AFK

## Behavior

Found in ticket 62. An attempt ran on a stale app, so its `build/lab/r62-*` folders were moved aside and the block was rerun under the same run ids. `lab.py` polls each phone right after launch. Until the new app writes its first line (ticket 117), the phone still holds the earlier attempt's `results/<run>.jsonl` with its `done` record, so `wait` read it at once. pixel6's pulled file was byte-identical to the earlier attempt's, while p10lite's showed the new run reaching `Read` from pixel6. The local-folder guard can't see a phone's file.

Fix: before it builds or installs, `lab.py run` fetches each phone's results for the run id and its `whoami` step and refuses with `<aliases> already hold results for <run>; pick another --run-id` (`held_results`).

The same block first ran on apps from an older commit: `--no-build` installs whatever the worktree's build folders hold, and `build` builds only for the platforms and teams of the run's phones, so the iPhones of later pairs got an app from before PR #226. Fix: `build` stamps each app with the commit (`lab-commit` beside the APK and in each team's products folder), and `--no-build` refuses a phone whose app is unstamped or stamped with another commit (`stale_builds`).

## Acceptance criteria

- [x] `HeldResultsTest`: a phone holding the run id or its `whoami` id is named; red before the fix with an empty list.
- [x] `StaleBuildsTest`: an app stamped with another commit or not stamped is named; red before the fix with an empty list.

## Proof commands

- `python3 -m unittest discover -s tools/lab/tests`

## Docs to update

`docs/agents/lessons.md` (Device lab root causes).

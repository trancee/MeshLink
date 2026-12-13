# Add the `fleet-smoke` lab scenario

Status: done
Type: AFK

## Behavior

Ticket 63 needs a fleet scenario, and `tools/lab/` has none: the `mesh-line-*` scenarios cap at 8 phones and force a line. `fleet-smoke` runs every phone of the lab in one mesh with no link restriction, as an app would (owner, 2026-12-13: all reachable phones, open topology, this traffic mix):

- A `whoami` step records each phone's NodeId first, as the mesh lines do.
- `Classical`. Each phone gets 180 s to link, then sends for 600 s, then drains for 300 s (1,080 s in all).
- Traffic per phone: a 1,024 B unicast every 10 s, round-robin over the other phones (60 in all), and a 1,024 B broadcast every 120 s (5 in all).
- A phone passes when every unicast it sent reached `Delivered`, every unicast and broadcast meant for it arrived exactly once and intact, and nothing else arrived.
- Every phone samples its peer count, its links' byte counters and its queues every 30 s and records every diagnostic.
- `lab.py` takes 2 to 64 phones for `fleet-smoke`. After the run it reads each Android phone's `dropbox` for crashes and ANRs of the lab app since the launch, and fails the phone on one. An iPhone that crashes writes no `done` record.
- The evidence record lists per-phone sent, delivered and received counts, crashes and ANRs, the diagnostic codes seen and the most links at once.

## Acceptance criteria

- [x] `FleetRules` unit tests: the send schedule, the round-robin targets and the expected messages per sender.
- [x] `test_line.py` (or a new `test_fleet.py`): the plan takes 2 to 64 phones, the crash and ANR check reads `dropbox`, and the details line holds the counts.
- [x] A 3-phone `fleet-smoke` run passes on real phones (`--duration` shortened is fine), and `lab.py evidence` writes its record: [`docs/evidence/2026-12-13-fleet-smoke-3`](../../../docs/evidence/2026-12-13-fleet-smoke-3/README.md) (pixel6, nothing2, ip15, 600 s).
- [x] `tools/lab/README.md`, `labapp` docs and ticket 63's proof command name the scenario.

## Blocked by

None.

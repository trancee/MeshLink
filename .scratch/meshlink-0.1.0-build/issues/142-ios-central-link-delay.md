# Link an iPhone central to an Android peripheral promptly, and relink after a loss

Status: needs-triage
Type: AFK

## Behavior

In ticket 138's rerun (`15f36e3a`, Pixel 6 + iPhone 12 mini, CoC), both runs whose link opened with the iPhone as central took about 7 min to open their first link (`t138-p6m-per-classical-2` at 410 s, `t138-mp6-cen-pq-2` at 443 s). In `t138-mp6-cen-pq-2` the link then closed `ConnectionLost` at 567 s and did not reopen in the remaining 333 s, so 130 messages were never delivered. The two runs whose link opened with the Pixel 6 as central linked at 4 s and 62 s. The phones ran one after another, with the lab apps stopped between runs.

The matrix at `ea9e61ee` (`t138-*-3`, 2026-12-31) repeated the delay with the iPhone as central: `t138-p6m-per-classical-3` linked at 429 s and `t138-mp6-cen-pq-3` at 125 s, against 69 s and 30 s with the Pixel 6 as central. No link was lost in those runs.

Expected: two members of one mesh in reach link within the discovery and connect budget of their preset, in either role, and relink after a `ConnectionLost` while both still run.

## Acceptance criteria

- [ ] The cause is found and stated, with the run records or HCI/sysdiagnose evidence that shows it (link layer, discovery, connect or the lab apps).
- [ ] A test fails before the fix where a seam reaches the cause; if none does, the ticket says so.
- [ ] A device rerun of the iPhone-central pairing links within the budget and relinks after a forced loss.

## Decisions

1. Owner 2026-12-31: opened from ticket 138 (decision 5); ticket 138's rules do not depend on it.

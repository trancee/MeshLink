# Connect failures mark an address stale

Status: needs-triage
Type: HITL

## Behavior

When a central dials an identifier-less candidate (an iPhone peripheral, whose advertisement carries no identifier) and every connect attempt fails, the address is treated like one that belongs to another mesh:

1. `LinkLimits.connect` tries once and retries a `TRANSIENT` failure `CONNECT_RETRIES` (3) times with a 500 ms × n backoff, then returns `null`.
2. `Links.central` then calls `vet(null)`.
3. `Scanner.vet` marks the address stale (`ML2006 StaleAddressMarked`) and drops the candidate.
4. Sightings keep the address stale. It is dialed again only after it goes unseen for `candidate-unheard-max` (10 min).

So a burst of link-layer failures in the first seconds (Android status 133, HCI reason 0x3E "connection failed to be established") stops the pair from linking for as long as both phones stay in range.

## Evidence

Ticket 62 direct-message block at `1af43171` (raw records in `build/lab/r62d-*` on the lab Mac, not committed):

- 39 of 48 runs passed first time.
- All 9 misses were "no peer linked": the Android central logged fast 133 / 0x3E failures right after the start (for example, `xcover4` → `ipx` in the classical profile: 8 attempts, each failing within 0.5 s, all within about 12 s), and then no further dials for the rest of the 60 s run.
- The same 9 runs with fresh run ids at the same commit: 8 passed on the first rerun, `nothing2` → `ip15` in the classical profile on the second.

The lab apps record no `ML2006` or platform log lines (separate triage item), so the records show the failed dials but not the stale marking itself; the sequence above comes from the code.

## Questions for triage

- Should a connect that fails, as opposed to a capability record that names another mesh, mark the address stale at all? An alternative is a shorter, growing back-off per address (for example 5 s, 10 s, 20 s … capped) that leaves the address dialable.
- Does the answer differ by failure kind (`TRANSIENT` versus a permanent refusal)?
- How should a VirtualAir scenario express a link-layer failure burst at start, so the fix gets a red test?

## Docs to update

ADR 0010 (decision 5 and its amendment on stale addresses), the spec's connect-retry section, `docs/agents/lessons.md`, and the troubleshooting page for "peers not found".

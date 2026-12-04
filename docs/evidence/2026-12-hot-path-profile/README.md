# Hot-path allocation and CPU profile of a density run: evidence

- **Date:** 2026-12-04 (ticket 115 the same day).
- **Ticket:** `.scratch/meshlink-0.1.0-build/issues/114-hot-path-allocation-baseline.md`
- **Follow-up:** `.scratch/meshlink-0.1.0-build/issues/115-hot-path-cpu-scans.md`
- **Code:** the three fixes and the `-Pdensity.jfr` hook ship in the ticket 114 pull request, the `Holding` and `Tombstones` indexes in the ticket 115 one; the analysis programs are in [`raw/`](raw/).

## Evidence labels

| Label | Meaning |
|---|---|
| **[RUN]** | Measured in the named run. The output is in [`raw/`](raw/). |
| **[SRC]** | Read in the MeshLink source. |

## 1. Question

The 2026-12 codebase audit flagged hot paths that key maps by `ByteArray.toHexString()` strings and concatenate byte arrays with `+` (Tlv, DeliveryReceipt). Which allocation and CPU sites does a real mixed workload actually spend on, and which changes does that justify?

## 2. Setup

- Workload: the `n200-low` density cell, seed 1, in `measureOnly` mode: 200 nodes in `VirtualAir`, 15 min of virtual time, the mobility and link churn of `DensityCell`.
- Command (needs a Java 21 JDK, run from the repository root):

  ```sh
  ./gradlew :meshlink-testing:densityTest -Pdensity.measureOnly=true \
    -Pdensity.cells=n200-low -Pdensity.seeds=1 -Pdensity.jfr=build/profile
  ```

  `-Pdensity.jfr=DIR` starts Java Flight Recorder with the JDK's `profile` settings in each test JVM and writes `DIR/<pid>.jfr`. It adds no dependency.
- Analysis: [`raw/Rank.java`](raw/Rank.java) ranks samples by leaf frame and first `ch.trancee` frame; [`raw/Sites.java`](raw/Sites.java) sums inclusive shares for named sites; [`raw/Stacks.java`](raw/Stacks.java) prints the stacks under one frame. Run each with `java <file> <recording> <event> …`.
- Host: Apple M1, macOS 27.0.1, OpenJDK 21.0.13.1. The self-hosted CI runner shares this Mac, so CPU sample counts and wall times are noisy; allocation weights are not timing-dependent.
- The Kover agent of `testAndroidHostTest` is on the test JVM in both runs, so both runs carry the same instrumentation.

Allocation figures are the sum of `jdk.ObjectAllocationSample` weights, JFR's estimate of bytes allocated.

## 3. Findings

### The audit's candidates are small [RUN]

| Site | Allocation | CPU samples |
|---|---|---|
| `+` concatenation in `Tlv` | 0.0 % | 0.0 % |
| `+` concatenation in `DeliveryReceipt` | 0.2 % | 0.0 % |
| `toHexString()` map keys, apart from the `Roster` sort below (measured after its fix) | 2.6 % | 3.0 % |

### Three sites the audit did not name dominated [RUN] [SRC]

| Site | Cause | Before | After |
|---|---|---|---|
| `Roster.publish` | sorted peers by `nodeId.toString()`, formatting 64 hex digits on every comparison | 12.8 GB (12.6 %) | 2.3 GB (3.1 %) |
| `LinkFrame.CatchUp.section` | `fold { bytes + entry }` copied the whole section once per entry | 10.9 GB (10.7 %) | 0.2 GB (0.3 %) |
| `Links.serve` | called `timer.cancel()` on every inbound chunk after the handshake; each call on the finished timer builds a `JobCancellationException` with a stack trace | 8.4 GB (8.3 %) | 1.2 GB (1.7 %) |
| **Whole run** | | **101.6 GB** | **73.3 GB (−28 %)** |

The fixes: `NodeId.order()` compares unsigned bytes, the same order as the hex digits; `section` writes into one array of the exact size; the serve loop cancels the timer only while it is active.

**Behavior is unchanged [RUN].** The fixed build and `main` at `3b51e286` (run without JFR) wrote the same `n200-low` row to `meshlink-testing/build/density/n200-low.md` apart from wall time. Unicast and broadcast delivery per sender class, idle control share, busiest node in B/s, verdict:

```text
| n200-low | 416/416 | 198/198 | – | 8205/8205 | 2693/2693 | – | 0.0927% | 4075 | … | pass |
```

### CPU-only sites (ticket 115) [RUN] [SRC]

Each took 4–7 % of CPU samples in this run and under 2 % of allocation. Ticket 115 measured each with [`raw/Inclusive.java`](raw/Inclusive.java): three JFR runs per variant on an idle Mac, mean samples whose stack holds the site ([`raw/cpu-sites-base-1.txt`](raw/cpu-sites-base-1.txt) and its siblings).

| Site | Cause | Base | Changed |
|---|---|---|---|
| `HandOver.flush` → `Holding.toward` | every relayed frame filtered all held frames twice for its source tag | 171 (8.0 %) | 18 (0.9 %) |
| `Tombstones.buries` | scanned up to 1,000 kept tombstones per frame to hold | 158 (7.4 %) | 11 (0.5 %) |
| `Tombstones.keep` | purged the whole store on every keep | 164 (7.7 %) | 10 (0.5 %) |
| `Lanes.put` | every put wakes every waiting sender of the node | 188 (8.8 %) | not changed |

The fixes: `Holding` indexes its unicasts by destination tag; `Tombstones` indexes its store by message id and purges expired tombstones only when the store is full and the earliest expiry has passed. An expired tombstone is never offered and buries nothing, so the lazier purge changes no result. With both, all three runs wrote the row above, apart from wall time ([`raw/cpu-sites-changed-1.txt`](raw/cpu-sites-changed-1.txt) and its siblings).

`Lanes.put` was not changed. Waking a waiting sender only when a put fills an empty lane cut the site to 4.1 %, but changed the seeded run: 415/416 unicasts and 4,170 B/s at the busiest node, and the one late message kept the run going at twice the CPU time ([`raw/cpu-sites-lanes-1.txt`](raw/cpu-sites-lanes-1.txt) and its siblings). Tagged debug code found no sender left waiting on a lane holding frames; the dropped wake-ups were no-ops for other peers' senders, and removing them reorders how the nodes' coroutines interleave. The cost is the test scheduler's dispatch of those wake-ups; on a phone a node wakes only its few links' senders.

Total samples per run fell from 2,133 to 1,996 and wall time did not measurably change (200–232 s base, 212–227 s changed): the simulator dominates.

### The harness dominates what remains [RUN]

`VirtualAir`, `SeededMesh`, `CellRun` and the coroutine test scheduler account for 54 % of the remaining allocation (39 % before) and about 30 % of CPU samples. That cost is the simulator's, not the library's.

## 4. Decision

Owner, 2026-12-04: ship the three fixes; file the CPU-only sites as ticket 115; no kotlinx-benchmark baseline (ticket 114 option B), since no site needs a repeatable microbenchmark.

Owner, 2026-12-04 (ticket 115): ship the `Holding` and `Tombstones` indexes; drop the `Lanes` change, which changes the seeded result.

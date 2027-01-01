# Choose Android advertising power from the density class

Status: needs-triage
Type: HITL

## Behavior

Since ticket 142, Android advertises at `TX_POWER_HIGH` (+1 dBm) all the time (ADR 0010 amendment of 2026-12-31). The owner asked whether a node could lower its power once it has enough peers and raise it again when it needs more.

Advertising power decides who can find this node, not how many peers this node finds. So the trigger is the density class (ticket 36, ADR 0008), not a count of sightings. Proposal to test: `TX_POWER_HIGH` in low and medium density, `TX_POWER_MEDIUM` (−7 dBm) in high density. `AdvertisingSet.setAdvertisingParameters()` changes the power of a running set while advertising is paused and keeps its address (AOSP `AdvertisingSet`). A new set would change the address mid-epoch under the same payload, against ADR 0010 decision 3. iOS lets an app set no advertising power, so only Android nodes adapt.

Open costs, none measured yet:

- **Proximity:** peers bucket by RSSI samples, some taken from advertisements (ADR 0007 decision 10). A runtime power change shifts an Android peer's readings by about 8 dB, and the advertisement carries no TX power field.
- **Energy:** the cost of +1 dBm over −7 dBm advertising on Android, against scanning and links.
- **Reach:** a node in a dense cluster may be the only bridge for a far node; ticket 142 shows a weak advertisement costing minutes of link-up or the link itself.

## Acceptance criteria

- [ ] Prototype on a throwaway branch: density-class-driven Android advertising power.
- [ ] Energy measured on at least one Android phone at both powers (advertising only and in a running mesh).
- [ ] Fleet run in high density: link-up time and coverage versus fixed `TX_POWER_HIGH`, plus a `link-proximity` run at each power.
- [ ] The owner decides adopt or reject with that evidence; the decision is recorded in ADR 0010.

## Decisions

1. Owner 2026-12-31: opened from ticket 142; ticket 142 ships fixed `TX_POWER_HIGH` without waiting for this.

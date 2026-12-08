# Intermittent slow link-up between lab phones

Status: needs-triage
Type: HITL

## Behavior

Most lab runs open their first link 2–12 s after both apps start. Some take far longer, and nothing shows in between: no `ConnectFailed`, no scan or advertising failure, and both phones list no peers until the link opens.

| Run | Pair (role) | First link |
|---|---|---|
| `t33-credit-se` | `se2016` peripheral, `pixel6` central | 139.4 s |
| `t33-coc-p10-2` | `p10lite` central, `pixel6` peripheral | 77.2 s |
| `t33-phy-pn` | `pixel6` central, `nothing2` peripheral | 70.7 s |
| `t33-coc-p10` | `p10lite` central, `pixel6` peripheral | 37.4 s |
| `t33-credit-ip-dbg` | `ip15` peripheral, `p10lite` central | none in 180 s |

Reruns on the same pairs linked in 3–11 s; `t33-credit-se-2` linked in 10.4 s. A late link eats a fixed-length scenario's time: `t33-credit-se` failed only because its burst had about 25 s left before the check.

Each run's raw records are in `build/lab/<run>/` on the lab Mac and are not committed. The lab apps record only `ML3001`/`ML3002` and connect failures, so the records can't tell whether the delay is in scanning, advertising or connecting.

## Questions for triage

- Is this the discovery latency the spec expects from the default scan and advertising schedule ([ADR 0010](../../../docs/adr/0010-discovery-and-advertising.md)), or a defect?
- Which evidence first? One option: the lab apps record every diagnostic (`ML2001` scan windows, `ML2006`), an HCI trace is taken on the Android side, and the run repeats until one is slow.
- Should fixed-length scenarios start their clock at link-up, so that a late link doesn't fail an unrelated check?

## Docs to update

Depends on the answer: ADR 0010 and `docs/agents/lessons.md` if the delay is expected; otherwise the fix's own docs.

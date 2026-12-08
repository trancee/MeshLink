# Fix the lab faults

Status: done
Type: HITL
Blocked by: 16

## Behavior

Every lab phone that the release runs need is reachable, has Bluetooth on, and answers `tools/lab/` within its timeouts. The three faults known since the 0.1.0 map are fixed or written off with a reason: Bluetooth off on 5 remote phones, the nova 9 adb timeout, and the Pixel 4a address. The owner fixes physical faults; an agent finds them, verifies each fix, and records what it learned.

## Spec and ADR references

- [0.1.0 map ticket 06](../../meshlink-0.1.0/issues/06-release-device-evidence.md#answer): the lab-fault ticket and its three faults.
- [ADR 0017](../../../docs/adr/0017-testing-architecture.md#amendments), 2026-11-13 amendment: an agent runs `tools/lab/` from a dedicated worktree; the owner fixes physical lab faults.
- [Device-lab lessons](../../../docs/agents/lessons.md#device-lab): remote adb through the `adb-server` alias, aliases resolved through a local untracked mapping, no serials or addresses in committed files, long device jobs in a dedicated worktree.
- The inventory lives outside the repository in `../android-devices/devices.md`. Nothing from it is copied into this repository except aliases.

## Acceptance criteria

Checklist. The agent runs each check, the owner fixes what it finds, and the agent runs the check again:

- [x] **Inventory:** the agent lists every remote Android phone with `ADB_SERVER_SOCKET=tcp:adb-server:5037 adb devices -l`, maps transports to aliases locally, and names the 5 phones with Bluetooth off by alias only.
- [x] **Bluetooth off on 5 phones:** for each, the owner finds why it is off (user toggle, airplane mode, a stack crash, a policy) and fixes it. Verify with `adb -s <transport> shell settings get global bluetooth_on` printing `1`, and with the discovery scenario passing between that phone and a known good one.
- [x] **nova 9 adb timeout:** the owner restores a working transport. Verify with `timeout 15 adb -s <transport> shell getprop ro.build.version.release` returning within 15 s on three tries in a row.
- [x] **Pixel 4a address:** the owner fixes the address the lab resolves for the phone, in the local mapping and the out-of-repository inventory. Verify that `adb devices -l` lists it as `device` and that the alias resolves to that transport.
- [x] **The 8 release phones** (`p10lite`, `xcover4`, `nothing2`, `pixel6`, `se2016`, `ipx`, `ip15`, `ip12mini`): each installs and launches the lab app, through adb, `xcrun devicectl` (iOS 17 and later) or libimobiledevice (iOS 15 and 16), and the iPhone apps are re-signed within their 7-day free-team expiry.
- [x] **Fleet count:** at least 15 phones pass the discovery scenario, so ticket 63 can run. The list is recorded by alias.
- [x] A fault that cannot be fixed is recorded with its cause, and the phone is left out of the runs. If that leaves fewer than 15 reachable phones or breaks the 8-phone set, the owner decides before tickets 62 and 63 start.
- [x] New root causes and verified commands go into the "Device lab" section of `docs/agents/lessons.md`. `python3 tools/check_private.py` passes on the change.

## Proof commands

```sh
python3 tools/lab/lab.py run --scenario <discovery-scenario> --devices <fixed-alias>,<known-good-alias>
python3 tools/lab/lab.py run --scenario <discovery-scenario> --devices p10lite,xcover4,nothing2,pixel6,se2016,ipx,ip15,ip12mini
python3 tools/check_private.py
npx --yes markdownlint-cli2@0.24.1 "docs/**/*.md"
typos
```

`<discovery-scenario>` is the discovery scenario name ticket 16 defines. The per-fault `adb` checks above are diagnostics, not gates.

## Docs to update

- [`docs/agents/lessons.md`](../../../docs/agents/lessons.md#device-lab): root causes and commands found.
- `../android-devices/devices.md` (outside the repository): the owner updates transports and states.

## Devices needed

The 5 phones with Bluetooth off, the nova 9 (`nova9`), the Pixel 4a (`pixel4a`), the 8 release phones, and enough other lab phones for 15. Hosts: the remote adb server (`adb-server`), the Mac with `xcrun devicectl` and libimobiledevice. The owner must be at the lab.

## Findings

### Fleet (2026-12-08)

46 phones passed `direct-message` (unsecured, 60 s) at least once, at `f1f85080`: `a16` `a80` `cph2135` `cph2251` `cph2359` `edge30` `flip4` `gx6` `ip12mini` `ip15` `ipx` `mate20pro` `mi8` `minote3` `nokiac12` `nokiax20` `nord` `nord2` `nordce5` `nothing1` `nothing2` `nova9` `nova9se` `oneplus6` `oppo` `oppoa5` `p10lite` `p30lite` `pixel4a` `pixel6` `pixel7pro` `pocof1` `pocom3` `pocom4pro` `pocom5` `redmi12` `redmia3` `redminote11` `reno13` `rmx3263` `rmx3710` `s10e` `se2016` `se2020` `xcover4` `xiaomi12x`. All 8 release phones are among them. `xiaomi12x` passes only with some partners and is left out of the runs (below).

### Faults fixed

- Bluetooth off on 6 phones, not 5: the user toggle, with Google Location's Bluetooth scanning keeping BLE on. Turned on by `svc` (API 31+) or the enable dialog (API 28–30).
- `nova9` and `pixel4a`: transports answer; `pixel4a` mapped to its current transport.
- `a16` and `s10e`: wall clocks off by 913 s and 42 days (Wi-Fi disconnected, so no network time). Fixed, and `lab.py` now checks clocks before every run (PR #224).
- `mate20pro`: Location off. Turned on.
- `xcover4`: wedged Bluetooth stack. Rebooted. Library gaps filed as tickets 122 and 123.
- `xiaomi12x` and `pocom4pro`: MIUI install restriction. USB installs allowed.
- `cph2135`, `nord`, `nord2`: dropped to USB MIDI with adbd off. Owner turned USB debugging back on.

### `xiaomi12x`: connections fail to establish with some partners (left out)

Written off 2026-12-08 after 30 runs of `direct-message` (unsecured). The phone is not one of the 8 release phones.

| Partner | Pass |
|---|---|
| `flip4` | 3 of 3 |
| `s10e` | 2 of 2 |
| `pocom3` | 1 of 2 |
| `pixel6` | 2 of 9 |
| `pixel7pro` | 1 of 6 |

- Symptom: "no peer linked" on both phones. Both phones try to connect, in both roles. The controller reports the connection created (LE Enhanced Connection Complete, status 0), and 250 ms later reading the peer's features fails with HCI `0x3E` (Connection Failed to be Established): the peer never answered on the first connection events. Pixel centrals report GATT status 147, then 133. Signal is about −50 dBm and the clock is in time.
- Ruled out: wall-clock skew (0 s); signal strength; a wedged stack (a Bluetooth toggle and a reboot left the pass rate unchanged); 2.4 GHz traffic from adb over Wi-Fi (the same rate on USB adb); the partner's controller vendor (it passes with Broadcom `s10e` and Qualcomm `flip4`, and fails with Broadcom Pixels and Qualcomm `pocom3`).
- Cause: a link-layer fault at connection setup between this phone and some partners. MeshLink cannot change it because the platform owns the connection parameters. The library already retries each connect.

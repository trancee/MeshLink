# Lab tools

`lab.py` runs lab scenarios on real phones with the lab apps in [`labapp/`](../../labapp/) and turns a run into a T9 evidence record ([ADR 0017](../../docs/adr/0017-testing-architecture.md) decision 7 and its 2026-11-15 lab tools amendment). It uses the Python standard library only.

## Before the first run

1. Create a dedicated worktree. `lab.py run` refuses the main checkout and any uncommitted change, so each run names exactly one commit:

   ```sh
   git worktree add ../meshlink-lab <branch-or-commit>
   cd ../meshlink-lab
   ```

2. Install the host tools: Xcode, [XcodeGen](https://github.com/yonaskolb/XcodeGen), `libimobiledevice` and `ideviceinstaller` (for iOS 15 and 16), and the Android SDK platform-tools. The [dependency register](../../docs/reference/dependencies.md#lab-apps-never-published) lists the versions.
3. Create the local lab configuration folder `~/.config/meshlink-lab/` (or set `MESHLINK_LAB_CONFIG` to another folder). It holds the only mapping from lab alias to real device ID and must never be committed.

### `devices.json`

```json
{
  "adb_server": "tcp:<adb-host>:5037",
  "wifi_network": "<saved Wi-Fi name>",
  "teams": {
    "apple-team-1": {"id": "<team id>", "bundle": "ch.trancee.lab.host"},
    "apple-team-2": {"id": "<team id>", "bundle": "ch.trancee.lab.host.b"}
  },
  "devices": {
    "pixel6": {"platform": "android", "serial": "<serial>"},
    "ip15": {"platform": "ios", "udid": "<udid>", "team": "apple-team-1", "tool": "devicectl"},
    "se2016": {"platform": "ios", "udid": "<udid>", "team": "apple-team-2", "tool": "imd"}
  }
}
```

- `adb_server` is optional; when set, `lab.py` exports it as `ADB_SERVER_SOCKET`.
- `wifi_network` is optional: the saved Wi-Fi network an Android phone rejoins when its clock is off; see [Clock check](#clock-check).
- `tool` is `devicectl` for iOS 17 and later, `imd` (libimobiledevice) for iOS 15 and 16. Free personal teams can't share an App ID, so the second team signs `ch.trancee.lab.host.b`. The Swift lab app (see `swift-task-collection`) signs `<bundle>.swift` and its grant runner `<bundle>.swift.grant`: two more App IDs per team, of the 10 a free team may register in 7 days.
- `"grant_attach": true` marks an iPhone whose UI-test runner can't launch the app; `lab.py grant` launches it and the runner attaches.

### `pseudonym.key`

32 random bytes that key the Bluetooth address pseudonyms in evidence. Create it once and keep it, so pseudonyms stay comparable across records:

```sh
python3 -c "import os, sys; sys.stdout.buffer.write(os.urandom(32))" > ~/.config/meshlink-lab/pseudonym.key
chmod 600 ~/.config/meshlink-lab/pseudonym.key
```

## Commands

| Command | Does |
|---|---|
| `python3 tools/lab/lab.py run --scenario direct-message --devices pixel6,ip15 --profile unsecured` | Builds both lab apps, installs them, launches each with its launch arguments, waits for both `done` records, pulls the results into `build/lab/<run>/` with `run.json` (commit, the full command line as method, the Xcode version when an iPhone takes part, devices with model and OS, launch arguments with the mesh key hidden) and prints the summary. Exit 0 on pass, 2 on fail, 1 if it can't run. |
| `python3 tools/lab/lab.py run --scenario crypto-bench --devices p10lite,se2016 --duration 900` | Runs the crypto bench on each phone on its own; see [Scenarios](#scenarios). |
| `python3 tools/lab/lab.py run --scenario link-coc --devices pixel6,ip15 --profile classical --hci-snoop` | Runs one of the seven link scenarios on two phones; see [Link scenarios](#link-scenarios). |
| `python3 tools/lab/lab.py run --scenario mesh-line-unicast --devices pixel6,ip15,nothing2,ip12mini` | Records every phone's NodeId, then forces the phones into a line in `--devices` order; see [Mesh line scenarios](#mesh-line-scenarios). |
| `python3 tools/lab/lab.py evidence --run build/lab/<run> [--run build/lab/<run> …] [--name <name>]` | Writes `docs/evidence/<date>-<name>/README.md` with every T9 field: per run and phone the role, result, connect time, send to `Sent`, send to `Read` and link to received (each on the phone's own clock), and each phone's NodeId across relaunches. A `crypto-bench` run adds a table of median / p95 µs per phone beside the prior SE 2016 median, and each phone's vector result. A link scenario adds each phone's link details, such as the bearer, throughput, rekey times, credit counts or phase buckets. A mesh line adds each phone's position and traffic, the relink times in `mesh-line-churn` and `mesh-line-store`, and the unicast latency per hop count (count, median and p95 over every phone). A fleet adds each phone's position, messages sent, delivered and received, its crashes and ANRs, the diagnostic codes it saw and its most links at once. Copies the raw files to `raw/<run>/`, gzipped above 64 KiB, with Bluetooth addresses pseudonymized. Several runs need `--name`. |
| `python3 tools/lab/lab.py grant --devices ip15 [--app swift]` | Runs the UI-test runner that accepts the iOS Bluetooth alert by exact button label; `--app swift` grants the Swift lab app, which asks for Bluetooth on its own. |
| `python3 tools/lab/lab.py stop --devices pixel6,ip15` | Stops the lab app; on an iPhone both the Kotlin and the Swift lab app. |
| `python3 tools/lab/lab.py clock --devices pixel6,se2016 [--no-repair]` | Checks each phone's clock against the host's and repairs an Android phone's; see [Clock check](#clock-check). Exit 0 when every clock is in time, 1 otherwise. |
| `python3 -m unittest discover -s tools/lab/tests` | The lab tools' unit tests; CI runs them in the docs job. |

`grant` needs the iPhone unlocked with Settings > Developer > Enable UI Automation on. It prints the grant steps and, on failure, xcodebuild's `Testing failed:` summary. A tapped "Don't Allow" survives reinstalling; uninstall the app (`xcrun devicectl device uninstall app --device <udid> <bundle>`) to see the alert again. A free developer profile allows three apps per phone (install error `0xE8008021`), so `grant` uninstalls both lab apps' runners before and after it runs: the permission stays with the app, and a phone keeps room for both lab apps and the runner a cue installs.

`run` options: `--roles central,peripheral` restricts each phone's link role in order (default `any`), `--duration` sets the seconds each phone runs (5–7200; the default depends on the scenario, see [Link scenarios](#link-scenarios), and is 60 for the others), `--bearer gatt` turns the L2CAP CoC upgrade off in a link scenario, `--run-id` names the run, `--attended` says a person is at the phones to follow printed cues, and `--no-build` reinstalls the apps already built in this worktree, and refuses if any of them was built at another commit than the worktree's. `run` also refuses a run ID that a phone already holds results for, so every attempt needs a new `--run-id`. `--gated`, `--mismatched-keys` and `--hci-snoop` are under [Mesh keys](#mesh-keys) and [HCI trace](#hci-trace).

### Clock check

Discovery accepts a peer's mesh tag only for its own 300 s epoch and the one on either side, so a phone whose wall clock is more than a few minutes off hears the other phones' adverts but never links. `run` therefore checks every phone's clock before it installs, and `clock` does it on its own, for onboarding a phone. A clock passes within 60 s of the host's.

An Android phone that fails is repaired unless `--no-repair` is given: `lab.py` turns Wi-Fi on, and if the phone still has no IPv4 address on `wlan0` it opens Wi-Fi settings and taps the saved network named `wifi_network`. Then it turns automatic time off and on, which makes the phone fetch network time, and checks again for up to 30 s. A phone still off fails the check with its offset and what is left to fix. An Android phone off Wi-Fi gets no network time, and its clock can be far off: one lab phone was 42 days behind. Android can't turn off the Wi-Fi framework service: `DISABLED_BY_WIFI_MANAGER` in `dumpsys wifi` only means someone or something disconnected the saved network, and rejoining it clears it.

`lab.py` reads an iPhone's clock only through libimobiledevice (`tool` `imd`). `devicectl` exposes no device clock, so those iPhones are not checked.

### Profiles

| `--profile` | Status |
|---|---|
| `unsecured` | `SecurityProfile.Unsecured`: clear link records. |
| `classical` | `SecurityProfile.Classical`: `XX` link handshake, sealed records. |
| `post-quantum` | `SecurityProfile.PostQuantum`: `XXhfs` link handshake with X-Wing, sealed records. |

### Mesh keys

A secured profile can gate the mesh with a mesh key. `lab.py` draws each key from `os.urandom` for the run only and never writes it down: `run.json` shows `meshkey=<hidden>`.

| Option | Phones get | A phone passes when |
|---|---|---|
| none | no mesh key | the scenario passes |
| `--gated` | one random key, the same on both | the scenario passes |
| `--mismatched-keys` | a different random key each | it reports `done` and never linked |

Both options need `classical` or `post-quantum`.

### HCI trace

`--hci-snoop` proves that a secured run sends no message body in clear. After the run, `lab.py` pulls each Android phone's bugreport, searches every `btsnoop_hci.log*` in it for `direct-message run=<run>`, records the counts in `run.json` under `hci_snoop` and deletes the bugreport. The run fails if a phone has no trace, if the bugreport's system properties don't show `persist.bluetooth.btsnooplogmode` as `full` (a filtered trace cuts payloads and would hide the body anyway), if a secured trace holds the body, or if an `unsecured` trace lacks it: the `unsecured` run is the positive control that shows the search finds the body. iPhones have no HCI trace, so an iPhone-only run can't use it.

`link-phy` and `link-coc` use `--hci-snoop` too. There `lab.py` reads the packets of every `btsnoop_hci.log*` whose timestamps fall between the launch and the end of the run, with 60 s on either side (`link_trace.py`). AOSP stamps the log in UTC, Qualcomm's stack (Nothing Phone (2)) in the phone's local time. Taking the bugreport makes the stack write records, so `lab.py` picks the clock (UTC or the offset of the phone's `date +%z`) that puts the newest record of `btsnoop_hci.log` within 120 s before the bugreport finished, and reads the older logs on the same clock. The trace fails if neither clock fits or both do. `link-phy` checks the Android phone that linked as central, and fails if none did:

- From API 29 it must send LE Set PHY asking for LE 2M both ways. Below API 29 it must send no PHY command at all.
- On API 29 to 36, every LE Extended Create Connection must initiate on LE 1M and LE 2M. A controller that uses the legacy LE Create Connection has no PHY field to check.

Android 8 keeps no `btsnoop_hci.log` in its bugreport. There `lab.py` decodes the bugreport's `BTSNOOP_LOG_SUMMARY` instead: the btsnooz ring buffer, which logs every HCI command whatever the snoop setting, cuts ACL packets to 14 bytes and keeps only the most recent records. The trace fails if the buffer starts after the trace window does, so a busy run that overflows it can't pass unseen.

`link-coc` counts the L2CAP credit-based connection requests in either direction against the links the phone opened: exactly one per link when the run expects CoC, none when it expects GATT.

Before the run, on each Android phone from Android 9: Settings > System > Developer options > Enable Bluetooth HCI snoop log > Enabled, then turn Bluetooth off and on. A non-root shell can't set it, and on Android 16 and later it can't read it either. `run` stops early only when the shell reads a mode other than `full`; the bugreport decides otherwise. A bugreport takes minutes.

### Automated actions

A scenario that interrupts a phone mid-run, such as `link-coc-interrupt`, has `lab.py` do it, so the run needs nobody at the phones. Each action prints `automated: <what>` when it starts and `done: <what>` when it succeeds, and writes its output to `build/lab/<run>/cue-<alias>-<action>.log`.

| Action | Android (adb shell) | iPhone (UI-test runner, `LabCueTests`) |
|---|---|---|
| Bluetooth off / on | `cmd bluetooth_manager disable` / `enable` | Switches Bluetooth in Settings, reopens Settings to check the switch held, then brings the lab app back. Control Center's button keeps the radio on for apps. Starts 20 s early; on never starts early. |
| Background | `input keyevent KEYCODE_HOME` | Presses Home. Starts 5 s early. |
| Foreground | `monkey -p ch.trancee.lab.host -c android.intent.category.LAUNCHER 1` | Activates the lab app. Starts 5 s early. |

An iPhone action needs the same unlocked phone and Enable UI Automation as `grant`, and the runner that `run` built. When an action fails, `lab.py` prints `HUMAN NEEDED: <what> now` with a terminal bell: do it by hand at once, because the run's checks expect it on time. An older Android without `cmd bluetooth_manager` lands there too.

A scenario whose cues only a person can follow, such as moving the phones apart in `link-proximity`, needs `--attended`; without it `run` refuses before building.

### Platform log

Every scenario turns `diagnostics.platformLog` on, so each phone also writes its diagnostic events to the platform log: on Android under the tag `MeshLink` (`adb logcat -s MeshLink`), on iOS to the subsystem `ch.trancee.meshlink`, category `diagnostics` (Console, or `log stream --predicate 'subsystem == "ch.trancee.meshlink"'` on a Mac with the phone attached). `lab.py` doesn't collect it: read it when a phone fails without results, for example to see whether its links opened and closed. The log holds peer references, never NodeIds, but capture it into `build/` only; logcat also carries Bluetooth addresses.

## Scenarios

`direct-message` needs two phones. Both start in the `--profile` on the mesh `lab-<run>`, wait for their first peer, send it one message whose payload carries its own SHA-256 and asks for a read receipt, and listen for the peer's message until the duration ends, marking it read. `diagnostics.debug` is on, and every diagnostic event lands in a `diagnostic` record, so a phone that never links shows its scan windows and connect attempts. A phone passes when its message reached `Read` (the peer's read receipt came back), it received exactly one intact message and, with `--roles`, it linked in the requested role.

`crypto-bench` takes one or more phones, which run alone: no `--roles`, `--profile` or mesh key. Each phone runs every spec vector file (a `vectors` record), then times 15 primitives (`bench` records) and both sides of the `XX`, `XXpsk3`, `XXhfs` and `XXhfs+psk3` handshakes, each side with its certificate sign and verify and `split` (`handshake` records): 30 warm-up and 300 timed runs on the monotonic clock, nearest-rank median and p95 in ns. A phone fails on a vector mismatch, a failed handshake, an `XXhfs` side over 50 ms median or p95 (bar C1) or a ChaCha20-Poly1305 seal of 244 B or 2 KB over 0.5 ms median (bar C3). It stops before the first step that starts after `--duration` and fails; old phones need several minutes, so pass `--duration 900`.

## Link scenarios

The `link-*` scenarios prove the link layer on two phones (ticket 33); `inbox-full` runs the same way and proves a full inbox's refusal and retry (ticket 138), `link-fragment-break` proves credit waits, a link broken mid-message and a broadcast expiring unwritten (ticket 140), and `swift-task-collection` proves the Swift overlay's message stream under SwiftUI `.task` cancellation (ticket 139). Each phone waits for its first peer and runs the scenario. It checks the pass rule 15 s before `--duration` ends (but not before half of it) and keeps its node running until the end, so the peer, launched a moment later, never counts this phone's stop as a close. When both phones link at once, the spec keeps one link and closes the other as `DuplicateLink`; the scenarios count that collapse neither as an open nor as a close. `diagnostics.debug` is on, and each link event (`LinkOpened`, `LinkClosed`, `BearerSwitched`, `BusyReply`, `BearerFallback`) lands in a `diagnostic` record.

| Scenario | Default s | What it does | A phone passes when |
|---|---|---|---|
| `link-rotation` | 1500 | Holds one link while the advertisement rotates. | It rotated at least three times, listed one peer, and the link never closed. In a gated mesh it also announced and learned a resolving key; in an open mesh none moved. |
| `link-fragments` | 240 | Sends one message each of 244, 4,096, 16,384, 65,536 and 131,072 B each way. With `--bearer any` it first waits up to 30 s for CoC. | Every message arrived once, intact, and was delivered. |
| `link-rekey` | 4200 | Holds one link past the 3,600 s rekey interval with a 1,024 B message each way every 30 s, until 60 s before the end. | It both sent and received a `REKEY`, the link never closed, and every message was delivered. |
| `link-coc` | 180 | Expects CoC when both phones open CoC channels (Android API 29 or later, or an iPhone), else GATT. With CoC the central drops the channel once, so the link closes, opens again and switches again. | With CoC: two links opened, one closed, one switch per link, and the link ends on L2CAP CoC. With GATT: no switch, no close, and the link stays on GATT. |
| `link-phy` | 120 | Holds one link with a message each way and records the PHY, bearer and MTU the platform reports. | Its message was delivered and it received the peer's. The PHY itself is checked in the HCI trace (`--hci-snoop`). |
| `link-credit` | 180 | Runs on GATT only. The peripheral sends 20 messages of 8,192 B, which reach the central as notifications. | On each side the credited notifications stayed within the credits granted, every message was delivered, and the link never closed. |
| `link-proximity` | 320 | Samples the peer's proximity every 2 s. A person must move the phones, so `lab.py` refuses it without `--attended`; it prints when to hold the phones 0.3 m, 2 m and 8 m apart, 90 s each, and warns 10 s before each move. After 270 s the second phone stops its node. | The median RSSI in the last 30 s of each phase is at least 5 dB below the phase before; the most common bucket of each phase is recorded, not checked (ADR 0007 amendment "proximity on phones"). The first phone must also drop the peer from its peers within 30 s of the stop. |
| `link-stop` | 1200 | Both phones load the link with 4,096 B messages, the first one every second. The second phone writes a burst of 8, waits 500 ms, calls `stop()`, then `start()`, 20 times; every fourth `stop()` call (cycles 0, 4, 8, 12, 16) it cancels after 50 ms. After its cycles it sends every second too, until the check. Run it with `--bearer gatt` and the default bearer, both roles, and with an Android 8 central against an iPhone peripheral in both orders (ticket 136). | Each cycle of the second phone reaches `Stopped` within 10 s (the 5 s `CLOSE` write grace plus the radio's teardown), even when cancelled, is `Running` again after `start()`, and lists the peer as direct again within 60 s; all 20 cycles run. The first phone must list the peer as direct at the check. Messages caught by a stop may be lost, so delivery is not checked. |
| `link-coc-interrupt` | 900 | Needs L2CAP CoC on both phones (an iPhone or Android 10+); `lab.py` refuses `--bearer gatt`. The second phone interrupts the CoC upgrade 6 times. Each cycle waits until the link is on CoC and no `LinkOpened` came for 11 s, longer than the diagnostics' 10 s coalescing window. It then arms a fresh link and interrupts it at its `LinkOpened`, before the upgrade's channel is claimed. As central the second phone alternates dropping the link and stopping its node, starting with a drop; as peripheral it only stops, since an iOS peripheral can't end a central's connection. No cycle starts after 600 s. `lab.py` then does the rest itself: Bluetooth off on the second phone at 660 s and on again at 690 s, the first phone's lab app to the background at 720 s and back at 780 s (see [Automated actions](#automated-actions)). Both phones record their radio's channels every 2 s. Run it on an iPhone pair and an iPhone with a Pixel 6 or Nothing Phone (2), both orders, both roles, under `classical` and `post-quantum` (ticket 137). | For each of the second phone's cycles: the link was on CoC before it and a fresh `LinkOpened` came within 60 s; a drop left no channel open within 2 s, or a stop reached `Stopped` within 10 s holding no channel and no PSM; and the peer was direct on CoC again within 60 s. All 6 cycles must run. From 670 s until 690 s the second phone holds no channel and no PSM. At the check each phone lists the peer as direct and holds exactly one channel, and one PSM unless it runs central only. |
| `inbox-full` | 1200 | The second phone receives and takes messages from its inbox only in drains. The first phone sends one warm-up message, which the second drains: in `classical` and `post-quantum` the reply to a conversation's first message goes back only once the app takes it, and later messages wait `Queued` until then. The first phone then fills the second's inbox 4 times: 64 messages of 4,096 B, the 256 KiB per-sender bound, and once they left, one more, so the message that arrives last is refused (`ML7003 InboxFull`). Fills 0 and 2 are drained at the first refusal. Fills 1 and 3 are drained at the repeat refusal that the diagnostics' 10 s coalescing window reports for a refused retry, or 20 s after the first refusal without one, and never before that window closed, so their probe is refused again and delivered between retries. The first phone waits 12 s between fills, so each fill's first refusal is reported at once. `Sent` only means the first copy was written: on a slow link the probe's first copy can reach the second phone after its first retries are due, so the rules judge each drain from the second phone's refusals, not from the time since the probe. Run it on a pair in both roles under `classical` and `post-quantum` (ticket 138). | The first phone: the warm-up and all 65 messages of each fill end `Delivered`, each fill within 90 s of its probe, past the 75 s retry; all 4 fills run. The second phone: it saw a refusal before each drain; it drained fills 1 and 3 at least 10 s after their first refusal; each drain took 65 messages; and every message arrived exactly once, intact. |
| `link-fragment-break` | 420 | The second phone receives and withholds its GATT credit grants (`LinkLab.withholdCredits`); the first sends. The message lifetime is 120 s. On a CoC run both phones delay their bearer switch 5 s (`LinkLab.delayBearerSwitch`) and the second withholds from its start, so 8 of the first phone's 10 one-record wake messages of 100 B fit the credit window and the rest wait for credit until the switch wakes them; the second releases once all 10 arrived or after 30 s. A `post-quantum` session's first message takes about 8 records, so there the first phone spends the channel's fresh window too and the last one or two wake messages arrive only after the release. The first phone then sends one 32,768 B message, and the central, either phone, drops the link once 8,192 B of it moved. Once the message arrived the second phone withholds again; 2 s after its `Delivered` the first phone (on a CoC run once the link is back on CoC, up to 30 s) queues 12 fillers of 100 B, which fill the credit window, then broadcast B1, and broadcast B2 once B1 ended. The second phone releases 175 s after the message arrived, past B1's expiry plus 30 s of clock skew. Run it on a pair in both roles under `classical` and `post-quantum`, on GATT and CoC (ticket 140). | The first phone: on a CoC run at least one credit wait ended at the bearer switch; the link broke while the large message was on its way; it ended `Delivered`, and the new link carried at most 49,152 B (1.5 × its size) by then; B1 ended `Expired` and never reached `Sent`. The second phone: on a CoC run it counted more credited records than the 8-record window while withholding (`wake_records`, from `LinkCounts.creditedRecords`), which only the switch's fresh window allows; a link closed before the large message arrived; every wake message and the large message arrived exactly once, intact; B1 never arrived and B2 arrived once. |
| `swift-task-collection` | 300 | The second phone must be an iPhone and runs the Swift lab app (`labapp/ios/SwiftHost`), which links the `swift/` package instead of the Kotlin lab app; `lab.py` builds, installs and stops it, and `grant --app swift` grants it Bluetooth once. That app collects `receivedMessages` in the `.task` of a view it shows for 0.5–3 s and dismisses for 0.1–1 s, over and over, until 15 s before the end (but not before half of it), so SwiftUI cancels the collecting task while messages arrive. The first phone, in either role, runs the Kotlin lab app and sends 40 bursts of 3 messages of 1,024 B, one burst every 3 s. The Swift app takes either role; `lab.py` refuses a second role other than `any`. Run it with an Android and an iPhone sender, each as central and as peripheral, under `classical` and `post-quantum` (ticket 139). | The first phone: it sent all 120 messages before the check, and each ended `Delivered`. The second phone: all 120 messages arrived exactly once and intact, no stream ended while its task still ran, and at least 20 dismissals fell while messages arrived. The run: every message the first phone saw `Delivered` or `Read` reached the Swift app; `lab.py` names the ones that did not. |

## Mesh line scenarios

The four `mesh-line-*` scenarios prove multi-hop routing on 2 to 8 phones (ticket 43; `mesh-line-store` ticket 62). `lab.py` first runs a `whoami` step: each phone starts alone for up to 60 s and records its full NodeId into `build/lab/<run>-whoami/`. Then every phone gets the line, the NodeIds in `--devices` order, and its position in it. A phone keeps links only to its neighbors in the line, so a message between the ends takes `phones - 1` hops. All phones join the open mesh `lab-<run>`; `--roles`, mesh keys and `--bearer` don't apply. Each phone must link to its neighbors within 180 s of its launch and then starts sending, checks the pass rule 15 s before `--duration` ends and keeps relaying until the end. `diagnostics.debug` is on, and every diagnostic event lands in a `diagnostic` record, Debug ones included, so a slow line shows its scan windows, routes and refusals beside its links. Every message is a numbered 256 B payload.

| Scenario | Default s | What it does | A phone passes when |
|---|---|---|---|
| `mesh-line-unicast` | 600 | Every phone sends 5 messages to every other phone, one every 2 s, round by round over the other phones. | Every message it sent was delivered, and it received the 5 messages of every other phone. |
| `mesh-line-broadcast` | 600 | Each end sends 10 broadcasts, 2 s apart; the middle phones only relay. | It received the 10 broadcasts of each end but itself. |
| `mesh-line-churn` | 900 | The ends send each other a message every 30 s from 180 s until 180 s before the end. At a third and two thirds of the run the phone before the last drops its link to the last phone without a `CLOSE`, as if the radio lost it. That phone must be Android: an iOS peripheral can't end a central's connection. | The ends delivered and received every message. The dropping phone saw the link leave its peers within 30 s and come back within 120 s, both times. |
| `mesh-line-store` | 900 | 4 to 8 phones. The ends send each other a message every 30 s from 180 s until 180 s before the end. At 300 s the relay at position 1, next to the first end, stops its node for 120 s and then starts it again. While it is down, the first end's outbox keeps its own messages, and the relay after the gap holds the other end's, because it has no route left (spec routing.md "Holding"). Any platform can stop. | The ends delivered and received every message exactly once. The stopped relay was `Running` again after its restart and linked to both neighbors within 120 s. |

In every scenario a phone also fails if it listed a phone other than its neighbors as a direct peer, kept a refused link up longer than 10 s after it came up, or received a message twice, damaged, or from a sender or with a number it didn't expect. The 180 s to link up covers the refusals: on 8 phones in one room each phone first connects to and refuses its non-neighbors, one at a time, about 5 s each (ticket 62). Phones in reach of each other that aren't neighbors still connect; each records a `refusal` per phone it refused right after the hello, and the evidence lists them as `refused=<position>:<count>/<slowest>ms`.

### Fleet scenario

`fleet-smoke` runs 2 to 64 phones, every lab phone at once, in one open mesh with no link restriction, as an app would (ticket 135, for ticket 63). Like a mesh line it starts with the `whoami` step and gives every phone all NodeIds and its position; `--roles`, mesh keys and `--bearer` don't apply. Run it with `--profile classical`. Each phone gets 180 s to link, sends until 300 s before `--duration` ends and then only relays; the default 1,080 s gives 600 s of traffic. Every message is a numbered 1,024 B payload.

| Scenario | Default s | What it does | A phone passes when |
|---|---|---|---|
| `fleet-smoke` | 1080 | Every phone sends a unicast every 10 s, round-robin over the other phones in `--devices` order (60 in 600 s), and a broadcast every 120 s (5 in 600 s). Every 30 s it records a `node_sample` with its direct and routed peers, links, queues and frames, and a `link_sample` per link. | Every unicast it sent was delivered, it received every unicast and broadcast meant for it exactly once and intact, and nothing else; and on Android, the lab app neither crashed nor stopped responding. |

After the run `lab.py` reads each Android phone's `dumpsys dropbox` entries `data_app_crash` and `data_app_anr` of the lab app since its launch, appends them as an `app_failures` record to the phone's results and fails the phone on one. An iPhone that crashes writes no `done` record, so it fails as `incomplete`. A shorter `--duration` keeps the same rates, for example 600 s gives 12 unicasts and one broadcast per phone.

## Launch arguments and results

The lab apps read `key=value` launch arguments: `scenario`, `role`, `peer`, `mesh`, `profile`, `meshkey` (64 lowercase hex digits, secured profiles only), `run` and `duration`, and in a link scenario `bearer` (`any` or `gatt`), `expect` (`coc` or `gatt`, `link-coc` only) and `leaves` (`1` on the phone that stops in `link-proximity` and `link-stop`, interrupts in `link-coc-interrupt`, or receives in `inbox-full` and `link-fragment-break`), and in a mesh line or a fleet `line` (the NodeIds in line or `--devices` order, joined by `-`) and `position` (this phone's index in it, from 0); `crypto-bench` takes only `scenario`, `run` and `duration`. On Android they arrive as one comma-separated `args` string extra; on iOS as process arguments. Each run appends JSON Lines to `results/<run>.jsonl` in the app container (`files/` on Android, `Documents/` on iOS). Every record starts with `t_ms`, milliseconds since the run started on the monotonic clock, and `event`: `start`, `state`, `link`, `send`, `status`, `received`, `vectors`, `bench`, `handshake`, `error` and finally `done`, whose `result` is `pass` or `fail`. Link scenarios add `diagnostic`, `peers`, `bearer`, `busy`, `counts`, `rekey`, `phy`, `credits`, `proximity`, `phases`, `peer_left`, `drop_channel`, `load`, `stop_cycle` (`cycle`, `cancelled`, `stop_ms`, `running`, `relinked_after_ms`), `channels` and `channels_check` (`open` channels, `published` PSMs) and `interrupt_cycle` (`cycle`, `interruption`, `settled`, `open_at_interrupt`, `cleared_ms`, `left_open`, `left_published`, `relinked_after_ms`), `warm_up` (`status`), `fill_cycle` (`cycle`, `early`, `delivered`, `slowest_ms`), `refusal` (`bound`, `count`), `drain_cycle` (`cycle`, `early`, `refusals`, `waited_ms`, `taken`, `drain_ms`), `wake_sent` (`switch_wakes`), `wake_received` (`taken`), `break` (`moved`, `dropped`), `break_sent` (`status`), `break_received` (`broke_first`), `fillers` (`bearer`), `filler_rejected` (`seq`, `reason`), `broadcast` (`seq`, `result`), `released` and `fragment_break` (the sender's `switch_wakes`, `broke`, `resent_bytes` and `first_broadcast` statuses, or the receiver's `wake_taken`, `broke_first`, `first_broadcasts` and `second_broadcasts`) records. The Swift lab app writes the same format with its fields sorted by name: `start` carries `app` `swift`, `received` also carries the task `cycle` and whether the take was `cancelled`, and it adds `dismiss` (`cycle`), `task_end` (`cycle`, `taken`, `cancelled`) and `task_check` (`dismissals` while messages arrived, `cancelled_takes`) records. `whoami` adds a `whoami` record with the full `node_id`; mesh lines add `diagnostic`, `line` (position, NodeId and whether the neighbors linked), `peers` (the direct positions and the number of routed peers), `refusal` (a refused position, how often and the slowest close), `link_sample` (every 5 s, per neighbor position: the record bytes sent and received on the link and its GATT credits granted and credited records received), `node_sample` (every 5 s: outgoing and held messages, frames sent and relayed), `broadcast` and `drop` records, and their `send`, `status` and `received` records carry the positions and hop count. A fleet adds `fleet` (position, NodeId and the number of phones), `node_sample` (every 30 s, with `direct`, `routed` and `links` too), `link_sample` (every 30 s, per linked position), `fleet_links` (the most links at once) and the host's `app_failures` (`crashes`, `anrs`) records. Scenario records also carry `role`, the role the phone linked in.

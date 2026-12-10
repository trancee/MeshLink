# A node keeps dialing after its first kept central link

Status: done
Type: AFK

## Behavior

Found in ticket 62 (`mesh-line-unicast` on the 8-phone line `p10lite,ip15,xcover4,se2016,pixel6,ipx,nothing2,ip12mini`, runs `l62-unicast-1` and `l62-unicast-dbg-1`). The line split into parts that never linked: `se2016`–`pixel6` stayed unlinked for all 600 s in both runs, and `ip15`–`xcover4` in the first.

Temporary `[DEBUG-lu]` logs in `Links.connectTo` showed `pixel6` dial `ipx`, keep the link as central at 9 s, and never consider another candidate. `se2016` did the same after linking to `xcover4`.

Root cause: `Links.open` ends a dial only when `dialing === connection.link.peer`. `GattCentralLink` and `AppleCentralLink` wrap the remote device in a new `AndroidPeer` or `ApplePeer`, equal to the dialed handle but not the same object, so `dialing` stayed set until the link closed and every later `connectTo` returned at once. `VirtualAir` handed the link the dialed handle itself, so no test saw it.

Fix: compare handles with `==`. `VirtualPeer` is equal by address and gives each sighting and link end its own copy, as the platforms do.

## Acceptance criteria

- [x] Gherkin `discovery.feature` "Four nodes in the same mesh all list each other as direct peers": red without the `Links` fix (a node listed 1 of 3 peers), green with it.
- [x] With the realistic `VirtualPeer`, 58 `meshlink-testing` host tests failed without the `Links` fix (e.g. `DensityTest` full mesh of six `[1, 2, …]` links instead of 5 each); all pass with it.
- [x] Device: at the fixed commit `427edf66`, run `l62-unicast-fix-1` links `se2016`–`pixel6`, and the segment `se2016`…`ip12mini` delivers every message. The run still fails because `xcover4` saw no peer for all 600 s: its first scan failed with code 2 (`app registration failed`) and discovery never restarted. That is ticket 123. The full 8-phone pass belongs to ticket 62.

## Proof commands

- `./gradlew :meshlink-testing:testAndroidHostTest --tests '*DiscoveryFeatureTest*'`
- `python3 tools/lab/lab.py run --scenario mesh-line-unicast --devices p10lite,ip15,xcover4,se2016,pixel6,ipx,nothing2,ip12mini --profile classical`

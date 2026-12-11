# An idle link finds out that its peer lost it

Status: needs-triage
Type: HITL

## Behavior

Found in ticket 62, run `l62-unicast-253-4`: the Nothing Phone (2) kept a link open and silent from 166 s to the end of the 600 s run after the iPhone X had forgotten it. D-83 closes the case where the responder never kept the link: the initiator now waits for the responder's first record. It does not cover a link both ends opened that one end later loses without the other hearing a disconnect. An end with nothing to send makes no GATT request, so the D-81 answer timeout never fires, and the link holds a link slot and its messages until the app stops.

Option B from the D-83 decision: a `PING`/`PONG` keepalive on a link idle for some interval, closing it when the answer doesn't come. It costs a frame type, airtime on every idle link and a wait of one interval. Decide only on device evidence that such losses happen after D-83 and the single redial (PR #254).

## Acceptance criteria

- [ ] Evidence from the ticket 62 and 63 runs: count of open links that stay silent while the peer doesn't list the node, after D-83.
- [ ] Owner decision: keepalive, another mechanism, or none, with the interval and cost measured if a keepalive.

## Proof commands

- `python3 tools/lab/lab.py run --scenario mesh-line-unicast --devices p10lite,ip15,xcover4,se2016,pixel6,ipx,nothing2,ip12mini --profile classical`

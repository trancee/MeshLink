"""Lab run plans: the scenarios, their launch arguments per phone, and the command line that reproduces a run."""

import os
import re

from lab_config import KEY_BYTES, LabError

PAIRED = "direct-message"
BENCH = "crypto-bench"
LINK_ROTATION = "link-rotation"
LINK_FRAGMENTS = "link-fragments"
LINK_REKEY = "link-rekey"
LINK_COC = "link-coc"
LINK_PHY = "link-phy"
LINK_CREDIT = "link-credit"
LINK_PROXIMITY = "link-proximity"
LINK_STOP = "link-stop"
LINK_COC_INTERRUPT = "link-coc-interrupt"
INBOX_FULL = "inbox-full"
LINK_FRAGMENT_BREAK = "link-fragment-break"
# The second phone, an iPhone, runs the Swift lab app (`labapp/ios/SwiftHost`, ticket 139).
SWIFT_TASK_COLLECTION = "swift-task-collection"
LINK_SCENARIOS = (LINK_ROTATION, LINK_FRAGMENTS, LINK_REKEY, LINK_COC, LINK_PHY, LINK_CREDIT, LINK_PROXIMITY,
                  LINK_STOP, LINK_COC_INTERRUPT, INBOX_FULL, LINK_FRAGMENT_BREAK, SWIFT_TASK_COLLECTION)
# The scenarios whose second phone gets `leaves=1`.
LEAVING = (LINK_PROXIMITY, LINK_STOP, LINK_COC_INTERRUPT, INBOX_FULL, LINK_FRAGMENT_BREAK)
WHOAMI = "whoami"
MESH_LINE_UNICAST = "mesh-line-unicast"
MESH_LINE_BROADCAST = "mesh-line-broadcast"
MESH_LINE_CHURN = "mesh-line-churn"
MESH_LINE_STORE = "mesh-line-store"
MESH_LINES = (MESH_LINE_UNICAST, MESH_LINE_BROADCAST, MESH_LINE_CHURN, MESH_LINE_STORE)
FLEET_SMOKE = "fleet-smoke"
# The scenarios whose phones each get every phone's NodeId from a `whoami` step.
NODE_LISTS = (*MESH_LINES, FLEET_SMOKE)
SCENARIOS = (PAIRED, BENCH, *LINK_SCENARIOS, WHOAMI, *NODE_LISTS)
# Seconds each phone runs unless --duration says otherwise (ticket 33 for the link scenarios).
DEFAULT_DURATIONS_S = {
    PAIRED: 60,
    BENCH: 60,
    LINK_ROTATION: 1500,
    LINK_FRAGMENTS: 240,
    LINK_REKEY: 4200,
    LINK_COC: 180,
    LINK_PHY: 120,
    LINK_CREDIT: 180,
    LINK_PROXIMITY: 320,
    # 20 stop cycles of at most 10 s stop plus 60 s relink each fit with room to spare.
    LINK_STOP: 1200,
    # 6 interrupt cycles until 600 s, then the owner's cues until 780 s (CocInterruptRules in the lab app).
    LINK_COC_INTERRUPT: 900,
    # 4 fills of 256 KiB, each up to 3 min on a slow GATT link plus 90 s to settle (InboxRules in the lab app).
    INBOX_FULL: 1200,
    # Wake and break take about 1 min, the expired broadcast 175 s of withheld credits plus up to 60 s for B2
    # (BreakRules in the lab app).
    LINK_FRAGMENT_BREAK: 420,
    # 40 bursts every 3 s end at 117 s; the rest leaves the receipts time to settle (TaskCollection in the lab app).
    SWIFT_TASK_COLLECTION: 300,
    WHOAMI: 60,
    MESH_LINE_UNICAST: 600,
    MESH_LINE_BROADCAST: 600,
    MESH_LINE_CHURN: 900,
    MESH_LINE_STORE: 900,
    FLEET_SMOKE: 1_080,
}
# A mesh line (ticket 43) runs on 2-8 phones in the order given; each phone keeps links to its neighbors only.
LINE_PHONES = range(2, 9)
FLEET_PHONES = range(2, 65)
# A store line (ticket 62) needs a relay left after the gap the stopped relay at position 1 leaves.
STORE_PHONES = range(4, 9)
NODE_ID = re.compile(r"[0-9a-f]{64}")
# open: no mesh key; gated: one random key on both phones; mismatched: a different random key on each.
MESHES = ("open", "gated", "mismatched")
# Lab profile names (ADR 0007 decision 5). The apps fail fast on a profile their build lacks.
PROFILES = ("unsecured", "classical", "post-quantum")
ROLES = ("any", "central", "peripheral")
# any: GATT, then L2CAP CoC where both phones support it; gatt: the CoC upgrade off.
BEARERS = ("any", "gatt")
EXPECTED_BEARERS = ("coc", "gatt")
# MeshLink opens L2CAP CoC channels on Android from API 29 (spec "Bearer switch"); every lab iPhone can.
COC_API = 29
RUN_ID = re.compile(r"[A-Za-z0-9._-]{1,64}")
DURATION_S = range(5, 7201)
PROXIMITY_PHASES = (("0.3 m", 0), ("2 m", 90), ("8 m", 180))
PROXIMITY_END_S = 270
# When the owner acts in a `link-coc-interrupt` run; the lab app's CocInterruptRules holds the same times.
# `lab.py` performs these itself (ticket 137 decision 3): (seconds since launch, action, phone, what it does).
INTERRUPT_CUES = ((660, "bluetooth_off", "interrupter", "turn Bluetooth off on {interrupter}"),
                  (690, "bluetooth_on", "interrupter", "turn Bluetooth on again on {interrupter}"),
                  (720, "background", "other", "send the lab app on {other} to the background"),
                  (780, "foreground", "other", "bring the lab app on {other} to the foreground"))
# An iPhone's UI-test runner needs 4-6 s to start and about 20 s to switch Bluetooth in Settings (2026-12-29), so
# its actions start that much ahead. Bluetooth on never starts early: a channel back before 690 s fails the rule.
IOS_LEAD_S = {"bluetooth_off": 20, "background": 5, "foreground": 5}
CUE_WARNING_S = 10


def launch_args(scenario, role, peer, mesh, profile, run_id, duration_s, mesh_key=None, *, bearer="any",
                expect=None, leaves=False, line=None, position=None):
    """The `key=value` launch arguments the lab apps parse (`labapp/shared`, `LabArgs`)."""
    if scenario not in SCENARIOS:
        raise LabError(f"scenario must be one of {list(SCENARIOS)}, not {scenario}")
    if profile not in PROFILES:
        raise LabError(f"profile must be one of {list(PROFILES)}, not {profile}")
    if role not in ROLES:
        raise LabError(f"role must be one of {list(ROLES)}, not {role}")
    if bearer not in BEARERS:
        raise LabError(f"bearer must be one of {list(BEARERS)}, not {bearer}")
    if expect is not None and expect not in EXPECTED_BEARERS:
        raise LabError(f"expected bearer must be one of {list(EXPECTED_BEARERS)}, not {expect}")
    if not RUN_ID.fullmatch(run_id):
        raise LabError(f"run id must match {RUN_ID.pattern}, not {run_id}")
    if duration_s not in DURATION_S:
        raise LabError(f"duration must be {DURATION_S.start}-{DURATION_S.stop - 1} s, not {duration_s}")
    if mesh_key is not None and profile == "unsecured":
        raise LabError("a mesh key needs a secured profile (classical or post-quantum)")
    if (scenario in NODE_LISTS) != (line is not None):
        raise LabError(f"a line goes with {list(NODE_LISTS)} only")
    phones = phone_range(scenario)
    if line is not None and (len(line) not in phones or not all(NODE_ID.fullmatch(node) for node in line)
                             or len(set(line)) != len(line) or position not in range(len(line))):
        raise LabError(f"a line names {phones.start}-{phones.stop - 1} distinct NodeIds of 64 lowercase"
                       f" hex digits and this phone's position in it")
    return [
        f"scenario={scenario}",
        f"role={role}",
        f"peer={peer}",
        f"mesh={mesh}",
        f"profile={profile}",
        *([f"meshkey={mesh_key}"] if mesh_key is not None else []),
        f"run={run_id}",
        f"duration={duration_s}",
        *([f"bearer={bearer}"] if bearer != "any" else []),
        *([f"expect={expect}"] if expect is not None else []),
        *(["leaves=1"] if leaves else []),
        *([f"line={'-'.join(line)}", f"position={position}"] if line is not None else []),
    ]


def phone_range(scenario):
    """How many phones a `whoami` step, a mesh line or a fleet runs on: a fleet and its `whoami` step take up to 64."""
    return FLEET_PHONES if scenario in (WHOAMI, FLEET_SMOKE) else LINE_PHONES


def bench_args(run_id, duration_s):
    """The launch arguments of a `crypto-bench` run, which needs no peer, mesh or profile."""
    launch_args(BENCH, "any", "-", "-", "unsecured", run_id, duration_s)
    return [f"scenario={BENCH}", f"run={run_id}", f"duration={duration_s}"]


def hidden_keys(args):
    """`args` as text with every mesh key hidden, as run records keep them and commands echo them."""
    return [re.sub(r"meshkey=[^,\s]+", "meshkey=<hidden>", str(arg)) for arg in args]


def default_bearer(scenario):
    """The bearer a scenario runs on unless --bearer says otherwise: `link-credit` proves GATT flow control."""
    return "gatt" if scenario == LINK_CREDIT else "any"


def expected_bearer(apis):
    """The bearer a `link-coc` link must end on: `coc` if every phone opens CoC channels, else `gatt`.
    `apis` holds each phone's Android API level, `None` for an iPhone."""
    return "coc" if all(api is None or api >= COC_API for api in apis) else "gatt"


def plan(aliases, roles, scenario, profile, run_id, duration_s, mesh="open", random_bytes=os.urandom, *,
         bearer=None, expect=None, line=None):
    """Launch arguments per alias. A `crypto-bench` phone runs alone. In a paired run each phone's peer is
    the other phone and both share one mesh ID; `mesh` picks no key, one random key or two. In
    `link-proximity` the second phone leaves after the last phase, in `link-stop` it stops and restarts, in
    `link-coc-interrupt` it interrupts the CoC upgrade, in `inbox-full` it receives and drains only at
    refusals, in `link-fragment-break` it receives and withholds its credit grants; `link-coc` needs the
    `expect`ed bearer.
    A `whoami` phone records its NodeId alone; a mesh line or a fleet needs the phones' NodeIds in alias order
    (`line`)."""
    if mesh not in MESHES:
        raise LabError(f"mesh must be one of {list(MESHES)}, not {mesh}")
    if scenario == BENCH:
        if roles or mesh != "open" or profile != "unsecured" or bearer is not None:
            raise LabError(f"{BENCH} takes no --roles, mesh key, --profile or --bearer")
        if not aliases:
            raise LabError(f"{BENCH} needs at least one phone")
        return {alias: bench_args(run_id, duration_s) for alias in aliases}
    if scenario == WHOAMI or scenario in NODE_LISTS:
        return line_plan(aliases, roles, scenario, profile, run_id, duration_s, mesh, bearer, line)
    if bearer is not None and scenario not in LINK_SCENARIOS:
        raise LabError(f"--bearer needs a link scenario, not {scenario}")
    bearer = bearer or default_bearer(scenario)
    if scenario == LINK_CREDIT and bearer != "gatt":
        raise LabError(f"{LINK_CREDIT} proves GATT flow control; it runs on --bearer gatt only")
    if scenario == LINK_COC_INTERRUPT and bearer != "any":
        raise LabError(f"{LINK_COC_INTERRUPT} interrupts the L2CAP CoC upgrade; it can't run on --bearer gatt")
    if (scenario == LINK_COC) != (expect is not None):
        raise LabError(f"an expected bearer goes with {LINK_COC} only")
    if len(aliases) != 2:
        raise LabError(f"{scenario} needs exactly two phones, not {len(aliases)}")
    roles = roles or ["any"] * len(aliases)
    if len(roles) != len(aliases):
        raise LabError(f"--roles needs one role per phone, not {len(roles)} for {len(aliases)}")
    mesh_id = f"lab-{run_id}"[:64]
    shared = random_bytes(KEY_BYTES).hex() if mesh == "gated" else None
    keys = [random_bytes(KEY_BYTES).hex() if mesh == "mismatched" else shared for _ in aliases]
    return {
        alias: launch_args(scenario, role, aliases[1 - index], mesh_id, profile, run_id, duration_s, keys[index],
                           bearer=bearer, expect=expect, leaves=scenario in LEAVING and index == 1)
        for index, (alias, role) in enumerate(zip(aliases, roles))
    }


def line_plan(aliases, roles, scenario, profile, run_id, duration_s, mesh, bearer, line):
    """The launch arguments of a `whoami` step, a mesh line or a fleet: one open mesh, no roles, any bearer."""
    if roles or mesh != "open" or bearer is not None:
        raise LabError(f"{scenario} takes no --roles, mesh key or --bearer")
    phones = phone_range(scenario)
    if len(aliases) not in phones or len(set(aliases)) != len(aliases):
        raise LabError(f"{scenario} needs {phones.start}-{phones.stop - 1} distinct phones, not {aliases}")
    if scenario == MESH_LINE_STORE and len(aliases) not in STORE_PHONES:
        raise LabError(f"{scenario} needs {STORE_PHONES.start}-{STORE_PHONES.stop - 1} phones, not {aliases}")
    if scenario in NODE_LISTS and (line is None or len(line) != len(aliases)):
        raise LabError(f"{scenario} needs one NodeId per phone")
    mesh_id = f"lab-{run_id}"[:64]
    return {
        alias: launch_args(scenario, "any", "line", mesh_id, profile, run_id, duration_s,
                           line=line if scenario in NODE_LISTS else None,
                           position=index if scenario in NODE_LISTS else None)
        for index, alias in enumerate(aliases)
    }


def dropper_problem(scenario, platforms):
    """Why `mesh-line-churn` can't run on phones of these `platforms` in line order, or `None`: the phone
    before the last drops its link to the last, and an iOS peripheral can't end a central's connection."""
    if scenario == MESH_LINE_CHURN and len(platforms) >= 2 and platforms[-2] != "android":
        return f"{MESH_LINE_CHURN} needs an Android phone second to last in --devices; it drops the last link"
    return None


def coc_problem(scenario, apis):
    """Why `link-coc-interrupt` can't run on phones of these Android API levels (`None` for an iPhone), or
    `None`: both phones must open L2CAP CoC channels."""
    if scenario != LINK_COC_INTERRUPT or expected_bearer(apis) == "coc":
        return None
    return f"{LINK_COC_INTERRUPT} needs L2CAP CoC on both phones: Android API {COC_API} or later, or an iPhone"


def swift_receiver(scenario, devices):
    """`devices` with the second phone marked to run the Swift lab app in `swift-task-collection`."""
    if scenario != SWIFT_TASK_COLLECTION or len(devices) != 2:
        return devices
    return [devices[0], {**devices[1], "app": "swift"}]


def swift_problem(scenario, platforms, roles):
    """Why `swift-task-collection` can't run on phones of these `platforms` and `roles`, or `None`: the second
    phone runs the Swift lab app, an iOS app that takes either link role."""
    if scenario != SWIFT_TASK_COLLECTION:
        return None
    if len(platforms) != 2 or platforms[1] != "ios":
        return f"{scenario} needs an iPhone second in --devices; it runs the Swift lab app"
    if roles and len(roles) == 2 and roles[1] != "any":
        return (f"{scenario}: the Swift lab app can't restrict its link role; restrict the sender's, for example"
                " --roles central,any")
    return None


def cues(scenario, aliases):
    """What a person at the phones does when, in seconds since launch, each announced 10 s ahead:
    `link-proximity` moves the phones apart in three phases, then the second phone stops by itself."""
    if scenario != LINK_PROXIMITY:
        return []
    out = []
    for distance, at_s in PROXIMITY_PHASES:
        if at_s:
            out.append((at_s - CUE_WARNING_S, f"in {CUE_WARNING_S} s: move the phones {distance} apart"))
        out.append((at_s, f"now: hold the phones {distance} apart"))
    out.append((PROXIMITY_END_S, f"phases over: {aliases[1]} stops by itself; keep {aliases[0]} running"))
    return out


def attended_problem(scenario, attended):
    """Why a run can't start unattended: its cues need a person at the phones."""
    if scenario == LINK_PROXIMITY and not attended:
        return (f"{scenario} needs a person to move the phones when the printed cues say so; "
                "rerun with --attended once someone is at the phones")
    return None


def cue_actions(scenario, devices):
    """The actions `lab.py` performs during the run: (start s, due s, action, alias, description), by start.
    `link-coc-interrupt` turns Bluetooth off and on on the second phone, the interrupter, then backgrounds
    the first and brings it back."""
    if scenario != LINK_COC_INTERRUPT:
        return []
    phones = {"interrupter": devices[1], "other": devices[0]}
    names = {role: device["alias"] for role, device in phones.items()}
    actions = []
    for at_s, action, role, text in INTERRUPT_CUES:
        device = phones[role]
        lead_s = IOS_LEAD_S.get(action, 0) if device["platform"] == "ios" else 0
        actions.append((at_s - lead_s, at_s, action, device["alias"], text.format(**names)))
    return sorted(actions)


def default_run_id(scenario, now):
    return f"{scenario}-{now.strftime('%Y%m%d-%H%M%S')}"


def method(scenario, aliases, profile, roles, run_id, build, mesh="open", hci_snoop=False, duration_s=None,
           bearer=None):
    """The `lab.py run` command line that reproduces a run."""
    parts = ["python3 tools/lab/lab.py run", f"--scenario {scenario}", f"--devices {','.join(aliases)}",
             f"--profile {profile}"]
    if roles:
        parts.append(f"--roles {','.join(roles)}")
    if mesh == "gated":
        parts.append("--gated")
    if mesh == "mismatched":
        parts.append("--mismatched-keys")
    if bearer is not None:
        parts.append(f"--bearer {bearer}")
    if hci_snoop:
        parts.append("--hci-snoop")
    if duration_s is not None:
        parts.append(f"--duration {duration_s}")
    parts.append(f"--run-id {run_id}")
    if not build:
        parts.append("--no-build")
    return " ".join(parts)

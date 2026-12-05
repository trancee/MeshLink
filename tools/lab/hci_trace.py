"""HCI snoop checks for `lab.py run --hci-snoop`: does a phone's Bluetooth trace carry the message body?"""

import re
import zipfile

SNOOP_MODE = "full"
SNOOP_LOG = re.compile(r"(^|/)btsnoop_hci\.log[^/]*$")
# dumpstate's main text: its SYSTEM PROPERTIES section holds the snoop mode, which a shell can't read on Android 16+.
MAIN_TEXT = re.compile(r"^bugreport[^/]*\.txt$")
MODE_LINE = re.compile(rb"^\[persist\.bluetooth\.btsnooplogmode\]: \[([^\]]*)\]$")


def needle(run_id):
    """The bytes of the lab message body that an HCI trace must not carry in a secured profile."""
    return f"direct-message run={run_id}".encode()


def mode_problem(alias, mode):
    """Why `alias` can't be traced with the snoop `mode` its shell reads, or `None` if it may log full packets.
    An empty `mode` is unreadable (Android 16+ hides it from the shell) or unset; the bugreport decides then."""
    if mode in ("", SNOOP_MODE):
        return None
    return (f"{alias}: HCI snoop mode is {mode!r}; set Developer options > Enable Bluetooth "
            f"HCI snoop log to Enabled, then turn Bluetooth off and on")


def search(bugreport, wanted):
    """Searches every HCI snoop log in the `bugreport` zip for `wanted` and reads the snoop mode the phone had."""
    logs, size, found, mode = 0, 0, False, None
    with zipfile.ZipFile(bugreport) as archive:
        for name in archive.namelist():
            if SNOOP_LOG.search(name):
                data = archive.read(name)
                logs, size, found = logs + 1, size + len(data), found or wanted in data
            elif MAIN_TEXT.match(name):
                mode = read_mode(archive, name) or mode
    return {"logs": logs, "bytes": size, "found": found, "mode": mode}


def read_mode(archive, name):
    with archive.open(name) as text:
        for line in text:
            match = MODE_LINE.match(line.rstrip(b"\r\n"))
            if match:
                return match.group(1).decode()
    return None


def failure(profile, result):
    """Why a phone's trace fails the run: the body in cleartext in a secured profile, or missing in the
    unsecured positive control, which shows the search can find it. `None` if the trace is as expected."""
    if not result["logs"]:
        return "no HCI snoop log in the bugreport"
    if not result["mode"]:
        return "no snoop mode in the bugreport"
    if result["mode"] != SNOOP_MODE:
        return f"HCI snoop mode was {result['mode']!r}, not {SNOOP_MODE!r}"
    if profile == "unsecured" and not result["found"]:
        return "the unsecured positive control has no message body in the HCI trace"
    if profile != "unsecured" and result["found"]:
        return "the HCI trace carries the message body in cleartext"
    return None

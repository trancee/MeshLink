"""HCI snoop checks for `lab.py run --hci-snoop`: does a phone's Bluetooth trace carry the message body?"""

import re
import zipfile

SNOOP_MODE = "full"
SNOOP_LOG = re.compile(r"(^|/)btsnoop_hci\.log[^/]*$")


def needle(run_id):
    """The bytes of the lab message body that an HCI trace must not carry in a secured profile."""
    return f"direct-message run={run_id}".encode()


def mode_problem(alias, mode):
    """Why `alias` can't be traced with snoop `mode`, or `None` if it logs full packets."""
    if mode == SNOOP_MODE:
        return None
    return (f"{alias}: HCI snoop mode is {mode or 'off'!r}; set Developer options > Enable Bluetooth "
            f"HCI snoop log to Enabled, then turn Bluetooth off and on")


def search(bugreport, wanted):
    """Searches every HCI snoop log in the `bugreport` zip for `wanted`."""
    logs, size, found = 0, 0, False
    with zipfile.ZipFile(bugreport) as archive:
        for name in archive.namelist():
            if SNOOP_LOG.search(name):
                data = archive.read(name)
                logs, size, found = logs + 1, size + len(data), found or wanted in data
    return {"logs": logs, "bytes": size, "found": found}


def failure(profile, result):
    """Why a phone's trace fails the run: the body in cleartext in a secured profile, or missing in the
    unsecured positive control, which shows the search can find it. `None` if the trace is as expected."""
    if not result["logs"]:
        return "no HCI snoop log in the bugreport"
    if profile == "unsecured" and not result["found"]:
        return "the unsecured positive control has no message body in the HCI trace"
    if profile != "unsecured" and result["found"]:
        return "the HCI trace carries the message body in cleartext"
    return None

"""Clock check before a run: discovery accepts a peer's mesh tag only within one 300 s epoch of its own clock,
so a phone whose wall clock is off by minutes sees adverts but never links (lessons.md, "Device lab").

A phone counts as in time when its clock is within `MAX_SKEW_S` of the host's. With `repair`, an Android phone
that is not gets its Wi-Fi turned on, rejoins the `wifi_network` named in `devices.json` through Settings if it
is not connected, and has automatic time turned off and on to resync. An iPhone driven by `devicectl` exposes
no clock and is skipped."""

import re
import time

from lab_config import LabError, log

MAX_SKEW_S = 60
POLL_S = 5
REPAIR_WAIT_S = 30
JOIN_WAIT_S = 20
UI_DUMP = "/sdcard/meshlink-lab-ui.xml"
BOUNDS = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")


def skew(device_time, before, after):
    """Seconds the device clock is ahead of the host's, against the midpoint of the host reads around it."""
    return device_time - (before + after) / 2


def center(dump, text):
    """The center of the first UI node whose text is exactly `text` in a `uiautomator dump`, else `None`."""
    for node in re.finditer(r"<node\b[^>]*>", dump):
        attributes = dict(re.findall(r'(\w[\w-]*)="([^"]*)"', node.group(0)))
        if attributes.get("text") == text and (bounds := BOUNDS.fullmatch(attributes.get("bounds", ""))):
            left, top, right, bottom = map(int, bounds.groups())
            return (left + right) // 2, (top + bottom) // 2
    return None


def measure(lab, device, clock):
    before = clock()
    device_time = lab.device_time(device)
    return None if device_time is None else skew(device_time, before, clock())


def wifi_connected(lab, device):
    return "inet " in lab.adb(device, "shell", "ip", "-4", "addr", "show", "wlan0", check=False, quiet=True).stdout


def join(lab, device, network, sleep):
    """Turns Wi-Fi on and, if it does not connect, taps the saved `network` in Settings; returns whether it is up."""
    adb = lambda *args: lab.adb(device, *args, check=False, quiet=True)  # noqa: E731
    adb("shell", "svc", "wifi", "enable")
    sleep(POLL_S)
    if wifi_connected(lab, device) or not network:
        return wifi_connected(lab, device)
    adb("shell", "input", "keyevent", "KEYCODE_WAKEUP")
    adb("shell", "wm", "dismiss-keyguard")
    adb("shell", "am", "start", "-a", "android.settings.WIFI_SETTINGS")
    sleep(POLL_S)
    adb("shell", "uiautomator", "dump", UI_DUMP)
    position = center(adb("exec-out", "cat", UI_DUMP).stdout, network)
    adb("shell", "rm", "-f", UI_DUMP)
    if position:
        adb("shell", "input", "tap", str(position[0]), str(position[1]))
    for _ in range(JOIN_WAIT_S // POLL_S):
        if wifi_connected(lab, device):
            break
        sleep(POLL_S)
    adb("shell", "input", "keyevent", "KEYCODE_HOME")
    return wifi_connected(lab, device)


def repair(lab, device, clock, sleep):
    """Rejoins Wi-Fi and resyncs automatic time; returns the skew afterwards and a problem left, if any."""
    network = lab.config.get("wifi_network")
    problem = None
    if not wifi_connected(lab, device) and not join(lab, device, network, sleep):
        problem = ("Wi-Fi not connected; connect it by hand" if network else
                   "Wi-Fi not connected; set \"wifi_network\" in devices.json or connect it by hand")
    lab.adb(device, "shell", "settings", "put", "global", "auto_time", "0", check=False, quiet=True)
    lab.adb(device, "shell", "settings", "put", "global", "auto_time", "1", check=False, quiet=True)
    offset = measure(lab, device, clock)
    for _ in range(REPAIR_WAIT_S // POLL_S):
        if abs(offset) <= MAX_SKEW_S:
            break
        sleep(POLL_S)
        offset = measure(lab, device, clock)
    return offset, problem


def check(lab, devices, repair_clock=True, clock=time.time, sleep=time.sleep):
    """Fails naming every phone whose clock stays more than `MAX_SKEW_S` off the host's."""
    failures = []
    for device in devices:
        alias = device["alias"]
        offset = measure(lab, device, clock)
        if offset is None:
            log(f"clock {alias}: not readable through {device.get('tool')}; not checked")
            continue
        problem = None
        if abs(offset) > MAX_SKEW_S and repair_clock and device["platform"] == "android":
            log(f"clock {alias}: {offset:+.0f} s off; rejoining Wi-Fi and resyncing automatic time")
            offset, problem = repair(lab, device, clock, sleep)
        if abs(offset) > MAX_SKEW_S:
            failures.append(f"{alias}: clock {offset:+.0f} s off; " +
                            (problem or "keep it on a network with automatic time on and Wi-Fi connected"))
        else:
            log(f"clock {alias}: {offset:+.0f} s")
    if failures:
        raise LabError(f"clocks more than {MAX_SKEW_S} s off the host's; discovery needs them within one 300 s"
                       " epoch:\n  " + "\n  ".join(failures))

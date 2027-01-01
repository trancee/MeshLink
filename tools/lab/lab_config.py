"""Lab configuration: paths, the local `devices.json`, lab aliases and Bluetooth address pseudonyms."""

import hashlib
import hmac
import json
import os
import re
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RESULTS = ROOT / "build" / "lab"
EVIDENCE = ROOT / "docs" / "evidence"
APK = ROOT / "labapp/android/build/outputs/apk/debug/labapp-android-debug.apk"
IOS_PROJECT = ROOT / "labapp/ios"
ANDROID_PACKAGE = "ch.trancee.lab.host"
# The iOS lab apps: the Kotlin one (`LabHost`) and the Swift one (`SwiftLabHost`, ticket 139).
IOS_EXECUTABLES = ("/LabHost.app/LabHost", "/SwiftLabHost.app/SwiftLabHost")
SWIFT_BUNDLE_SUFFIX = ".swift"
TOOLS = ("devicectl", "imd")
KEY_BYTES = 32
MAC = re.compile(r"(?<![0-9A-Fa-f:])(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}(?![0-9A-Fa-f:])")


class LabError(Exception):
    """A lab command cannot run; the message says what to fix."""


def log(message):
    print(f"[{time.strftime('%H:%M:%S')}] {message}", flush=True)


def config_dir(environ=os.environ):
    """The local lab configuration folder: `$MESHLINK_LAB_CONFIG`, else `~/.config/meshlink-lab`."""
    override = environ.get("MESHLINK_LAB_CONFIG")
    return Path(override) if override else Path.home() / ".config" / "meshlink-lab"


def load_config(directory):
    """The validated `devices.json` in `directory`."""
    path = directory / "devices.json"
    if not path.exists():
        raise LabError(f"no lab configuration at {path}; create it as tools/lab/README.md describes")
    config = json.loads(path.read_text())
    teams = config.get("teams", {})
    for alias, device in config.get("devices", {}).items():
        platform = device.get("platform")
        if platform == "android":
            required = ("serial",)
        elif platform == "ios":
            required = ("udid", "team", "tool")
        else:
            raise LabError(f"device {alias}: platform must be android or ios")
        missing = [key for key in required if not device.get(key)]
        if missing:
            raise LabError(f"device {alias}: missing {missing}")
        if platform == "ios" and device["tool"] not in TOOLS:
            raise LabError(f"device {alias}: tool must be one of {list(TOOLS)}")
        if platform == "ios" and not {"id", "bundle"} <= set(teams.get(device["team"], {})):
            raise LabError(f"device {alias}: team {device['team']!r} needs an id and a bundle under \"teams\"")
    return config


def split_list(text):
    return [item.strip() for item in text.split(",") if item.strip()]


def resolve(config, aliases):
    """The configured devices for `aliases`, in order; fails naming every alias that is missing."""
    devices = config.get("devices", {})
    if len(aliases) != len(set(aliases)):
        raise LabError(f"a phone is named twice: {aliases}")
    missing = [alias for alias in aliases if alias not in devices]
    if missing:
        raise LabError(
            f"unknown lab alias {missing}: add it to devices.json in the lab configuration folder "
            f"(known: {sorted(devices) or 'none'})"
        )
    return [dict(devices[alias], alias=alias) for alias in aliases]


def bundle_id(config, device):
    if device["platform"] == "android":
        return ANDROID_PACKAGE
    bundle = config["teams"][device["team"]]["bundle"]
    return bundle + SWIFT_BUNDLE_SUFFIX if device.get("app") == "swift" else bundle


def ios_app(device):
    """The product an iPhone runs: `SwiftLabHost` if it is marked for the Swift lab app, else `LabHost`."""
    return "SwiftLabHost" if device.get("app") == "swift" else "LabHost"


def pseudonym(key, address):
    """A lowercase keyed pseudonym of a Bluetooth `address` that keeps its 2 address-type bits."""
    raw = bytes.fromhex(address.replace(":", ""))
    digest = hmac.new(key, raw, hashlib.sha256).digest()[:6]
    first = (raw[0] & 0xC0) | (digest[0] & 0x3F)
    return ":".join(f"{byte:02x}" for byte in bytes([first]) + digest[1:])


def pseudonymize(key, text):
    return MAC.sub(lambda match: pseudonym(key, match.group(0)), text)


def load_key(directory):
    path = directory / "pseudonym.key"
    if not path.exists():
        raise LabError(f"no pseudonym key at {path}; create {KEY_BYTES} random bytes as tools/lab/README.md describes")
    key = path.read_bytes()
    if len(key) < KEY_BYTES:
        raise LabError(f"pseudonym key {path} has {len(key)} bytes; it needs at least {KEY_BYTES}")
    return key

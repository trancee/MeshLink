"""Lab phones: the host commands that build, install, launch, stop and read the lab apps on them."""

import json
import os
import subprocess

from lab_config import (ANDROID_PACKAGE, APK, IOS_EXECUTABLES, IOS_PROJECT, RESULTS, ROOT, SWIFT_BUNDLE_SUFFIX, LabError,
                        bundle_id, ios_app, log)
from lab_plan import hidden_keys

NEARBY_DEVICES_API = 31


def android_permissions(api):
    """The runtime permissions MeshLink's manifest asks for on this API level: Nearby devices from 12, else location."""
    if api >= NEARBY_DEVICES_API:
        return ("BLUETOOTH_SCAN", "BLUETOOTH_CONNECT", "BLUETOOTH_ADVERTISE")
    return ("ACCESS_FINE_LOCATION",)


ANDROID_CUES = {
    "bluetooth_off": ["cmd", "bluetooth_manager", "disable"],
    "bluetooth_on": ["cmd", "bluetooth_manager", "enable"],
    "background": ["input", "keyevent", "KEYCODE_HOME"],
}
IOS_CUE_TESTS = {"bluetooth_off": "testBluetoothOff", "bluetooth_on": "testBluetoothOn",
                 "background": "testBackground", "foreground": "testForeground"}


def runner_command(xctestrun, udid, test, app=None):
    """Runs one test class or method of the lab's UI-test runner (`labapp/ios/UITests`) on an iPhone; the Swift
    lab app (`app` `swift`) has its own runner target."""
    target = "SwiftGrantUITests" if app == "swift" else "LabGrantUITests"
    return ["xcodebuild", "test-without-building", "-xctestrun", str(xctestrun), "-destination", f"id={udid}",
            f"-only-testing:{target}/{test}"]


def cue_command(device, action, bundle, xctestrun):
    """The host command that performs a cue action on a phone (ticket 137 decision 3). On an iPhone the UI-test
    runner's `LabCueTests` switches Bluetooth in Settings; Control Center leaves the radio on for apps."""
    if device["platform"] == "android":
        shell = ANDROID_CUES.get(action) or ["monkey", "-p", bundle, "-c", "android.intent.category.LAUNCHER", "1"]
        return ["adb", "-s", device["serial"], "shell", *shell]
    return runner_command(xctestrun, device["udid"], f"LabCueTests/{IOS_CUE_TESTS[action]}")


def git(*args):
    return subprocess.run(["git", "-C", str(ROOT), *args], capture_output=True, text=True, check=True).stdout.strip()


def require_worktree():
    """The commit to record; refuses the main checkout and dirty trees (ADR 0017, 2026-11-13 amendment)."""
    if git("rev-parse", "--git-dir") == git("rev-parse", "--git-common-dir"):
        raise LabError("run the lab from a dedicated worktree: git worktree add ../meshlink-lab <ref>")
    if git("status", "--porcelain"):
        raise LabError("the worktree has uncommitted changes; commit or stash them so the run names one commit")
    return git("rev-parse", "HEAD")


def command(arguments, timeout=300, check=True, environment=None, quiet=False, stdin=None):
    shown = " ".join(hidden_keys(arguments))
    if not quiet:
        log("$ " + shown)
    result = subprocess.run(arguments, capture_output=True, text=True, timeout=timeout, env=environment, input=stdin)
    if check and result.returncode != 0:
        raise LabError(f"command failed ({result.returncode}): {shown}\n{result.stdout}{result.stderr}")
    return result


class Lab:
    """The lab phones of one configuration and the host tools that drive them."""

    def __init__(self, config):
        self.config = config

    def adb(self, device, *args, timeout=120, check=True, quiet=False):
        environment = dict(os.environ)
        if self.config.get("adb_server"):
            environment["ADB_SERVER_SOCKET"] = self.config["adb_server"]
        return command(["adb", "-s", device["serial"], *args], timeout=timeout, check=check, environment=environment, quiet=quiet)

    @staticmethod
    def products(device):
        return IOS_PROJECT / f"build/dd-{device['team']}/Build/Products"

    def stamp_file(self, device):
        """Holds the commit the app for `device` was built at."""
        if device["platform"] == "android":
            return APK.with_name("lab-commit")
        return self.products(device) / ("lab-commit-swift" if device.get("app") == "swift" else "lab-commit")

    def xctestrun(self, device):
        """The UI-test runner file the build wrote for the app `device` runs."""
        found = sorted(self.products(device).glob(f"{ios_app(device)}_*.xctestrun"))
        if not found:
            raise LabError(f"no {ios_app(device)} .xctestrun in {self.products(device)}; build with `lab.py run` first")
        return found[0]

    def stamp(self, device):
        """The commit the app for `device` was built at; `None` if it never was by `build`."""
        try:
            return self.stamp_file(device).read_text().strip()
        except OSError:
            return None

    def build(self, devices, commit):
        platforms = {device["platform"] for device in devices}
        gradle = [str(ROOT / "gradlew"), "-p", str(ROOT), "-q"]
        if "android" in platforms:
            command([*gradle, ":labapp-android:assembleDebug"], timeout=1800)
        iphones = [device for device in devices if device["platform"] == "ios"]
        apps = sorted({ios_app(device) for device in iphones})
        if "LabHost" in apps:
            command([*gradle, ":labapp-shared:linkReleaseFrameworkIosArm64"], timeout=1800)
        if iphones:
            # Both apps share one Xcode project, and its `swift/` package (the Swift lab app's) resolves
            # for either scheme, so its binary target, this framework, must exist for both.
            command([*gradle, ":meshlink:assembleMeshLinkKitReleaseXCFramework"], timeout=1800)
        if iphones:
            command(["xcodegen", "generate", "-q", "--spec", str(IOS_PROJECT / "project.yml")], timeout=120)
        for team, app in sorted({(device["team"], ios_app(device)) for device in iphones}):
            command([
                "xcodebuild", "-project", str(IOS_PROJECT / "LabHost.xcodeproj"), "-scheme", app,
                "-configuration", "Release", "-destination", "generic/platform=iOS",
                "-derivedDataPath", str(IOS_PROJECT / f"build/dd-{team}"),
                f"DEVELOPMENT_TEAM={self.config['teams'][team]['id']}",
                f"LAB_BUNDLE_ID={self.config['teams'][team]['bundle']}",
                "-allowProvisioningUpdates", "-allowProvisioningDeviceRegistration", "-quiet", "build-for-testing",
            ], timeout=1800)
        for device in devices:
            self.stamp_file(device).write_text(commit + "\n")

    def install(self, device):
        if device["platform"] == "android":
            self.adb(device, "install", "-r", "-g", str(APK), timeout=300)
            for permission in android_permissions(self.api(device)):
                self.adb(device, "shell", "pm", "grant", ANDROID_PACKAGE, f"android.permission.{permission}", quiet=True)
            return
        app = self.products(device) / f"Release-iphoneos/{ios_app(device)}.app"
        if device["tool"] == "devicectl":
            command(["xcrun", "devicectl", "device", "install", "app", "--device", device["udid"], str(app)], timeout=600)
        else:
            command(["ideviceinstaller", "-u", device["udid"], "install", str(app)], timeout=600)

    def launch(self, device, args):
        bundle = bundle_id(self.config, device)
        if device["platform"] == "android":
            self.adb(device, "shell", "am", "start", "-S", "-n", f"{bundle}/.MainActivity", "--es", "args", ",".join(args))
        elif device["tool"] == "devicectl":
            command(["xcrun", "devicectl", "device", "process", "launch", "--device", device["udid"],
                     "--terminate-existing", bundle, *args], timeout=120)
        else:
            # An attached debugserver session can stop the app right after launch; detached launches run.
            command(["idevicedebug", "-u", device["udid"], "--detach", "run", bundle, *args], timeout=120)

    def stop(self, device):
        """Stops the lab app; on an iPhone both the Kotlin and the Swift lab app."""
        if device["platform"] == "android":
            self.adb(device, "shell", "am", "force-stop", bundle_id(self.config, device), check=False, quiet=True)
            return
        if device["tool"] == "imd":
            for app in (None, "swift"):
                command(["idevicedebug", "-u", device["udid"], "kill", bundle_id(self.config, {**device, "app": app})],
                        timeout=60, check=False, quiet=True)
            return
        processes = self.devicectl_json(device, "info", "processes").get("runningProcesses", [])
        for process in processes:
            if process.get("executable", "").endswith(IOS_EXECUTABLES):
                command(["xcrun", "devicectl", "device", "process", "terminate", "--device", device["udid"],
                         "--pid", str(process["processIdentifier"]), "-q"], timeout=60, check=False, quiet=True)

    def remove_runners(self, device):
        """Uninstalls both lab apps' UI-test runners from an iPhone. A free developer profile allows three apps per
        phone (0xE8008021), so a leftover runner beside both lab apps blocks the next runner's install."""
        bundle = self.config["teams"][device["team"]]["bundle"]
        for runner in (f"{bundle}.grant.xctrunner", f"{bundle}{SWIFT_BUNDLE_SUFFIX}.grant.xctrunner"):
            if device["tool"] == "devicectl":
                arguments = ["xcrun", "devicectl", "device", "uninstall", "app", "--device", device["udid"], runner, "-q"]
            else:
                arguments = ["ideviceinstaller", "-u", device["udid"], "uninstall", runner]
            command(arguments, timeout=120, check=False, quiet=True)

    def cue(self, device, action, output):
        """Starts a cue action without waiting for it; its output goes to `output`."""
        xctestrun = self.xctestrun(device) if device["platform"] == "ios" else None
        environment = dict(os.environ)
        if self.config.get("adb_server"):
            environment["ADB_SERVER_SOCKET"] = self.config["adb_server"]
        with output.open("w") as sink:
            return subprocess.Popen(cue_command(device, action, bundle_id(self.config, device), xctestrun),
                                    stdout=sink, stderr=subprocess.STDOUT, env=environment)

    def devicectl_json(self, device, *args):
        """The `result` object of a `devicectl device` command's JSON output; empty if it failed."""
        listing = RESULTS / f".devicectl-{device['alias']}.json"
        listing.parent.mkdir(parents=True, exist_ok=True)
        command(["xcrun", "devicectl", "device", *args, "--device", device["udid"], "--json-output", str(listing),
                 "-q"], timeout=60, check=False, quiet=True)
        try:
            return json.loads(listing.read_text()).get("result", {})
        except (OSError, json.JSONDecodeError):
            return {}
        finally:
            listing.unlink(missing_ok=True)

    def fetch(self, device, run_id, destination):
        """Copies the phone's `<run_id>.jsonl` to `destination`; `False` if it does not exist yet."""
        destination.parent.mkdir(parents=True, exist_ok=True)
        bundle = bundle_id(self.config, device)
        source = f"results/{run_id}.jsonl"
        if device["platform"] == "android":
            result = self.adb(device, "exec-out", "run-as", bundle, "cat", f"files/{source}", check=False, quiet=True)
            if result.returncode != 0 or "No such file" in result.stdout:
                return False
            destination.write_text(result.stdout)
            return True
        if device["tool"] == "devicectl":
            result = command(["xcrun", "devicectl", "device", "copy", "from", "--device", device["udid"],
                              "--domain-type", "appDataContainer", "--domain-identifier", bundle,
                              "--source", f"Documents/{source}", "--destination", str(destination), "-q"],
                             timeout=120, check=False, quiet=True)
            return result.returncode == 0 and destination.exists()
        # afcclient exits 0 on errors and refuses to overwrite without -f.
        result = command(["afcclient", "-u", device["udid"], "--container", bundle], timeout=60, check=False,
                         quiet=True, stdin=f"get -f Documents/{source} {destination}\nquit\n")
        failed = "Error" in result.stdout or "Error" in result.stderr
        return result.returncode == 0 and not failed and destination.exists() and destination.stat().st_size > 0

    def local_time(self, device):
        """An Android `device`'s wall clock as `YYYY-MM-DD HH:MM:SS` in its own zone, as `dropbox` writes times."""
        return self.adb(device, "shell", "date", "'+%Y-%m-%d %H:%M:%S'", quiet=True).stdout.strip()

    def dropbox(self, device, tag):
        """An Android `device`'s `dropbox` entries of one `tag`, printed in full."""
        return self.adb(device, "shell", "dumpsys", "dropbox", "--print", tag, quiet=True).stdout

    def snoop_mode(self, device):
        return self.adb(device, "shell", "getprop", "persist.bluetooth.btsnooplogmode", quiet=True).stdout.strip()

    def bugreport(self, device, destination):
        """Pulls a bugreport zip, which holds the HCI snoop log a shell cannot read directly."""
        self.adb(device, "bugreport", str(destination), timeout=900)

    def utc_offset(self, device):
        """The zone offset of an Android `device`'s clock from UTC, in seconds."""
        return utc_offset_seconds(self.adb(device, "shell", "date", "+%z", quiet=True).stdout)

    def device_time(self, device):
        """The phone's wall clock in seconds since the epoch; `None` for an iPhone driven by `devicectl`."""
        if device["platform"] == "android":
            return float(self.adb(device, "shell", "date", "+%s", quiet=True).stdout.strip())
        if device["tool"] == "devicectl":
            return None
        return float(command(["ideviceinfo", "-u", device["udid"], "-k", "TimeIntervalSince1970"], timeout=60,
                             quiet=True).stdout.strip())

    def api(self, device):
        """The Android API level of `device`, `None` for an iPhone."""
        if device["platform"] != "android":
            return None
        return int(self.adb(device, "shell", "getprop", "ro.build.version.sdk", quiet=True).stdout.strip())

    def describe(self, device):
        """Model and OS version, read from the phone (T9)."""
        if device["platform"] == "android":
            read_property = lambda name: self.adb(device, "shell", "getprop", name, quiet=True).stdout.strip()  # noqa: E731
            release, api = read_property("ro.build.version.release"), read_property("ro.build.version.sdk")
            return {"model": read_property("ro.product.model"), "os": f"Android {release} (API {api})"}
        if device["tool"] == "devicectl":
            details = self.devicectl_json(device, "info", "details")
            model = details.get("hardwareProperties", {}).get("productType", "unknown")
            version = details.get("deviceProperties", {}).get("osVersionNumber", "unknown")
            return {"model": model, "os": f"iOS {version}"}
        info = lambda key: command(["ideviceinfo", "-u", device["udid"], "-k", key], timeout=60,  # noqa: E731
                                   quiet=True).stdout.strip()
        return {"model": info("ProductType"), "os": f"iOS {info('ProductVersion')}"}


def utc_offset_seconds(zone):
    """Seconds east of UTC in a `date +%z` zone such as `+0100` or `-0930`."""
    zone = zone.strip()
    sign = -1 if zone.startswith("-") else 1
    return sign * (int(zone[1:3]) * 3600 + int(zone[3:5]) * 60)

"""Unit tests for tools/lab/lab_clock.py: python3 -m unittest discover -s tools/lab/tests"""

import sys
import unittest
from pathlib import Path
from types import SimpleNamespace

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import lab_clock  # noqa: E402
from lab_config import LabError  # noqa: E402

NOW = 1_800_000_000.0
PIXEL = {"alias": "pixel6", "platform": "android", "serial": "pixel6-serial"}
IP15 = {"alias": "ip15", "platform": "ios", "udid": "ip15-udid", "team": "a", "tool": "devicectl"}
DUMP = ('<hierarchy><node text="Other" bounds="[0,100][720,180]"/>'
        '<node text="Lab Net" bounds="[252,763][612,839]"/></hierarchy>')


class FakeLab:
    """A phone whose clock is `skews[0]` seconds off until auto time is toggled, then each next entry."""

    def __init__(self, skews, wifi=True, network=None):
        self.config = {"wifi_network": network} if network else {}
        self.skews, self.wifi, self.calls = list(skews), wifi, []

    def device_time(self, device):
        return None if device["platform"] == "ios" else NOW + self.skews[0]

    def adb(self, device, *args, **options):
        self.calls.append(" ".join(args))
        text = ""
        if args[:3] == ("shell", "ip", "-4"):
            text = "inet 192.0.2.7/24" if self.wifi else ""
        elif args[:3] == ("exec-out", "cat", lab_clock.UI_DUMP):
            text = DUMP
        elif args[-3:] == ("global", "auto_time", "1") and len(self.skews) > 1:
            self.skews.pop(0)
        elif args[-1] == "KEYCODE_ENTER" or args[:3] == ("shell", "input", "tap"):
            self.wifi = True
        return SimpleNamespace(stdout=text, returncode=0)


def check(lab, devices, repair=True):
    return lab_clock.check(lab, devices, repair, clock=lambda: NOW, sleep=lambda seconds: None)


class ClockCheckTest(unittest.TestCase):
    def test_a_phone_within_a_minute_passes_untouched(self):
        lab = FakeLab([45])
        check(lab, [PIXEL])
        self.assertEqual([], lab.calls)

    def test_toggling_auto_time_repairs_a_skewed_phone(self):
        lab = FakeLab([913, 0])
        check(lab, [PIXEL])
        self.assertIn("shell settings put global auto_time 0", lab.calls)
        self.assertIn("shell settings put global auto_time 1", lab.calls)

    def test_a_phone_still_off_after_the_repair_fails_the_check_with_its_skew(self):
        with self.assertRaisesRegex(LabError, r"pixel6: clock -3634745 s off; .*Wi-Fi connected"):
            check(FakeLab([-3_634_745]), [PIXEL])

    def test_without_repair_a_skewed_phone_fails_untouched(self):
        lab = FakeLab([913, 0])
        with self.assertRaisesRegex(LabError, "pixel6: clock \\+913 s off"):
            check(lab, [PIXEL], repair=False)
        self.assertEqual([], lab.calls)

    def test_a_phone_off_wifi_rejoins_the_configured_network_through_settings(self):
        lab = FakeLab([913, 0], wifi=False, network="Lab Net")
        check(lab, [PIXEL])
        self.assertIn("shell svc wifi enable", lab.calls)
        self.assertIn("shell input tap 432 801", lab.calls)

    def test_a_phone_off_wifi_without_a_configured_network_names_the_fix(self):
        with self.assertRaisesRegex(LabError, "pixel6: clock \\+913 s off; Wi-Fi not connected.*wifi_network"):
            check(FakeLab([913], wifi=False), [PIXEL])

    def test_an_iphone_without_a_readable_clock_is_skipped(self):
        lab = FakeLab([913])
        check(lab, [IP15])
        self.assertEqual([], lab.calls)


class ParsingTest(unittest.TestCase):
    def test_the_center_of_the_node_with_the_exact_text(self):
        self.assertEqual((432, 801), lab_clock.center(DUMP, "Lab Net"))
        self.assertIsNone(lab_clock.center(DUMP, "Lab"))

    def test_skew_is_against_the_midpoint_of_the_host_reads(self):
        self.assertEqual(913.0, lab_clock.skew(NOW + 913, NOW - 1, NOW + 1))


if __name__ == "__main__":
    unittest.main()

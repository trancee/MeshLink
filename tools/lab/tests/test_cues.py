"""Tests of the actions `lab.py` performs during a run (ticket 137 decision 3): plans, commands and timing."""

import sys
import tempfile
import unittest
import unittest.mock
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import lab  # noqa: E402
import lab_devices  # noqa: E402
import lab_plan  # noqa: E402


class FakeProcess:
    def __init__(self, returncode):
        self.returncode = returncode

    def poll(self):
        return self.returncode


class FakeLab:
    def fetch(self, device, run_id, destination):
        destination.write_text('{"event":"start"}\n')
        return True


class CueActionTest(unittest.TestCase):
    def test_coc_interrupt_actions_toggle_bluetooth_on_the_interrupter_then_background_the_other(self):
        devices = [{"alias": "pixel6", "platform": "android"}, {"alias": "ip15", "platform": "ios"}]

        actions = lab_plan.cue_actions("link-coc-interrupt", devices)

        self.assertEqual([(640, 660, "bluetooth_off", "ip15"), (690, 690, "bluetooth_on", "ip15"),
                          (720, 720, "background", "pixel6"), (780, 780, "foreground", "pixel6")],
                         [action[:4] for action in actions])
        self.assertEqual("turn Bluetooth off on ip15", actions[0][4])

    def test_an_iphone_starts_its_slow_runner_ahead_but_never_turns_bluetooth_on_early(self):
        devices = [{"alias": "ip15", "platform": "ios"}, {"alias": "pixel6", "platform": "android"}]

        actions = lab_plan.cue_actions("link-coc-interrupt", devices)

        self.assertEqual([(660, "bluetooth_off", "pixel6"), (690, "bluetooth_on", "pixel6"),
                          (715, "background", "ip15"), (775, "foreground", "ip15")],
                         [(start_s, action, alias) for start_s, _, action, alias, _ in actions])
        self.assertEqual([], lab_plan.cue_actions("link-coc", devices))

    def test_only_a_scenario_with_manual_cues_needs_an_attended_run(self):
        self.assertIn("--attended", lab_plan.attended_problem("link-proximity", attended=False))
        self.assertIsNone(lab_plan.attended_problem("link-proximity", attended=True))
        self.assertIsNone(lab_plan.attended_problem("link-coc-interrupt", attended=False))

    def test_cue_commands_use_adb_on_android_and_one_runner_test_on_an_iphone(self):
        android = {"alias": "pixel6", "platform": "android", "serial": "pixel6-serial"}
        iphone = {"alias": "ip15", "platform": "ios", "udid": "ip15-udid"}

        self.assertEqual(["adb", "-s", "pixel6-serial", "shell", "cmd", "bluetooth_manager", "disable"],
                         lab_devices.cue_command(android, "bluetooth_off", "ch.trancee.lab.host", None))
        self.assertEqual(["adb", "-s", "pixel6-serial", "shell", "monkey", "-p", "ch.trancee.lab.host", "-c",
                          "android.intent.category.LAUNCHER", "1"],
                         lab_devices.cue_command(android, "foreground", "ch.trancee.lab.host", None))
        self.assertEqual(["xcodebuild", "test-without-building", "-xctestrun", "run.xctestrun", "-destination", "id=ip15-udid",
                          "-only-testing:LabGrantUITests/LabCueTests/testBackground"],
                         lab_devices.cue_command(iphone, "background", "ch.trancee.lab.host", Path("run.xctestrun")))

    def test_grant_runs_only_the_grant_test(self):
        self.assertEqual(["xcodebuild", "test-without-building", "-xctestrun", "run.xctestrun", "-destination", "id=ip15-udid",
                          "-only-testing:LabGrantUITests/GrantBluetoothTests"],
                         lab_devices.runner_command(Path("run.xctestrun"), "ip15-udid", "GrantBluetoothTests"))

    def test_actions_start_on_time_and_a_failed_one_asks_for_a_person(self):
        now = [0.0]
        printed, started = [], []
        fake = FakeLab()

        def cue(device, action, output):
            started.append((now[0], device["alias"], action, output.name))
            return FakeProcess(0 if action == "background" else 1)

        fake.cue = cue

        def sleep(seconds):
            now[0] += seconds

        actions = [(5, 5, "background", "a", "send the lab app on a to the background"),
                   (8, 10, "bluetooth_off", "a", "turn Bluetooth off on a")]
        with tempfile.TemporaryDirectory() as folder, unittest.mock.patch.object(lab, "log", printed.append):
            lab.wait(fake, [{"alias": "a"}], "r", Path(folder), 100, [], 0, actions=actions,
                     clock=lambda: now[0], sleep=sleep)

        self.assertEqual([(5, "a", "background", "cue-a-background.log"),
                          (8, "a", "bluetooth_off", "cue-a-bluetooth_off.log")], started)
        self.assertIn("automated: send the lab app on a to the background", printed)
        self.assertIn("done: send the lab app on a to the background", printed)
        self.assertTrue(any(line.startswith("HUMAN NEEDED: turn Bluetooth off on a") for line in printed), printed)


if __name__ == "__main__":
    unittest.main()

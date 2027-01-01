"""Tests of the `swift-task-collection` host side (ticket 139): the Swift receiver app, its checks and details."""

import contextlib
import io
import sys
import unittest
import unittest.mock
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import lab  # noqa: E402
import lab_config  # noqa: E402
import lab_devices  # noqa: E402
import lab_plan  # noqa: E402
import lab_results  # noqa: E402
from lab_config import LabError  # noqa: E402

SWIFT = lab_plan.SWIFT_TASK_COLLECTION
CONFIG = {
    "teams": {"a": {"id": "team-a", "bundle": "ch.trancee.lab.host"}},
    "devices": {
        "pixel6": {"platform": "android", "serial": "s1"},
        "ip15": {"platform": "ios", "udid": "u1", "team": "a", "tool": "devicectl"},
        "ip12mini": {"platform": "ios", "udid": "u2", "team": "a", "tool": "imd"},
    },
}


def phones(*aliases):
    return lab_config.resolve(CONFIG, list(aliases))


class ReceiverTest(unittest.TestCase):
    def test_the_second_phone_runs_the_swift_app_and_the_first_the_kotlin_one(self):
        sender, receiver = lab_plan.swift_receiver(SWIFT, phones("pixel6", "ip15"))

        self.assertNotIn("app", sender)
        self.assertEqual("swift", receiver["app"])

    def test_other_scenarios_run_the_kotlin_app_everywhere(self):
        devices = lab_plan.swift_receiver(lab_plan.PAIRED, phones("pixel6", "ip15"))

        self.assertTrue(all("app" not in device for device in devices))

    def test_the_receiver_must_be_an_iphone_running_either_role(self):
        self.assertIsNone(lab_plan.swift_problem(SWIFT, ["android", "ios"], None))
        self.assertIsNone(lab_plan.swift_problem(SWIFT, ["ios", "ios"], ["peripheral", "any"]))
        self.assertIsNone(lab_plan.swift_problem(lab_plan.PAIRED, ["ios", "android"], ["any", "central"]))
        self.assertEqual(
            f"{SWIFT} needs an iPhone second in --devices; it runs the Swift lab app",
            lab_plan.swift_problem(SWIFT, ["ios", "android"], None),
        )
        self.assertEqual(
            f"{SWIFT}: the Swift lab app can't restrict its link role; restrict the sender's, for example"
            " --roles central,any",
            lab_plan.swift_problem(SWIFT, ["android", "ios"], ["any", "peripheral"]),
        )

    def test_the_run_plans_like_a_link_scenario_of_five_minutes(self):
        launches = lab_plan.plan(["pixel6", "ip15"], ["central", "any"], SWIFT, "classical", "r1",
                                 lab_plan.DEFAULT_DURATIONS_S[SWIFT])

        self.assertEqual(300, lab_plan.DEFAULT_DURATIONS_S[SWIFT])
        self.assertIn("role=central", launches["pixel6"])
        self.assertIn("role=any", launches["ip15"])
        self.assertNotIn("leaves=1", launches["ip15"])


class SwiftAppTest(unittest.TestCase):
    def test_the_swift_app_has_its_own_bundle_and_product(self):
        (receiver,) = lab_plan.swift_receiver(SWIFT, phones("pixel6", "ip15"))[1:]

        self.assertEqual("ch.trancee.lab.host.swift", lab_config.bundle_id(CONFIG, receiver))
        self.assertEqual("SwiftLabHost", lab_config.ios_app(receiver))
        self.assertEqual("LabHost", lab_config.ios_app(phones("ip15")[0]))

    def test_the_swift_app_installs_its_own_product_and_build_stamp(self):
        receiver = lab_plan.swift_receiver(SWIFT, phones("pixel6", "ip15"))[1]
        issued = []
        with unittest.mock.patch.object(lab_devices, "command", lambda arguments, **_: issued.append(arguments)):
            lab_devices.Lab(CONFIG).install(receiver)

        self.assertTrue(issued[0][-1].endswith("Release-iphoneos/SwiftLabHost.app"))
        self.assertEqual("lab-commit-swift", lab_devices.Lab.stamp_file(lab_devices.Lab(CONFIG), receiver).name)

    def test_the_build_makes_only_the_ios_apps_the_phones_run_and_the_package_both_resolve(self):
        def schemes(devices):
            issued = []
            with unittest.mock.patch.object(lab_devices, "command", lambda arguments, **_: issued.append(arguments)), \
                    unittest.mock.patch.object(lab_devices.Lab, "stamp_file", lambda *_: unittest.mock.Mock()):
                lab_devices.Lab(CONFIG).build(devices, "c0ffee")
            tasks = [part for arguments in issued for part in arguments if part.startswith(":")]
            return [arguments[arguments.index("-scheme") + 1] for arguments in issued if arguments[0] == "xcodebuild"], tasks

        self.assertEqual((["SwiftLabHost"], [":labapp-android:assembleDebug", ":meshlink:assembleMeshLinkKitReleaseXCFramework"]),
                         schemes(lab_plan.swift_receiver(SWIFT, phones("pixel6", "ip15"))))
        both, tasks = schemes(lab_plan.swift_receiver(SWIFT, phones("ip12mini", "ip15")))
        self.assertEqual(["LabHost", "SwiftLabHost"], both)
        self.assertIn(":labapp-shared:linkReleaseFrameworkIosArm64", tasks)
        # Both schemes share one project, whose `swift/` package needs the XCFramework to resolve.
        self.assertEqual((["LabHost"], [":labapp-android:assembleDebug", ":labapp-shared:linkReleaseFrameworkIosArm64",
                                        ":meshlink:assembleMeshLinkKitReleaseXCFramework"]),
                         schemes(phones("pixel6", "ip15")))

    def test_stop_ends_either_lab_app_on_an_iphone(self):
        issued = []
        processes = {"runningProcesses": [
            {"executable": "file:///private/var/containers/Bundle/Application/X/LabHost.app/LabHost",
             "processIdentifier": 11},
            {"executable": "file:///private/var/containers/Bundle/Application/Y/SwiftLabHost.app/SwiftLabHost",
             "processIdentifier": 12},
            {"executable": "file:///Applications/Other.app/Other", "processIdentifier": 13},
        ]}
        fake = lab_devices.Lab(CONFIG)
        with unittest.mock.patch.object(lab_devices, "command", lambda arguments, **_: issued.append(arguments)), \
                unittest.mock.patch.object(fake, "devicectl_json", lambda *_: processes):
            fake.stop(phones("ip15")[0])
            fake.stop(phones("ip12mini")[0])

        self.assertEqual(["11", "12"], [arguments[arguments.index("--pid") + 1] for arguments in issued[:2]])
        self.assertEqual([["idevicedebug", "-u", "u2", "kill", "ch.trancee.lab.host"],
                          ["idevicedebug", "-u", "u2", "kill", "ch.trancee.lab.host.swift"]], issued[2:])

    def test_the_grant_runner_of_the_swift_app_is_its_own(self):
        self.assertEqual("-only-testing:SwiftGrantUITests/GrantBluetoothTests",
                         lab_devices.runner_command("x.xctestrun", "u1", "GrantBluetoothTests", "swift")[-1])
        self.assertEqual("-only-testing:LabGrantUITests/GrantBluetoothTests",
                         lab_devices.runner_command("x.xctestrun", "u1", "GrantBluetoothTests")[-1])

    def test_grant_takes_the_swift_app(self):
        self.assertEqual("swift", lab.parser().parse_args(["grant", "--devices", "ip15", "--app", "swift"]).app)
        self.assertIsNone(lab.parser().parse_args(["grant", "--devices", "ip15"]).app)

    def test_grant_leaves_no_runner_installed_so_both_apps_fit_a_free_profile(self):
        # A free developer profile allows three apps per phone (0xE8008021): the two lab apps and one runner.
        issued = []

        def record(arguments, **_):
            issued.append(arguments)
            return unittest.mock.Mock(returncode=0, stdout="** TEST EXECUTE SUCCEEDED **", stderr="")

        fake = lab_devices.Lab(CONFIG)
        with unittest.mock.patch.object(lab_devices, "command", record), \
                unittest.mock.patch.object(lab, "command", record), \
                unittest.mock.patch.object(fake, "xctestrun", lambda _: "x.xctestrun"), \
                contextlib.redirect_stdout(io.StringIO()):
            self.assertTrue(lab.grant(fake, phones("ip15")[0], "swift"))
            self.assertTrue(lab.grant(fake, phones("ip12mini")[0]))

        devicectl = [["xcrun", "devicectl", "device", "uninstall", "app", "--device", "u1", f"ch.trancee.lab.host{suffix}",
                      "-q"] for suffix in (".grant.xctrunner", ".swift.grant.xctrunner")]
        imd = [["ideviceinstaller", "-u", "u2", "uninstall", f"ch.trancee.lab.host{suffix}"]
               for suffix in (".grant.xctrunner", ".swift.grant.xctrunner")]
        self.assertEqual(devicectl, issued[0:2])
        self.assertEqual("-only-testing:SwiftGrantUITests/GrantBluetoothTests", issued[2][6])
        self.assertEqual(devicectl, issued[3:5])
        self.assertEqual(imd, issued[5:7])
        self.assertEqual("-only-testing:LabGrantUITests/GrantBluetoothTests", issued[7][6])
        self.assertEqual(imd, issued[8:10])


def sender_rows(*delivered, failed=()):
    rows = [{"event": "start", "scenario": SWIFT}, {"event": "link", "role": "central"}]
    rows += [{"event": "status", "seq": seq, "status": "Delivered"} for seq in delivered]
    rows += [{"event": "status", "seq": seq, "status": "Failed(reason=Expired)"} for seq in failed]
    return rows + [{"event": "done", "result": "pass", "failures": []}]


def receiver_rows(*received, damaged=()):
    rows = [{"event": "start", "scenario": SWIFT, "app": "swift"}, {"event": "link", "role": None}]
    rows += [{"event": "received", "seq": seq, "intact": True} for seq in received]
    rows += [{"event": "received", "seq": seq, "intact": False} for seq in damaged]
    return rows + [{"event": "done", "result": "pass", "failures": []}]


class CrossCheckTest(unittest.TestCase):
    def test_every_message_the_sender_saw_delivered_reached_the_app(self):
        results = {"ip15": receiver_rows(0, 1, 2), "pixel6": sender_rows(0, 1, 2)}

        self.assertEqual(([], True), lab_results.delivery_check(SWIFT, results))

    def test_names_the_delivered_messages_the_app_never_took_intact(self):
        results = {"ip15": receiver_rows(0, 2, damaged=[3]), "pixel6": sender_rows(0, 1, 2, 3, 4, failed=[5])}

        self.assertEqual(
            (["  ip15       messages [1, 3, 4] were Delivered but never reached the app"], False),
            lab_results.delivery_check(SWIFT, results),
        )

    def test_needs_both_phones_records(self):
        self.assertEqual((["  no Swift receiver records"], False),
                         lab_results.delivery_check(SWIFT, {"pixel6": sender_rows(0)}))

    def test_other_scenarios_have_no_cross_check(self):
        self.assertEqual(([], True), lab_results.delivery_check(lab_plan.PAIRED, {"pixel6": sender_rows(0)}))

    def test_the_summary_names_no_role_for_the_swift_app_which_cannot_see_it(self):
        rows = receiver_rows(0) + [{"event": "link", "peer_node": "ab", "role": None},
                                   {"event": "done", "result": "pass", "failures": []}]

        self.assertEqual("  ip15       pass\nresult: pass", lab_results.summary({"ip15": rows})[0])


class DetailsTest(unittest.TestCase):
    def test_the_receiver_reports_its_dismissals_cancelled_takes_and_early_ends(self):
        rows = receiver_rows(0, 1) + [
            {"event": "dismiss", "cycle": 1}, {"event": "dismiss", "cycle": 2},
            {"event": "task_end", "cycle": 1, "taken": 2, "cancelled": True},
            {"event": "task_end", "cycle": 2, "taken": 0, "cancelled": False},
            {"event": "task_check", "dismissals": 1, "cancelled_takes": 0},
        ]

        self.assertEqual("dismissals=1 cancelled_takes=0 cycles=2 early_ends=1 received=2",
                         lab_results.details(SWIFT, rows))

    def test_the_sender_reports_what_it_sent_and_saw_delivered(self):
        rows = sender_rows(0, 1, failed=[2]) + [{"event": "send", "seq": seq} for seq in range(3)]

        self.assertEqual("sent=3 delivered=2", lab_results.details(SWIFT, rows))


class ExecutableTest(unittest.TestCase):
    def test_a_stop_matches_each_app_by_its_executable(self):
        self.assertEqual(("/LabHost.app/LabHost", "/SwiftLabHost.app/SwiftLabHost"), lab_config.IOS_EXECUTABLES)

    def test_a_missing_swift_receiver_is_refused_before_anything_runs(self):
        with self.assertRaisesRegex(LabError, "needs an iPhone second"):
            lab.run(lab_devices.Lab(CONFIG), phones("ip15", "pixel6"), None, SWIFT, "classical", None, "r1", False)


if __name__ == "__main__":
    unittest.main()

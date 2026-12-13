"""Tests of the `fleet-smoke` scenario's host side (ticket 135): plans, the crash and ANR check and details."""

import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import lab  # noqa: E402
import lab_config  # noqa: E402
import lab_plan  # noqa: E402
import lab_results  # noqa: E402

PACKAGE = "ch.trancee.lab.host"


def fleet(size):
    return [f"phone{index}" for index in range(size)], [f"{index:064x}" for index in range(size)]


def dropbox(*entries):
    """`dumpsys dropbox --print <tag>` output holding `entries` of (time, tag, process)."""
    head = "Drop box contents: 9 entries\nMax entries: 1000\nSearching for: tag\n\n"
    return head + "".join(f"========================================\n{time} {tag} (text, 900 bytes)\n"
                          f"Process: {process}\nPID: 4242\nFlags: 0x0\n\njava.lang.IllegalStateException\n\n"
                          for time, tag, process in entries)


class FleetPlanTest(unittest.TestCase):
    def test_a_fleet_takes_up_to_sixty_four_phones_in_one_open_mesh_for_eighteen_minutes(self):
        aliases, line = fleet(64)

        launches = lab_plan.plan(aliases, None, "fleet-smoke", "classical", "r", 1_080, line=line)

        self.assertIn("scenario=fleet-smoke", launches["phone63"])
        self.assertIn("position=63", launches["phone63"])
        self.assertIn(f"line={'-'.join(line)}", launches["phone0"])
        self.assertEqual(1_080, lab_plan.DEFAULT_DURATIONS_S["fleet-smoke"])

    def test_a_fleet_of_one_or_sixty_five_phones_is_refused(self):
        for size in (1, 65):
            aliases, line = fleet(size)
            with self.subTest(size=size), self.assertRaisesRegex(lab_config.LabError, "2-64"):
                lab_plan.plan(aliases, None, "fleet-smoke", "classical", "r", 1_080, line=line)

    def test_the_whoami_step_of_a_fleet_takes_sixty_four_phones(self):
        aliases, _ = fleet(64)

        launches = lab_plan.plan(aliases, None, "whoami", "classical", "r-whoami", 60)

        self.assertEqual(64, len(launches))

    def test_a_mesh_line_still_stops_at_eight_phones(self):
        aliases, line = fleet(9)

        with self.assertRaisesRegex(lab_config.LabError, "2-8"):
            lab_plan.plan(aliases, None, "mesh-line-unicast", "classical", "r", 600, line=line)


class AppFailureTest(unittest.TestCase):
    def test_only_the_lab_apps_entries_since_the_launch_count(self):
        output = dropbox(("2026-12-13 09:59:59", "data_app_crash", PACKAGE),
                         ("2026-12-13 10:00:00", "data_app_crash", PACKAGE),
                         ("2026-12-13 10:05:00", "data_app_crash", "com.example.other"),
                         ("2026-12-13 10:07:00", "data_app_crash", PACKAGE))

        self.assertEqual(2, lab_results.dropbox_entries(output, PACKAGE, "2026-12-13 10:00:00"))

    def test_a_phone_without_entries_has_none(self):
        output = "Drop box contents: 6 entries\nSearching for: data_app_anr\n\n(No entries found.)\n"

        self.assertEqual(0, lab_results.dropbox_entries(output, PACKAGE, "2026-12-13 10:00:00"))

    def test_the_check_reads_crashes_and_anrs_from_dropbox(self):
        class FakeLab:
            def __init__(self):
                self.tags = []

            def dropbox(self, device, tag):
                self.tags.append(tag)
                return dropbox(("2026-12-13 10:01:00", tag, PACKAGE)) if tag == "data_app_anr" else dropbox()

        fake = FakeLab()

        found = lab_results.app_failures(fake, {"alias": "pixel6"}, "2026-12-13 10:00:00")

        self.assertEqual({"event": "app_failures", "crashes": 0, "anrs": 1}, found)
        self.assertEqual(["data_app_crash", "data_app_anr"], fake.tags)

    def test_a_crashed_phone_fails_and_keeps_its_counts_in_its_results(self):
        class FakeLab:
            def dropbox(self, device, tag):
                crashed = device["alias"] == "pixel6" and tag == "data_app_crash"
                return dropbox(("2026-12-13 10:01:00", tag, PACKAGE)) if crashed else dropbox()

        devices = [{"alias": "pixel6"}, {"alias": "nothing2"}]
        results = {"pixel6": [], "nothing2": []}
        launched = dict.fromkeys(results, "2026-12-13 10:00:00")

        with tempfile.TemporaryDirectory() as folder:
            lines, crashed = lab.record_app_failures(FakeLab(), devices, launched, Path(folder), results)
            written = json.loads((Path(folder) / "pixel6.jsonl").read_text())

        self.assertTrue(crashed)
        self.assertEqual(["  pixel6     app: 1 crashes, 0 ANRs", "  nothing2   app: no crash or ANR"], lines)
        self.assertEqual({"event": "app_failures", "crashes": 1, "anrs": 0}, written)
        self.assertEqual([written], results["pixel6"])

class FleetResultTest(unittest.TestCase):
    def test_a_fleet_phone_reports_its_counts_codes_and_most_links(self):
        rows = [{"event": "fleet", "position": 4, "node_id": "ab"},
                {"event": "send", "hops": 1}, {"event": "send", "hops": 3}, {"event": "broadcast"},
                {"event": "status", "status": "Delivered", "latency_ms": 900},
                {"event": "status", "status": "Expired", "latency_ms": 9_000},
                {"event": "received"}, {"event": "received"}, {"event": "received"},
                {"event": "diagnostic", "code": "ML5001"}, {"event": "diagnostic", "code": "ML3001"},
                {"event": "diagnostic", "code": "ML5001"},
                {"event": "fleet_links", "most_links": 7},
                {"event": "app_failures", "crashes": 0, "anrs": 1}]

        self.assertEqual("position=4 sent=3 delivered=1 received=3 crashes=0 anrs=1 codes=ML3001,ML5001"
                         " most_links=7", lab_results.details("fleet-smoke", rows))


if __name__ == "__main__":
    unittest.main()

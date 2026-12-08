"""Tests of the mesh-line scenarios' host side (ticket 43): plans, the whoami step and result details."""

import json
import sys
import tempfile
import unittest
import unittest.mock
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import lab  # noqa: E402
import lab_config  # noqa: E402
import lab_plan  # noqa: E402
import lab_results  # noqa: E402

ALIASES = ["pixel6", "ip15", "nothing2", "ip12mini"]
LINE = [f"{index:x}" * 64 for index in range(10, 14)]


class LinePlanTest(unittest.TestCase):
    def test_each_phone_of_a_line_gets_the_line_and_its_position_in_one_open_mesh(self):
        launches = lab_plan.plan(ALIASES, None, "mesh-line-unicast", "unsecured", "r", 600, line=LINE)

        self.assertEqual(ALIASES, list(launches))
        self.assertIn(f"line={'-'.join(LINE)}", launches["nothing2"])
        self.assertIn("position=2", launches["nothing2"])
        # Android receives every argument in one comma-separated extra.
        self.assertFalse(any("," in arg for arg in launches["nothing2"]))
        self.assertEqual({"mesh=lab-r"}, {next(arg for arg in args if arg.startswith("mesh=")) for args in launches.values()})

    def test_a_whoami_phone_runs_without_a_line(self):
        launches = lab_plan.plan(ALIASES, None, "whoami", "classical", "r-whoami", 60)

        self.assertFalse(any(arg.startswith(("line=", "position=")) for args in launches.values() for arg in args))
        self.assertIn("scenario=whoami", launches["ip15"])

    def test_invalid_line_plans_are_refused(self):
        invalid = [
            dict(aliases=ALIASES[:1], line=LINE[:1]),
            dict(aliases=[f"p{index}" for index in range(9)], line=[f"{index:064x}" for index in range(9)]),
            dict(aliases=["ip15", "ip15"], line=LINE[:2]),
            dict(aliases=ALIASES, line=None),
            dict(aliases=ALIASES, line=LINE[:3]),
            dict(aliases=ALIASES, line=[LINE[0]] * 4),
            dict(aliases=ALIASES, line=[node.upper() for node in LINE]),
            dict(aliases=ALIASES, line=LINE, roles=["any"] * 4),
            dict(aliases=ALIASES, line=LINE, mesh="gated"),
            dict(aliases=ALIASES, line=LINE, bearer="gatt"),
        ]
        for case in invalid:
            with self.subTest(case=case), self.assertRaises(lab_config.LabError):
                lab_plan.plan(case["aliases"], case.get("roles"), "mesh-line-broadcast", "classical", "r", 600,
                              case.get("mesh", "open"), bearer=case.get("bearer"), line=case["line"])

    def test_only_a_mesh_line_takes_a_line(self):
        with self.assertRaises(lab_config.LabError):
            lab_plan.launch_args("direct-message", "any", "ip15", "m", "unsecured", "r", 60, line=LINE, position=0)

    def test_a_store_line_needs_four_phones_and_runs_fifteen_minutes(self):
        with self.assertRaisesRegex(lab_config.LabError, "4-8"):
            lab_plan.plan(ALIASES[:3], None, "mesh-line-store", "classical", "r", 900, line=LINE[:3])

        launches = lab_plan.plan(ALIASES, None, "mesh-line-store", "classical", "r", 900, line=LINE)

        self.assertIn("scenario=mesh-line-store", launches["ip15"])
        self.assertEqual(900, lab_plan.DEFAULT_DURATIONS_S["mesh-line-store"])

    def test_churn_needs_an_android_phone_second_to_last(self):
        self.assertIsNone(lab_plan.dropper_problem("mesh-line-churn", ["android", "ios", "android", "ios"]))
        self.assertIn("Android", lab_plan.dropper_problem("mesh-line-churn", ["android", "ios", "ios", "android"]))
        self.assertIsNone(lab_plan.dropper_problem("mesh-line-unicast", ["ios", "ios"]))


class IdentifyTest(unittest.TestCase):
    class FakeLab:
        def __init__(self):
            self.launched, self.stopped = {}, []

        def launch(self, device, args):
            self.launched[device["alias"]] = args

        def stop(self, device):
            self.stopped.append(device["alias"])

        def fetch(self, device, run_id, destination):
            node_id = LINE[ALIASES.index(device["alias"])]
            destination.write_text(json.dumps({"event": "whoami", "node_id": node_id}) + "\n"
                                   + '{"event":"done","result":"pass"}\n')
            return True

    def test_the_whoami_step_returns_every_phones_node_id_in_line_order(self):
        fake = self.FakeLab()
        devices = [{"alias": alias} for alias in reversed(ALIASES)]

        with tempfile.TemporaryDirectory() as folder, unittest.mock.patch.object(lab, "RESULTS", Path(folder)), \
                unittest.mock.patch.object(lab, "log"):
            line = lab.identify(fake, devices, "r-whoami", "unsecured")
            recorded = (Path(folder) / "r-whoami" / "ip15.jsonl").exists()

        self.assertEqual(list(reversed(LINE)), line)
        self.assertTrue(recorded)
        self.assertIn("scenario=whoami", fake.launched["pixel6"])
        self.assertEqual(sorted(ALIASES), sorted(fake.stopped))

    def test_a_phone_without_a_node_id_fails_the_step(self):
        results = {"pixel6": [{"event": "whoami", "node_id": LINE[0]}], "ip15": [{"event": "whoami", "node_id": None}]}

        with self.assertRaisesRegex(lab_config.LabError, "ip15"):
            lab_results.node_ids(results)


class LineResultTest(unittest.TestCase):
    def test_latency_is_reported_per_hop_count_over_every_phone(self):
        def status(hops, latency_ms, status="Delivered"):
            return {"event": "status", "status": status, "hops": hops, "latency_ms": latency_ms}

        results = {
            "pixel6": [status(1, 100), status(1, 300), status(3, 900), status(3, 0, "Expired")],
            "ip15": [status(1, 200), status(2, 500), {"event": "status", "status": "Delivered"}],
        }

        self.assertEqual({1: (3, 200, 300), 2: (1, 500, 500), 3: (1, 900, 900)}, lab_results.hop_latencies(results))

    def test_a_line_phone_reports_its_position_traffic_and_relinks(self):
        rows = [{"event": "line", "position": 2, "node_id": LINE[2]}, {"event": "send"}, {"event": "send"},
                {"event": "received"}, {"event": "drop", "relinked_after_ms": 4_000},
                {"event": "drop", "relinked_after_ms": 6_000}]

        self.assertEqual("position=2 sent=2 received=1 relinked_after_ms=[4000, 6000]",
                         lab_results.details("mesh-line-churn", rows))

    def test_the_stopped_relay_of_a_store_line_reports_when_it_relinked(self):
        rows = [{"event": "line", "position": 1, "node_id": LINE[1]},
                {"event": "outage", "stopped_ms": 120_000, "restarted": True, "relinked": True,
                 "relinked_after_ms": 5_000}]

        self.assertEqual("position=1 sent=0 received=0 relinked_after_ms=[5000]",
                         lab_results.details("mesh-line-store", rows))

    def test_a_line_phone_reports_each_refused_position_with_its_count_and_slowest_close(self):
        rows = [{"event": "line", "position": 0, "node_id": LINE[0]},
                {"event": "refusal", "position": 3, "count": 2, "slowest_ms": 140},
                {"event": "refusal", "position": 2, "count": 1, "slowest_ms": 90}]

        self.assertEqual("position=0 sent=0 received=0 refused=2:1/90ms,3:2/140ms",
                         lab_results.details("mesh-line-unicast", rows))

    def test_identities_come_from_each_line_phone_and_from_the_partner_of_a_pair(self):
        line_run = {alias: [{"event": "line", "node_id": node_id}] for alias, node_id in zip(ALIASES, LINE)}
        pair_run = {"pixel6": [{"event": "link", "peer_node": "beef"}], "ip15": [{"event": "link", "peer_node": LINE[0]}]}

        ids = lab_results.identities([line_run, pair_run])

        self.assertEqual([LINE[0]], ids["pixel6"])
        self.assertEqual([LINE[1], "beef"], ids["ip15"])


if __name__ == "__main__":
    unittest.main()

"""Unit tests of lab results and evidence records: python3 -m unittest discover -s tools/lab/tests"""

import gzip
import json
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import lab_config  # noqa: E402
import lab_evidence  # noqa: E402
import lab_plan  # noqa: E402
import lab_results  # noqa: E402
from test_lab import KEY, STATIC_ADDRESS  # noqa: E402


def phone_records(peer_node, start=0):
    """One passing direct-message phone: linked at +100 ms, Sent at +130 ms, received at +180 ms."""
    return [
        {"t_ms": start, "event": "start"},
        {"t_ms": start + 100, "event": "link", "peer_node": peer_node, "role": "central"},
        {"t_ms": start + 110, "event": "send", "role": "central"},
        {"t_ms": start + 120, "event": "status", "status": "Held", "role": "central"},
        {"t_ms": start + 130, "event": "status", "status": "Sent", "role": "central"},
        {"t_ms": start + 180, "event": "received", "intact": True, "role": "central"},
        {"t_ms": start + 250, "event": "status", "status": "Read", "role": "central"},
        {"t_ms": start + 900, "event": "done", "result": "pass", "failures": []},
    ]


class TimingTest(unittest.TestCase):
    def test_timings_measure_from_start_send_and_link_on_one_clock(self):
        # Act
        timing = lab_results.timings(phone_records("b", start=5))

        # Assert
        self.assertEqual({"connect_ms": 100, "send_to_sent_ms": 20, "send_to_read_ms": 140, "link_to_received_ms": 80}, timing)

    def test_a_missing_event_leaves_its_timing_empty(self):
        # Act
        timing = lab_results.timings([{"t_ms": 0, "event": "start"}, {"t_ms": 9, "event": "done"}])

        # Assert
        self.assertEqual({"connect_ms": None, "send_to_sent_ms": None, "send_to_read_ms": None, "link_to_received_ms": None}, timing)


class IdentityTest(unittest.TestCase):
    def test_each_phone_gets_the_node_ids_its_peers_recorded_across_runs(self):
        # Arrange
        runs = [
            {"a": phone_records("node-b"), "b": phone_records("node-a")},
            {"a": phone_records("node-b"), "b": phone_records("node-a2")},
        ]

        # Act
        ids = lab_results.identities(runs)

        # Assert
        self.assertEqual({"a": ["node-a", "node-a2"], "b": ["node-b"]}, ids)


def write_run(directory, run_id, devices):
    run_dir = directory / run_id
    run_dir.mkdir()
    meta = {
        "run": run_id, "scenario": "direct-message", "profile": "unsecured", "duration_s": 60,
        "commit": "0123456789abcdef", "date": "2026-11-20T10:00:00+01:00",
        "method": f"python3 tools/lab/lab.py run --scenario direct-message --devices {','.join(devices)} --profile unsecured",
        "xcode": "Xcode 26.1",
        "devices": {alias: dict(device, args=[f"run={run_id}"]) for alias, device in devices.items()},
    }
    (run_dir / "run.json").write_text(json.dumps(meta))
    return run_dir, meta


PIXEL6 = {"platform": "android", "model": "Pixel 6", "os": "Android 17 (API 37)"}
IP15 = {"platform": "ios", "model": "iPhone15,4", "os": "iOS 17.6.1"}
SE2016 = {"platform": "ios", "model": "iPhone8,4", "os": "iOS 15.8"}


class MethodTest(unittest.TestCase):
    def test_the_method_repeats_the_command_line_that_was_run(self):
        method = lab_plan.method("direct-message", ["xcover4", "ip12mini"], "unsecured", ["central", "peripheral"],
                            "rt-1", build=False)

        self.assertEqual("python3 tools/lab/lab.py run --scenario direct-message --devices xcover4,ip12mini "
                         "--profile unsecured --roles central,peripheral --run-id rt-1 --no-build", method)

    def test_defaults_stay_off_the_method(self):
        method = lab_plan.method("direct-message", ["a", "b"], "unsecured", None, "rt-1", build=True)

        self.assertEqual("python3 tools/lab/lab.py run --scenario direct-message --devices a,b "
                         "--profile unsecured --run-id rt-1", method)


class EvidenceTest(unittest.TestCase):
    def test_evidence_records_every_t9_field_and_pseudonymized_raw_files(self):
        with tempfile.TemporaryDirectory() as folder:
            run_dir, meta = write_run(Path(folder), "r-1", {"pixel6": PIXEL6, "ip15": IP15})
            docs = Path(folder) / "evidence"
            done = '{"t_ms":9,"event":"done","result":"pass","failures":[]}\n'
            (run_dir / "pixel6.jsonl").write_text('{"t_ms":1,"event":"scan","address":"' + STATIC_ADDRESS + '"}\n' + done)
            (run_dir / "ip15.jsonl").write_text('{"t_ms":1,"event":"pad","x":"' + "y" * 70_000 + '"}\n' + done)

            with mock.patch.object(lab_config, "EVIDENCE", docs):
                record = lab_evidence.evidence([run_dir], "smoke", KEY, "2026-11-20")

            readme = (record / "README.md").read_text()
            self.assertEqual(docs / "2026-11-20-smoke", record)
            for field in ("2026-11-20T10:00:00+01:00", "0123456789abcdef", meta["method"], "android-ios",
                          "Pixel 6", "Android 17 (API 37)", "iPhone15,4", "iOS 17.6.1", "raw/r-1/pixel6.jsonl",
                          "result: pass"):
                self.assertIn(field, readme)
            raw = (record / "raw" / "r-1" / "pixel6.jsonl").read_text()
            self.assertNotIn(STATIC_ADDRESS, raw)
            self.assertIn(lab_config.pseudonym(KEY, STATIC_ADDRESS), raw)
            self.assertIn("result", gzip.decompress((record / "raw" / "r-1" / "ip15.jsonl.gz").read_bytes()).decode())
            self.assertFalse((record / "raw" / "r-1" / "ip15.jsonl").exists())

    def test_one_record_covers_several_runs_with_timings_roles_and_identities(self):
        with tempfile.TemporaryDirectory() as folder:
            docs = Path(folder) / "evidence"
            runs = []
            for run_id, devices, ids in (("r-1", {"pixel6": PIXEL6, "ip15": IP15}, ("node-i", "node-p")),
                                         ("r-2", {"se2016": SE2016, "ip15": IP15}, ("node-i", "node-s"))):
                run_dir, _ = write_run(Path(folder), run_id, devices)
                for alias, peer_node in zip(devices, ids):
                    lines = "\n".join(json.dumps(row) for row in phone_records(peer_node))
                    (run_dir / f"{alias}.jsonl").write_text(lines + "\n")
                runs.append(run_dir)

            with mock.patch.object(lab_config, "EVIDENCE", docs):
                record = lab_evidence.evidence(runs, "radio-tracer", KEY, "2026-11-20")

            readme = (record / "README.md").read_text()
            for field in ("android-ios and ios-ios", "| `r-1` | `pixel6` | central | pass | 100 | 20 | 140 | 80 |",
                          "| `ip15` | `node-i` | same |", "| `se2016` | `node-s` | same |",
                          "raw/r-2/se2016.jsonl", "**Result:** pass"):
                self.assertIn(field, readme)

    def test_a_link_without_a_role_shows_a_dash_not_none(self):
        with tempfile.TemporaryDirectory() as folder:
            run_dir, _ = write_run(Path(folder), "r-1", {"pixel6": PIXEL6, "ip15": IP15})
            for alias in ("pixel6", "ip15"):
                rows = [{"t_ms": 5, "event": "link", "peer_node": "node", "role": None},
                        {"t_ms": 9, "event": "done", "result": "pass", "failures": []}]
                (run_dir / f"{alias}.jsonl").write_text("\n".join(json.dumps(row) for row in rows) + "\n")

            with mock.patch.object(lab_config, "EVIDENCE", Path(folder) / "evidence"):
                record = lab_evidence.evidence([run_dir], None, KEY, "2027-01-01")

            readme = (record / "README.md").read_text()
            self.assertIn("| `r-1` | `ip15` | – | pass |", readme)
            self.assertNotIn("None", readme)

    def test_an_android_only_run_names_no_xcode(self):
        with tempfile.TemporaryDirectory() as folder:
            run_dir, _ = write_run(Path(folder), "r-1", {"pixel6": PIXEL6, "pixel6b": PIXEL6})
            for alias in ("pixel6", "pixel6b"):
                (run_dir / f"{alias}.jsonl").write_text('{"t_ms":9,"event":"done","result":"pass","failures":[]}\n')

            with mock.patch.object(lab_config, "EVIDENCE", Path(folder) / "evidence"):
                record = lab_evidence.evidence([run_dir], "android", KEY, "2026-11-20")

            self.assertNotIn("Xcode", (record / "README.md").read_text())

    def test_one_record_needs_a_name_when_it_covers_several_runs(self):
        with tempfile.TemporaryDirectory() as folder:
            first, _ = write_run(Path(folder), "r-1", {"pixel6": PIXEL6, "ip15": IP15})
            second, _ = write_run(Path(folder), "r-2", {"pixel6": PIXEL6, "ip15": IP15})

            with self.assertRaisesRegex(lab_config.LabError, "--name"):
                lab_evidence.evidence([first, second], None, KEY, "2026-11-20")



def bench_records(scale=1):
    rows = [{"event": "start"},
            {"event": "vectors", "result": "pass", "files": ["vectors/handshake-hfs.json: 4 valid"]},
            {"event": "bench", "operation": "x25519-keypair", "median_ns": 40_000 * scale, "p95_ns": 50_000 * scale},
            {"event": "bench", "operation": "blake2b-2048", "median_ns": 3_500, "p95_ns": 4_000},
            {"event": "handshake", "pattern": "xxhfs", "side": "initiator", "median_ns": 800_000 * scale,
             "p95_ns": 912_345 * scale, "sent_bytes": 2_500}]
    return [*rows, {"event": "done", "result": "pass", "failures": []}]


class BenchEvidenceTest(unittest.TestCase):
    def test_a_bench_record_carries_the_table_and_vectors(self):
        with tempfile.TemporaryDirectory() as folder:
            run_dir, _ = write_run(Path(folder), "b-1", {"se2016": SE2016})
            meta = json.loads((run_dir / "run.json").read_text())
            (run_dir / "run.json").write_text(json.dumps(dict(meta, scenario="crypto-bench")))
            (run_dir / "se2016.jsonl").write_text("\n".join(json.dumps(row) for row in bench_records()) + "\n")

            with mock.patch.object(lab_config, "EVIDENCE", Path(folder) / "evidence"):
                record = lab_evidence.evidence([run_dir], None, KEY, "2026-12-05")

            readme = (record / "README.md").read_text()
            self.assertIn("| `x25519-keypair` | 40.0 / 50.0 | 42.92 |", readme)
            self.assertIn("`se2016`: pass (vectors/handshake-hfs.json: 4 valid)", readme)


class LinkEvidenceTest(unittest.TestCase):
    def test_a_link_record_lists_each_phones_details(self):
        with tempfile.TemporaryDirectory() as folder:
            run_dir, meta = write_run(Path(folder), "c-1", {"pixel6": PIXEL6, "ip15": IP15})
            (run_dir / "run.json").write_text(json.dumps(dict(meta, scenario="link-coc")))
            rows = [{"t_ms": 5, "event": "bearer", "bearer": "L2capCoc", "opened": 2, "switched": 2,
                     "role": "central"}, {"t_ms": 9, "event": "done", "result": "pass", "failures": []}]
            for alias in ("pixel6", "ip15"):
                (run_dir / f"{alias}.jsonl").write_text("\n".join(json.dumps(row) for row in rows) + "\n")

            with mock.patch.object(lab_config, "EVIDENCE", Path(folder) / "evidence"):
                record = lab_evidence.evidence([run_dir], None, KEY, "2026-12-06")

            readme = (record / "README.md").read_text()
            self.assertIn("- `pixel6`: bearer=L2capCoc opened=2 switched=2", readme)


    def test_a_record_of_several_scenarios_names_each_once_in_its_title(self):
        with tempfile.TemporaryDirectory() as folder:
            runs = []
            for run_id, scenario in (("c-1", "link-rotation"), ("c-2", "link-coc"), ("c-3", "link-rotation")):
                run_dir, meta = write_run(Path(folder), run_id, {"pixel6": PIXEL6, "ip15": IP15})
                (run_dir / "run.json").write_text(json.dumps(dict(meta, scenario=scenario)))
                for alias in ("pixel6", "ip15"):
                    (run_dir / f"{alias}.jsonl").write_text('{"t_ms":9,"event":"done","result":"pass","failures":[]}\n')
                runs.append(run_dir)

            with mock.patch.object(lab_config, "EVIDENCE", Path(folder) / "evidence"):
                record = lab_evidence.evidence(runs, "link-layer", KEY, "2026-12-08")

            title = (record / "README.md").read_text().splitlines()[0]
            self.assertEqual("# Lab record `link-layer`: `link-rotation`, `link-coc`", title)

    def test_a_mesh_line_record_lists_latency_per_hop_count_and_each_phones_node_id(self):
        devices = {"pixel6": PIXEL6, "ip15": IP15, "nothing2": PIXEL6, "ip12mini": IP15}
        with tempfile.TemporaryDirectory() as folder:
            run_dir, meta = write_run(Path(folder), "l-1", devices)
            (run_dir / "run.json").write_text(json.dumps(dict(meta, scenario="mesh-line-unicast")))
            for position, alias in enumerate(devices):
                rows = [{"t_ms": 1, "event": "line", "position": position, "node_id": f"node-{position}"},
                        {"t_ms": 2, "event": "status", "status": "Delivered", "hops": 1, "latency_ms": 100 * (position + 1)},
                        {"t_ms": 9, "event": "done", "result": "pass", "failures": []}]
                (run_dir / f"{alias}.jsonl").write_text("\n".join(json.dumps(row) for row in rows) + "\n")

            with mock.patch.object(lab_config, "EVIDENCE", Path(folder) / "evidence"):
                record = lab_evidence.evidence([run_dir], None, KEY, "2026-12-09")

            readme = (record / "README.md").read_text()
            for field in ("| 1 | 4 | 200 | 400 |", "- `nothing2`: position=2 sent=0 received=0",
                          "| `ip12mini` | `node-3` | same |", "android-android-ios-ios"):
                self.assertIn(field, readme)

if __name__ == "__main__":
    unittest.main()

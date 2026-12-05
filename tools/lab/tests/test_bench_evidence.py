"""Unit tests for tools/lab/bench_evidence.py: python3 -m unittest discover -s tools/lab/tests"""

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import bench_evidence  # noqa: E402


def records(scale=1, vectors=None):
    rows = [{"event": "start"},
            {"event": "bench", "operation": "x25519-keypair", "median_ns": 40_000 * scale, "p95_ns": 50_000 * scale},
            {"event": "bench", "operation": "blake2b-2048", "median_ns": 3_500, "p95_ns": 4_000},
            {"event": "handshake", "pattern": "xxhfs", "side": "initiator", "median_ns": 800_000 * scale,
             "p95_ns": 912_345 * scale, "sent_bytes": 2_500}]
    return rows + ([vectors] if vectors else [])


class TableTest(unittest.TestCase):
    def test_the_table_lists_each_phone_beside_the_se2016_baseline(self):
        table = bench_evidence.table({"p10lite": records(2), "se2016": records()})

        self.assertIn("| Operation | `p10lite` | `se2016` | SE 2016 prior |", table)
        self.assertIn("| `x25519-keypair` | 80.0 / 100.0 | 40.0 / 50.0 | 42.92 |", table)
        self.assertIn("| `blake2b-2048` | 3.5 / 4.0 | 3.5 / 4.0 | – |", table)
        self.assertIn("| `xxhfs` initiator | 1600.0 / 1824.7 | 800.0 / 912.3 | 790 / 900 |", table)

    def test_a_phone_without_an_operation_shows_a_dash(self):
        table = bench_evidence.table({"p10lite": records()[:2], "se2016": records()})

        self.assertIn("| `blake2b-2048` | – | 3.5 / 4.0 | – |", table)


class VectorLinesTest(unittest.TestCase):
    def test_each_phone_reports_its_vector_result(self):
        passed = {"event": "vectors", "result": "pass", "files": ["vectors/handshake-hfs.json: 4 valid"]}
        failed = {"event": "vectors", "result": "fail", "message": "not embedded: [vectors/absent.json]"}

        lines = bench_evidence.vector_lines({"a": records(vectors=passed), "b": records(vectors=failed), "c": records()})

        self.assertEqual(["- `a`: pass (vectors/handshake-hfs.json: 4 valid)",
                          "- `b`: fail (not embedded: [vectors/absent.json])",
                          "- `c`: missing (no vectors record)"], lines.split("\n"))


if __name__ == "__main__":
    unittest.main()

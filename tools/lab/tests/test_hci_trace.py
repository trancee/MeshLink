"""Unit tests for tools/lab/hci_trace.py: python3 -m unittest discover -s tools/lab/tests"""

import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import hci_trace  # noqa: E402

NEEDLE = b"direct-message run=r-1"


def report(folder, logs, mode="full"):
    path = Path(folder) / "bugreport.zip"
    properties = f"[persist.bluetooth.btsnooplogmode]: [{mode}]\n" if mode is not None else ""
    with zipfile.ZipFile(path, "w") as archive:
        archive.writestr("bugreport-oriole-2026-12-06.txt",
                         "direct-message run=r-1 in the dumpsys text does not count\n"
                         "------ SYSTEM PROPERTIES (getprop) ------\n"
                         f"[persist.bluetooth.btsmode]: [off]\n{properties}[ro.build.version.sdk]: [37]\n")
        for name, data in logs.items():
            archive.writestr(f"FS/data/misc/bluetooth/logs/{name}", data)
    return path


class SearchTest(unittest.TestCase):
    def test_the_search_reads_every_snoop_log_in_the_bugreport(self):
        with tempfile.TemporaryDirectory() as folder:
            path = report(folder, {"btsnoop_hci.log": b"\x00" * 10,
                                   "btsnoop_hci.log.last": b"..direct-message run=r-1 to=b.."})

            self.assertEqual({"logs": 2, "bytes": 41, "found": True, "mode": "full"}, hci_trace.search(path, NEEDLE))

    def test_a_bugreport_without_snoop_logs_finds_nothing(self):
        with tempfile.TemporaryDirectory() as folder:
            path = report(folder, {})

            self.assertEqual({"logs": 0, "bytes": 0, "found": False, "mode": "full"},
                             hci_trace.search(path, NEEDLE))

    def test_the_search_reads_the_snoop_mode_from_the_bugreport_properties(self):
        with tempfile.TemporaryDirectory() as folder:
            filtered = hci_trace.search(report(folder, {}, mode="filtered"), NEEDLE)
            (Path(folder) / "bugreport.zip").unlink()
            unset = hci_trace.search(report(folder, {}, mode=None), NEEDLE)

            self.assertEqual(("filtered", None), (filtered["mode"], unset["mode"]))

    def test_the_needle_is_the_lab_message_body(self):
        self.assertEqual(NEEDLE, hci_trace.needle("r-1"))


def trace(logs=1, found=False, mode="full"):
    return {"logs": logs, "bytes": 9 * logs, "found": found, "mode": mode}


class VerdictTest(unittest.TestCase):
    def test_secured_traces_must_hide_the_body_and_unsecured_ones_must_show_it(self):
        self.assertIsNone(hci_trace.failure("classical", trace(found=False)))
        self.assertIsNone(hci_trace.failure("unsecured", trace(found=True)))
        self.assertIn("cleartext", hci_trace.failure("post-quantum", trace(found=True)))
        self.assertIn("positive control", hci_trace.failure("unsecured", trace(found=False)))
        self.assertIn("no HCI snoop log", hci_trace.failure("classical", trace(logs=0, found=False)))

    def test_a_trace_counts_only_in_the_full_snoop_mode(self):
        self.assertIn("'filtered'", hci_trace.failure("classical", trace(found=False, mode="filtered")))
        self.assertIn("no snoop mode", hci_trace.failure("classical", trace(found=False, mode=None)))

    def test_a_readable_mode_other_than_full_stops_the_run_early(self):
        self.assertIsNone(hci_trace.mode_problem("pixel6", "full"))
        self.assertIn("'filtered'", hci_trace.mode_problem("pixel6", "filtered"))

    def test_an_unreadable_mode_is_left_to_the_bugreport(self):
        self.assertIsNone(hci_trace.mode_problem("pixel6", ""))


if __name__ == "__main__":
    unittest.main()

"""Tests of the `link-fragment-break` scenario's host side (ticket 140): its plan and result details."""

import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import lab_plan  # noqa: E402
import lab_results  # noqa: E402


class FragmentBreakTest(unittest.TestCase):
    def test_the_second_phone_of_a_fragment_break_run_withholds_its_credits_on_any_bearer(self):
        runs = lab_plan.plan(["pixel6", "ip12mini"], ["central", "peripheral"], "link-fragment-break", "classical",
                             "r", 420, bearer="gatt")

        self.assertNotIn("leaves=1", runs["pixel6"])
        self.assertIn("leaves=1", runs["ip12mini"])
        self.assertIn("bearer=gatt", runs["ip12mini"])
        self.assertEqual(420, lab_plan.DEFAULT_DURATIONS_S["link-fragment-break"])

    def test_each_phone_of_a_fragment_break_run_reports_its_summary(self):
        sender = [{"t_ms": 1, "event": "fragment_break", "role": "central", "switch_wakes": 1, "broke": True,
                   "resent_bytes": 40_000, "first_broadcast": "Queued-Expired"}]
        receiver = [{"t_ms": 1, "event": "fragment_break", "role": "peripheral", "wake_taken": 8,
                     "wake_records": 16, "broke_first": True, "first_broadcasts": 0, "second_broadcasts": 1}]

        self.assertEqual("switch_wakes=1 broke=True resent_bytes=40000 first_broadcast=Queued-Expired",
                         lab_results.details("link-fragment-break", sender))
        self.assertEqual("wake_taken=8 wake_records=16 broke_first=True first_broadcasts=0 second_broadcasts=1",
                         lab_results.details("link-fragment-break", receiver))


if __name__ == "__main__":
    unittest.main()

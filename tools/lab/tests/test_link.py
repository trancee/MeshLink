"""Tests of the link scenarios' host side (ticket 33): plans, cues, HCI trace checks and result details."""

import base64
import io
import struct
import subprocess
import sys
import tempfile
import unittest
import unittest.mock
import zipfile
import zlib
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

import lab  # noqa: E402
import lab_devices  # noqa: E402
import lab_plan  # noqa: E402
import lab_results  # noqa: E402
import link_trace  # noqa: E402
from lab_config import LabError  # noqa: E402

UTC_US = 1_800_000_000_000_000
HOUR_S = 3600


def fixed_random(size):
    return bytes(size)


def btsnoop(*records):
    """A btsnoop log of (UTC microseconds, received, packet) records."""
    out = io.BytesIO()
    out.write(link_trace.HEADER.pack(link_trace.MAGIC, 1, link_trace.HCI_UART_DATALINK))
    for timestamp, received, packet in records:
        out.write(link_trace.RECORD.pack(len(packet), len(packet), int(received), 0,
                                         timestamp + link_trace.EPOCH_DELTA_US))
        out.write(packet)
    return out.getvalue()


def btsnooz(*records):
    """A bugreport's btsnooz v2 summary of (UTC microseconds, btsnooz type, HCI packet without its H4 type)."""
    body, previous = io.BytesIO(), records[0][0]
    for timestamp, snooz_type, packet in records:
        body.write(struct.pack("<HHIB", len(packet) + 1, len(packet), timestamp - previous, snooz_type) + packet)
        previous = timestamp
    raw = struct.pack("<BQ", 2, records[-1][0]) + zlib.compress(body.getvalue())
    encoded = base64.b64encode(raw).decode()
    lines = "\n".join(encoded[index:index + 128] for index in range(0, len(encoded), 128))
    return f"--- BEGIN:BTSNOOP_LOG_SUMMARY ({len(raw)} bytes in) ---\n{lines}\n--- END:BTSNOOP_LOG_SUMMARY ---\n"


def command(opcode, parameters):
    return bytes([link_trace.COMMAND, opcode & 0xFF, opcode >> 8, len(parameters)]) + bytes(parameters)


def set_phy(all_phys=0, transmit=2, receive=2):
    return command(link_trace.LE_SET_PHY, [0x40, 0x00, all_phys, transmit, receive, 0x00, 0x00])


def extended_connect(phys):
    return command(link_trace.LE_EXTENDED_CREATE_CONNECTION, [0, 0, 1, 1, 2, 3, 4, 5, 6, phys])


def signaling(code, flags=0b10):
    """An ACL packet carrying one LE signaling command on connection handle 0x40."""
    l2cap = struct.pack("<HHBBH", 6, link_trace.LE_SIGNALING, code, 1, 2) + b"\0\0"
    return bytes([link_trace.ACL, 0x40, flags << 4]) + struct.pack("<H", len(l2cap)) + l2cap


class LinkPlanTest(unittest.TestCase):
    def test_link_scenarios_carry_bearer_expectation_and_the_leaver(self):
        coc = lab_plan.plan(["pixel6", "ip15"], None, "link-coc", "classical", "r", 180, expect="gatt")
        proximity = lab_plan.plan(["pixel6", "ip15"], None, "link-proximity", "classical", "r", 320)
        credit = lab_plan.plan(["pixel6", "ip15"], None, "link-credit", "classical", "r", 180)

        self.assertIn("expect=gatt", coc["pixel6"])
        self.assertNotIn("leaves=1", proximity["pixel6"])
        self.assertIn("leaves=1", proximity["ip15"])
        self.assertIn("bearer=gatt", credit["pixel6"])
        self.assertNotIn("bearer=gatt", coc["pixel6"])

    def test_the_second_phone_of_a_stop_run_is_the_stopper(self):
        stop = lab_plan.plan(["p10lite", "ip15"], ["central", "peripheral"], "link-stop", "post-quantum", "r", 1200,
                             bearer="gatt")

        self.assertNotIn("leaves=1", stop["p10lite"])
        self.assertIn("leaves=1", stop["ip15"])
        self.assertIn("bearer=gatt", stop["ip15"])
        self.assertEqual(1200, lab_plan.DEFAULT_DURATIONS_S["link-stop"])

    def test_the_second_phone_of_a_coc_interrupt_run_interrupts_on_any_bearer_only(self):
        interrupt = lab_plan.plan(["pixel6", "ip15"], ["central", "peripheral"], "link-coc-interrupt", "classical",
                                  "r", 900)

        self.assertNotIn("leaves=1", interrupt["pixel6"])
        self.assertIn("leaves=1", interrupt["ip15"])
        self.assertNotIn("bearer=gatt", interrupt["ip15"])
        with self.assertRaises(LabError):
            lab_plan.plan(["pixel6", "ip15"], None, "link-coc-interrupt", "classical", "r", 900, bearer="gatt")

    def test_the_second_phone_of_an_inbox_full_run_is_the_receiver_on_any_bearer(self):
        inbox = lab_plan.plan(["pixel6", "ip12mini"], ["central", "peripheral"], "inbox-full", "post-quantum", "r",
                              900, bearer="gatt")

        self.assertNotIn("leaves=1", inbox["pixel6"])
        self.assertIn("leaves=1", inbox["ip12mini"])
        self.assertIn("bearer=gatt", inbox["ip12mini"])
        self.assertEqual(1200, lab_plan.DEFAULT_DURATIONS_S["inbox-full"])

    def test_a_coc_interrupt_run_needs_coc_on_both_phones(self):
        self.assertIsNone(lab_plan.coc_problem("link-coc-interrupt", [None, 29]))
        self.assertIn("L2CAP CoC", lab_plan.coc_problem("link-coc-interrupt", [26, None]))
        self.assertIsNone(lab_plan.coc_problem("link-coc", [26, None]))

    def test_link_plans_refuse_a_bearer_or_expectation_where_it_does_not_belong(self):
        invalid = [
            ("direct-message", "gatt", None),
            ("link-credit", "any", None),
            ("link-coc", None, None),
            ("link-phy", None, "coc"),
        ]
        for scenario, bearer, expect in invalid:
            with self.subTest(scenario=scenario, bearer=bearer, expect=expect), self.assertRaises(LabError):
                lab_plan.plan(["pixel6", "ip15"], None, scenario, "classical", "r", 120, bearer=bearer,
                              expect=expect)

    def test_coc_is_expected_only_where_every_phone_opens_channels(self):
        self.assertEqual("coc", lab_plan.expected_bearer([None, 29]))
        self.assertEqual("gatt", lab_plan.expected_bearer([26, None]))

    def test_proximity_cues_announce_each_phase_and_the_leaver(self):
        cues = lab_plan.cues("link-proximity", ["pixel6", "ip15"])

        self.assertEqual([0, 80, 90, 170, 180, 270], [at_s for at_s, _ in cues])
        self.assertIn("ip15 stops", cues[-1][1])
        self.assertEqual([], lab_plan.cues("link-coc", ["pixel6", "ip15"]))

    def test_coc_interrupt_cues_are_automated_actions_not_printed_cues(self):
        self.assertEqual([], lab_plan.cues("link-coc-interrupt", ["pixel6", "ip15"]))

    def test_the_method_names_a_chosen_bearer(self):
        method = lab_plan.method("link-fragments", ["a", "b"], "classical", None, "r", build=True, bearer="gatt")

        self.assertIn("--bearer gatt", method)

    def test_a_run_without_duration_takes_the_scenario_default(self):
        args = lab.parser().parse_args(["run", "--scenario", "link-rekey", "--devices", "a,b", "--bearer", "gatt"])

        self.assertIsNone(args.duration)
        self.assertEqual("gatt", args.bearer)
        self.assertEqual(4200, lab_plan.DEFAULT_DURATIONS_S["link-rekey"])


class LinkTraceTest(unittest.TestCase):
    def test_the_window_keeps_utc_records_between_its_ends(self):
        data = btsnoop((UTC_US - 1, False, b"\x01"), (UTC_US, True, b"\x02"), (UTC_US + 10, False, b"\x03"))

        self.assertEqual([(True, b"\x02"), (False, b"\x03")], link_trace.window(data, UTC_US, UTC_US + 10))

    def test_a_log_that_is_not_h4_btsnoop_is_refused(self):
        with self.assertRaises(link_trace.TraceError):
            list(link_trace.packets(b"btsnoop\0" + struct.pack(">II", 1, 1001)))

    def test_only_host_commands_count(self):
        packets = [(False, set_phy()), (True, set_phy()), (False, b"\x01\x32")]

        self.assertEqual([(link_trace.LE_SET_PHY, bytes([0x40, 0, 0, 2, 2, 0, 0]))], link_trace.commands(packets))

    def test_an_api_29_central_must_ask_for_2m_both_ways_and_initiate_on_both_phys(self):
        cases = [
            (29, [set_phy(), extended_connect(0b011)], None),
            (36, [set_phy(), extended_connect(0b111)], None),
            (37, [set_phy(), extended_connect(0b001)], None),
            (29, [set_phy(transmit=1)], "no LE Set PHY asking for LE 2M both ways"),
            (29, [set_phy(all_phys=1)], "no LE Set PHY asking for LE 2M both ways"),
            (33, [set_phy(), extended_connect(0b001)],
             "an LE Extended Create Connection did not initiate on LE 1M and LE 2M"),
        ]
        for api, packets, failure in cases:
            with self.subTest(api=api, failure=failure):
                commands = link_trace.commands([(False, packet) for packet in packets])
                self.assertEqual(failure, link_trace.phy_failure(api, commands))

    def test_an_android_8_central_sends_no_phy_command(self):
        self.assertIsNone(link_trace.phy_failure(26, link_trace.commands([(False, extended_connect(1))])))
        self.assertEqual("API 26 sent PHY commands ['0x2032']",
                         link_trace.phy_failure(26, link_trace.commands([(False, set_phy())])))

    def test_coc_requests_count_first_fragments_on_the_signaling_channel_either_way(self):
        packets = [(False, signaling(0x14)), (True, signaling(0x17)), (False, signaling(0x14, flags=0b01)),
                   (False, signaling(0x15))]

        self.assertEqual(2, link_trace.coc_requests(packets))

    def test_coc_requests_match_links_or_none_on_gatt(self):
        self.assertIsNone(link_trace.coc_failure("coc", 2, 2))
        self.assertIsNone(link_trace.coc_failure("gatt", 2, 0))
        self.assertEqual("3 L2CAP CoC connection requests for 2 links, expected 2",
                         link_trace.coc_failure("coc", 2, 3))

    def test_read_takes_every_snoop_log_and_the_mode_from_a_bugreport(self):
        with tempfile.TemporaryDirectory() as folder:
            bugreport = Path(folder) / "bugreport.zip"
            with zipfile.ZipFile(bugreport, "w") as archive:
                archive.writestr("FS/data/misc/bluetooth/logs/btsnoop_hci.log", btsnoop((UTC_US, False, set_phy())))
                archive.writestr("FS/data/misc/bluetooth/logs/btsnoop_hci.log.last",
                                 btsnoop((UTC_US - 10_000_000, False, set_phy())))

            packets, logs, _, problem = link_trace.read(bugreport, UTC_US - 1, UTC_US + 1, UTC_US + 30_000_000,
                                                        HOUR_S)

        self.assertEqual(2, logs)
        self.assertEqual([(False, set_phy())], packets)
        self.assertIsNone(problem)

    def test_a_local_time_snoop_log_is_read_on_the_phones_clock(self):
        local_us = UTC_US + HOUR_S * 1_000_000
        with tempfile.TemporaryDirectory() as folder:
            bugreport = Path(folder) / "bugreport.zip"
            with zipfile.ZipFile(bugreport, "w") as archive:
                archive.writestr("FS/data/misc/bluetooth/logs/btsnoop_hci.log",
                                 btsnoop((local_us, False, set_phy()), (local_us + 20_000_000, False, b"\x01")))
                archive.writestr("FS/data/misc/bluetooth/logs/btsnoop_hci.log.last",
                                 btsnoop((UTC_US, False, signaling(0x14))))

            packets, logs, _, problem = link_trace.read(bugreport, UTC_US - 1, UTC_US + 1, UTC_US + 30_000_000,
                                                        HOUR_S)

        self.assertEqual(2, logs)
        self.assertEqual([(False, set_phy())], packets)
        self.assertIsNone(problem)

    def test_a_snoop_log_whose_newest_record_fits_neither_clock_fails_the_trace(self):
        with tempfile.TemporaryDirectory() as folder:
            bugreport = Path(folder) / "bugreport.zip"
            with zipfile.ZipFile(bugreport, "w") as archive:
                archive.writestr("FS/data/misc/bluetooth/logs/btsnoop_hci.log", btsnoop((UTC_US, False, set_phy())))

            packets, _, _, problem = link_trace.read(bugreport, UTC_US - 1, UTC_US + 1, UTC_US + 600_000_000,
                                                     HOUR_S)

        self.assertEqual([], packets)
        self.assertEqual("cannot tell the snoop clock: its newest record is neither UTC nor local time "
                         "within 120 s before the bugreport", problem)

    def test_snoop_logs_without_a_current_log_cannot_tell_their_clock(self):
        logs = {"FS/data/misc/bluetooth/logs/btsnoop_hci.log.last": btsnoop((UTC_US, False, set_phy()))}

        self.assertIsNone(link_trace.snoop_clock(logs, UTC_US, HOUR_S))
        self.assertEqual(0, link_trace.snoop_clock({}, UTC_US, HOUR_S))

    def test_the_utc_offset_reads_the_phones_date_zone(self):
        self.assertEqual(3600, lab_devices.utc_offset_seconds("+0100\n"))
        self.assertEqual(-(9 * 3600 + 30 * 60), lab_devices.utc_offset_seconds("-0930"))

    def test_read_falls_back_to_the_btsnooz_summary_of_an_android_8_bugreport(self):
        with tempfile.TemporaryDirectory() as folder:
            bugreport = Path(folder) / "bugreport.zip"
            summary = btsnooz((UTC_US - 5, 0x20, set_phy()[1:]), (UTC_US, 0x10, b"\x0e\x01"))
            with zipfile.ZipFile(bugreport, "w") as archive:
                archive.writestr("bugreport-p10lite.txt", "------ dumpsys ------\n" + summary + "done\n")

            packets, logs, _, problem = link_trace.read(bugreport, UTC_US - 10, UTC_US + 1, UTC_US, HOUR_S)

        self.assertEqual(1, logs)
        self.assertEqual([(False, set_phy()), (True, b"\x04\x0e\x01")], packets)
        self.assertIsNone(problem)

    def test_a_btsnooz_summary_that_starts_after_the_window_fails_the_trace(self):
        with tempfile.TemporaryDirectory() as folder:
            bugreport = Path(folder) / "bugreport.zip"
            with zipfile.ZipFile(bugreport, "w") as archive:
                archive.writestr("bugreport-p10lite.txt", btsnooz((UTC_US, 0x20, set_phy()[1:])))

            packets, _, _, problem = link_trace.read(bugreport, UTC_US - 3_000_000, UTC_US + 1, UTC_US, HOUR_S)

        self.assertEqual([(False, set_phy())], packets)
        self.assertEqual("the btsnooz buffer starts 3 s after the trace window does", problem)

    def test_the_result_line_follows_the_trace_lines_and_counts_them(self):
        text = "  p10lite    pass       role=central\nresult: pass"
        traces = ["  p10lite    hci trace: no LE Set PHY (1 logs, 9 B)"]

        self.assertEqual("  p10lite    pass       role=central\n  p10lite    hci trace: no LE Set PHY (1 logs, 9 B)\n"
                         "result: fail", lab.traced_summary(text, traces, passed=False))

    def test_the_coc_trace_counts_requests_against_the_opened_links(self):
        rows = [{"event": "bearer", "opened": 1}]

        self.assertIsNone(lab.trace_failure("link-coc", 33, "coc", rows, [(False, signaling(0x17))]))
        self.assertEqual("no bearer record", lab.trace_failure("link-coc", 33, "coc", [], []))

    def test_link_phy_traces_only_the_android_central(self):
        devices = [{"alias": "a", "platform": "android"}, {"alias": "b", "platform": "android"},
                   {"alias": "c", "platform": "ios"}]
        results = {"a": [{"event": "link", "role": "peripheral"}], "b": [{"event": "link", "role": "central"}],
                   "c": []}

        self.assertEqual(["a", "b"], [device["alias"] for device in lab.traced_devices("link-phy", devices, True)])
        self.assertEqual(["b"], [device["alias"] for device in lab.traced_devices("link-phy", devices, True, results)])
        self.assertEqual([], lab.traced_devices("link-phy", devices, False, results))


class LinkDetailTest(unittest.TestCase):
    def test_fragments_report_bearer_busy_replies_and_throughput(self):
        rows = [
            {"t_ms": 1000, "event": "send", "seq": 0, "bytes": 1000},
            {"t_ms": 1500, "event": "status", "seq": 0, "status": "Delivered", "bytes": 1000},
            {"t_ms": 2000, "event": "status", "seq": 1, "status": "Read", "bytes": 3000},
            {"t_ms": 2100, "event": "status", "seq": 2, "status": "Failed", "bytes": 9000},
            {"t_ms": 3000, "event": "bearer", "bearer": "Gatt", "role": "central"},
            {"t_ms": 3001, "event": "busy", "count": 2, "role": "central"},
        ]

        self.assertEqual("bearer=Gatt busy=2 throughput_bps=4000", lab_results.details("link-fragments", rows))

    def test_rekey_reports_when_the_counts_rose(self):
        rows = [{"t_ms": 30_000, "event": "rekey", "sent": 0, "received": 0},
                {"t_ms": 60_400, "event": "rekey", "sent": 1, "received": 0},
                {"t_ms": 70_000, "event": "rekey", "sent": 1, "received": 0},
                {"t_ms": 90_000, "event": "rekey", "sent": 1, "received": 1}]

        self.assertEqual("rekeys_at_s=[60, 90]", lab_results.details("link-rekey", rows))

    def test_the_last_summary_record_counts(self):
        rows = [{"t_ms": 1, "event": "credits", "granted": 8, "notifications": 0},
                {"t_ms": 2, "event": "credits", "granted": 24, "notifications": 20}]

        self.assertEqual("granted=24 notifications=20", lab_results.details("link-credit", rows))
        self.assertEqual("", lab_results.details("direct-message", rows))

    def test_proximity_reports_phase_medians_buckets_and_when_the_peer_left(self):
        rows = [{"t_ms": 1, "event": "phases", "rssi": ["-61.7", "-69.5", "-83.6"],
                 "buckets": ["Near", "Near", "Far"]},
                {"t_ms": 2, "event": "peer_left", "after_ms": 12_000}]

        self.assertEqual("rssi=['-61.7', '-69.5', '-83.6'] buckets=['Near', 'Near', 'Far'] peer_left_after_ms=12000",
                         lab_results.details("link-proximity", rows))


class InterruptDetailsTest(unittest.TestCase):
    def test_the_interrupter_reports_its_cycles_and_both_phones_their_channels_at_the_check(self):
        rows = [{"t_ms": 1, "event": "interrupt_cycle", "interruption": "drop", "open_at_interrupt": 0,
                 "cleared_ms": 120, "relinked_after_ms": 9_000},
                {"t_ms": 2, "event": "interrupt_cycle", "interruption": "stop", "open_at_interrupt": 1,
                 "cleared_ms": 1_400, "relinked_after_ms": 21_000},
                {"t_ms": 3, "event": "channels_check", "open": 1, "published": 0}]

        self.assertEqual("cycles=2 drops=1 before_channel=1 slowest_clear_ms=1400 slowest_relink_ms=21000 channels=1/0",
                         lab_results.details("link-coc-interrupt", rows))
        self.assertEqual("channels=1/1", lab_results.details(
            "link-coc-interrupt", [{"t_ms": 1, "event": "channels_check", "open": 1, "published": 1}]))


class InboxDetailsTest(unittest.TestCase):
    def test_the_sender_reports_its_deliveries_and_slowest_early_and_late_cycle(self):
        rows = [{"t_ms": 1, "event": "warm_up", "status": "Delivered"},
                {"t_ms": 2, "event": "fill_cycle", "cycle": 0, "early": True, "delivered": 65, "slowest_ms": 5_555},
                {"t_ms": 3, "event": "fill_cycle", "cycle": 1, "early": False, "delivered": 65, "slowest_ms": 15_050},
                {"t_ms": 4, "event": "fill_cycle", "cycle": 2, "early": True, "delivered": 64, "slowest_ms": None}]

        self.assertEqual("warm_up=Delivered fills=3 delivered=194/195 slowest_early_ms=5555 slowest_late_ms=15050",
                         lab_results.details("inbox-full", rows))

    def test_the_receiver_reports_its_refusals_and_waits_per_drain_and_the_messages_taken(self):
        rows = [{"t_ms": 1, "event": "drain_cycle", "cycle": 0, "early": True, "refusals": 1, "waited_ms": 3,
                 "taken": 65},
                {"t_ms": 2, "event": "drain_cycle", "cycle": 1, "early": False, "refusals": 1, "waited_ms": 20_000,
                 "taken": 65}]

        self.assertEqual("drains=2 refusals=[1, 1] waited_ms=[3, 20000] taken=130",
                         lab_results.details("inbox-full", rows))


class StopDetailsTest(unittest.TestCase):
    def test_a_stopper_reports_its_cycles_and_slowest_stop_and_relink(self):
        rows = [{"t_ms": 1, "event": "stop_cycle", "cycle": 0, "cancelled": True, "stop_ms": 5_200,
                 "running": True, "relinked_after_ms": 9_000},
                {"t_ms": 2, "event": "stop_cycle", "cycle": 1, "cancelled": False, "stop_ms": 1_100,
                 "running": True, "relinked_after_ms": 21_000},
                {"t_ms": 3, "event": "stop_cycle", "cycle": 2, "cancelled": False, "stop_ms": None,
                 "running": False, "relinked_after_ms": None}]

        self.assertEqual("cycles=3 cancelled=1 slowest_stop_ms=5200 slowest_relink_ms=21000 never_stopped=1",
                         lab_results.details("link-stop", rows))
        self.assertEqual("", lab_results.details("link-stop", [{"t_ms": 1, "event": "load"}]))


class WaitTest(unittest.TestCase):
    class FakeLab:
        def __init__(self, done_after):
            self.done_after, self.polls = done_after, {}

        def fetch(self, device, run_id, destination):
            polls = self.polls[device["alias"]] = self.polls.get(device["alias"], 0) + 1
            done = '{"event":"done","result":"pass"}\n' if polls >= self.done_after[device["alias"]] else ""
            destination.write_text('{"event":"start"}\n' + done)
            return True

    def test_every_phone_is_polled_each_cycle_and_cues_print_on_time(self):
        now = [0.0]
        printed = []
        fake = self.FakeLab({"a": 3, "b": 1})
        devices = [{"alias": "a"}, {"alias": "b"}]

        def sleep(seconds):
            now[0] += seconds

        with tempfile.TemporaryDirectory() as folder, unittest.mock.patch.object(lab, "log", printed.append):
            results = lab.wait(fake, devices, "r", Path(folder), 100, [(0, "first"), (5, "second")], 0,
                               clock=lambda: now[0], sleep=sleep)

        self.assertEqual({"a": 3, "b": 1}, fake.polls)
        self.assertEqual(["cue: first", "cue: second"], printed)
        self.assertEqual("pass", lab_results.outcome(results["a"])[0])

    def test_the_deadline_ends_the_wait_for_a_silent_phone(self):
        now = [0.0]
        fake = self.FakeLab({"a": 10**6})

        def sleep(seconds):
            now[0] += seconds

        with tempfile.TemporaryDirectory() as folder:
            results = lab.wait(fake, [{"alias": "a"}], "r", Path(folder), 30, [], 0, clock=lambda: now[0], sleep=sleep)

        self.assertEqual("incomplete", lab_results.outcome(results["a"])[0])
        self.assertEqual(5, fake.polls["a"])

    def test_a_poll_whose_copy_times_out_is_retried_next_cycle(self):
        now = [0.0]
        printed = []
        fake = self.FakeLab({"a": 3})
        fetch = fake.fetch

        def stalling(device, run_id, destination):
            if fake.polls.get(device["alias"]) == 1:
                fake.polls[device["alias"]] += 1
                raise subprocess.TimeoutExpired(["xcrun", "devicectl"], 120)
            return fetch(device, run_id, destination)

        fake.fetch = stalling

        def sleep(seconds):
            now[0] += seconds

        with tempfile.TemporaryDirectory() as folder, unittest.mock.patch.object(lab, "log", printed.append):
            results = lab.wait(fake, [{"alias": "a"}], "r", Path(folder), 100, [], 0, clock=lambda: now[0], sleep=sleep)

        self.assertEqual("pass", lab_results.outcome(results["a"])[0])
        self.assertEqual(["a: copying the results timed out after 120 s; polling again"], printed)


class HeldResultsTest(unittest.TestCase):
    class FakeLab:
        def __init__(self, files):
            self.files = files

        def fetch(self, device, run_id, destination):
            return (device["alias"], run_id) in self.files

    def test_a_phone_holding_an_earlier_attempt_of_the_run_id_is_named(self):
        fake = self.FakeLab({("b", "r-whoami")})
        devices = [{"alias": "a"}, {"alias": "b"}]

        held = lab.held_results(fake, devices, ["r", "r-whoami"])

        self.assertEqual(["b"], held)

    def test_phones_without_the_run_id_hold_nothing(self):
        held = lab.held_results(self.FakeLab(set()), [{"alias": "a"}], ["r"])

        self.assertEqual([], held)


class StaleBuildsTest(unittest.TestCase):
    def test_an_app_built_at_another_commit_or_never_stamped_is_named(self):
        stamps = {"a": "c1", "b": "c0", "c": None}
        devices = [{"alias": "a"}, {"alias": "b"}, {"alias": "c"}]

        stale = lab.stale_builds(devices, "c1", lambda device: stamps[device["alias"]])

        self.assertEqual(["b", "c"], stale)


if __name__ == "__main__":
    unittest.main()

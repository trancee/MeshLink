"""HCI trace checks of the link scenarios (ticket 33): the PHY requests of `link-phy` and the L2CAP CoC
connection requests of `link-coc`, read from the btsnoop logs of an Android phone's bugreport.

A btsnoop log is a 16-byte header (`btsnoop\\0`, version 1, datalink 1002 for H4) and records of original
length, included length, flags, drops (4 bytes each, big-endian) and a timestamp (8 bytes), in microseconds
since year 0 on the UTC clock (AOSP `snoop_logger.cc`, and `btsnoop.cc` up to Android 9). Flags bit 0 is
set for packets the controller sent to the host. An H4 packet starts with its type: 0x01 command, 0x02 ACL.
"""

import base64
import struct
import zipfile
import zlib

import hci_trace

MAGIC = b"btsnoop\0"
HCI_UART_DATALINK = 1002
HEADER = struct.Struct(">8sII")
RECORD = struct.Struct(">IIIIq")
EPOCH_DELTA_US = 0x00DCDDB30F2F8000
COMMAND = 0x01
ACL = 0x02
EVENT = 0x04
CONTINUATION = 0b01
LE_SET_DEFAULT_PHY = 0x2031
LE_SET_PHY = 0x2032
LE_EXTENDED_CREATE_CONNECTION = 0x2043
PHY_1M = 0x01
PHY_2M = 0x02
# The initiating PHYs byte of LE Extended Create Connection follows the filter policy, the two address
# types and the 6-byte peer address; LE Set PHY's all, TX and RX PHYs bytes follow the 2-byte handle.
INITIATING_PHYS = 9
SET_PHY_ALL, SET_PHY_TRANSMIT, SET_PHY_RECEIVE = 2, 3, 4
LE_SIGNALING = 0x0005
CREDIT_BASED_CONNECTION_REQUESTS = (0x14, 0x17)
# MeshLink asks for LE 2M from API 29 (`AndroidRadio.le2M`) and connects through
# BluetoothGattConnectionSettings, without an initiating PHY mask, from API 37 (`AndroidGatt.connect`).
PHY_API = 29
CONNECTION_SETTINGS_API = 37
SUMMARY_BEGIN = b"--- BEGIN:BTSNOOP_LOG_SUMMARY"
SUMMARY_END = b"--- END:BTSNOOP_LOG_SUMMARY"
SNOOZ_VERSION = 2
SNOOZ_HEADER = struct.Struct("<BQ")
SNOOZ_RECORD = struct.Struct("<HHIB")
# btsnooz types (AOSP `btsnooz.py`): events and ACL in, commands and ACL out, mapped to H4 packet types.
SNOOZ_H4 = {0x10: EVENT, 0x11: ACL, 0x20: COMMAND, 0x21: ACL}
SNOOZ_RECEIVED = (0x10, 0x11)


class TraceError(Exception):
    """A btsnoop log can't be read."""


def packets(data):
    """Yields each record of the btsnoop log `data` as (UTC microseconds since 1970, sent by the controller,
    packet bytes)."""
    if len(data) < HEADER.size:
        raise TraceError("btsnoop log shorter than its header")
    magic, _, datalink = HEADER.unpack_from(data)
    if magic != MAGIC or datalink != HCI_UART_DATALINK:
        raise TraceError(f"not an H4 btsnoop log (datalink {datalink})")
    offset = HEADER.size
    while offset + RECORD.size <= len(data):
        _, included, flags, _, timestamp = RECORD.unpack_from(data, offset)
        offset += RECORD.size
        yield timestamp - EPOCH_DELTA_US, bool(flags & 1), data[offset:offset + included]
        offset += included


def window(data, start_us, end_us):
    """The packets of `data` from `start_us` to `end_us`, UTC microseconds since 1970."""
    return [(received, packet) for timestamp, received, packet in packets(data) if start_us <= timestamp <= end_us]


def commands(packets_):
    """The (opcode, parameters) of every HCI command the host sent among `packets_`."""
    out = []
    for received, packet in packets_:
        if not received and len(packet) >= 4 and packet[0] == COMMAND:
            out.append((packet[1] | packet[2] << 8, packet[4:4 + packet[3]]))
    return out


def coc_requests(packets_):
    """How many L2CAP credit-based connection requests crossed the link among `packets_`, either way."""
    count = 0
    for _, packet in packets_:
        if len(packet) < 10 or packet[0] != ACL or (packet[2] >> 4) & 0b11 == CONTINUATION:
            continue
        channel = packet[7] | packet[8] << 8
        count += channel == LE_SIGNALING and packet[9] in CREDIT_BASED_CONNECTION_REQUESTS
    return count


def phy_failure(api, commands_):
    """Why an Android central's PHY commands break the spec, or `None`. From API 29, with LE 2M support,
    it asks for LE 2M both ways (`GattCentralLink`); before, it sends no PHY preference at all. On API 26
    to 36 it connects initiating on LE 1M and LE 2M (`LegacyGatt`): a controller that connects with LE
    Extended Create Connection must carry both; one that uses the legacy command can't."""
    if api < PHY_API:
        sent = sorted({opcode for opcode, _ in commands_ if opcode in (LE_SET_DEFAULT_PHY, LE_SET_PHY)})
        return f"API {api} sent PHY commands {[hex(opcode) for opcode in sent]}" if sent else None
    set_phy = [parameters for opcode, parameters in commands_ if opcode == LE_SET_PHY and len(parameters) > SET_PHY_RECEIVE]
    if not any(parameters[SET_PHY_ALL] == 0 and parameters[SET_PHY_TRANSMIT] & PHY_2M and parameters[SET_PHY_RECEIVE] & PHY_2M
               for parameters in set_phy):
        return "no LE Set PHY asking for LE 2M both ways"
    connects = [parameters for opcode, parameters in commands_
                if opcode == LE_EXTENDED_CREATE_CONNECTION and len(parameters) > INITIATING_PHYS]
    if api < CONNECTION_SETTINGS_API and any(parameters[INITIATING_PHYS] & (PHY_1M | PHY_2M) != PHY_1M | PHY_2M
                                             for parameters in connects):
        return "an LE Extended Create Connection did not initiate on LE 1M and LE 2M"
    return None


def coc_failure(expect, links, requests):
    """Why the CoC connection requests don't match the links: one per link where both phones open CoC
    channels, none where the link stays on GATT."""
    wanted = links if expect == "coc" else 0
    return None if requests == wanted else f"{requests} L2CAP CoC connection requests for {links} links, expected {wanted}"


def read(bugreport, start_us, end_us):
    """The packets of every btsnoop log in the `bugreport` zip within the window, the number of logs, the snoop
    mode, and why the trace can't cover the window or `None`. Android 8 keeps no btsnoop file in its bugreport;
    its btsnooz summary stands in for one."""
    found, logs, mode, summary = [], 0, None, None
    with zipfile.ZipFile(bugreport) as archive:
        for name in archive.namelist():
            if hci_trace.SNOOP_LOG.search(name):
                logs += 1
                found += window(archive.read(name), start_us, end_us)
            elif hci_trace.MAIN_TEXT.match(name):
                mode = hci_trace.read_mode(archive, name) or mode
                summary = summary or btsnooz_summary(archive, name)
    if logs or summary is None:
        return found, logs, mode, None
    records = list(btsnooz_packets(summary))
    found = [(received, packet) for timestamp, received, packet in records if start_us <= timestamp <= end_us]
    late_s = (records[0][0] - start_us) // 1_000_000 if records else None
    problem = f"the btsnooz buffer starts {late_s} s after the trace window does" if late_s and late_s > 0 else None
    return found, 1, mode, problem


def btsnooz_summary(archive, name):
    """The decoded BTSNOOP_LOG_SUMMARY section of the bugreport text `name` in `archive`, or `None`."""
    lines, inside = [], False
    with archive.open(name) as text:
        for line in text:
            if line.startswith(SUMMARY_END) and inside:
                return base64.b64decode(b"".join(lines))
            if inside:
                lines.append(line.strip())
            inside = inside or line.startswith(SUMMARY_BEGIN)
    return None


def btsnooz_packets(summary):
    """Yields each record of a btsnooz v2 `summary` (AOSP `btif_debug_btsnoop.cc`, Android 8 and 9) as (UTC
    microseconds since 1970, sent by the controller, H4 packet). The summary is a version byte, the last
    record's gettimeofday timestamp and the deflated records: length (with the type byte), original length,
    time since the previous record (both microseconds despite AOSP's `_ms` names) and a btsnooz type. The ring
    buffer cuts ACL packets to 14 bytes."""
    version, last_us = SNOOZ_HEADER.unpack_from(summary)
    if version != SNOOZ_VERSION:
        raise TraceError(f"btsnooz version {version}, expected {SNOOZ_VERSION}")
    body, offset, records = zlib.decompress(summary[SNOOZ_HEADER.size:]), 0, []
    while offset + SNOOZ_RECORD.size <= len(body):
        length, _, delta_us, snooz_type = SNOOZ_RECORD.unpack_from(body, offset)
        offset += SNOOZ_RECORD.size
        records.append((delta_us, snooz_type, body[offset:offset + length - 1]))
        offset += length - 1
    timestamp, out = last_us, []
    for delta_us, snooz_type, packet in reversed(records):
        out.append((timestamp, snooz_type in SNOOZ_RECEIVED, bytes([SNOOZ_H4[snooz_type]]) + packet))
        timestamp -= delta_us
    return reversed(out)

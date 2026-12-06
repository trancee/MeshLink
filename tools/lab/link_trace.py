"""HCI trace checks of the link scenarios (ticket 33): the PHY requests of `link-phy` and the L2CAP CoC
connection requests of `link-coc`, read from the btsnoop logs of an Android phone's bugreport.

A btsnoop log is a 16-byte header (`btsnoop\\0`, version 1, datalink 1002 for H4) and records of original
length, included length, flags, drops (4 bytes each, big-endian) and a timestamp (8 bytes), in microseconds
since year 0 on the UTC clock (AOSP `snoop_logger.cc`, and `btsnoop.cc` up to Android 9). Flags bit 0 is
set for packets the controller sent to the host. An H4 packet starts with its type: 0x01 command, 0x02 ACL.
"""

import struct
import zipfile

import hci_trace

MAGIC = b"btsnoop\0"
HCI_UART_DATALINK = 1002
HEADER = struct.Struct(">8sII")
RECORD = struct.Struct(">IIIIq")
EPOCH_DELTA_US = 0x00DCDDB30F2F8000
COMMAND = 0x01
ACL = 0x02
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
    """The packets of every btsnoop log in the `bugreport` zip within the window, and the snoop mode."""
    found, logs, mode = [], 0, None
    with zipfile.ZipFile(bugreport) as archive:
        for name in archive.namelist():
            if hci_trace.SNOOP_LOG.search(name):
                logs += 1
                found += window(archive.read(name), start_us, end_us)
            elif hci_trace.MAIN_TEXT.match(name):
                mode = hci_trace.read_mode(archive, name) or mode
    return found, logs, mode

"""Reference codec and derivations for MeshLink protocol 1 tier-1 vectors.

Python 3 standard library only. Shared by gen_vectors.py and check_spec.py.
The normative text is docs/spec/*.md; this module mirrors it so that the
vectors can be generated and re-checked. Data files in docs/spec/data are
authoritative for numbers and codes; this module loads them.
"""

import hashlib
import hmac
import json
import os
import struct

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SPEC = os.path.join(ROOT, "docs", "spec")
DATA = os.path.join(SPEC, "data")
VECTORS = os.path.join(SPEC, "vectors")


def load_data(name):
    with open(os.path.join(DATA, name), encoding="utf-8") as file:
        return json.load(file)


def _limits():
    return {entry["name"]: entry["value"] for entry in load_data("limits.json")["entries"]}


def _domains():
    return {entry["purpose"]: entry["string"] for entry in load_data("domain-strings.json")["entries"]}


LIMITS = _limits()
DOMAINS = _domains()


def limit(name):
    return LIMITS[name]


# ---------------------------------------------------------------------------
# Derivations (README "Derivation rules", D-01)
# ---------------------------------------------------------------------------


def domain_string(purpose):
    """Encoded domain string: u8 length || ASCII bytes."""
    encoded = DOMAINS[purpose].encode("ascii")
    if not 1 <= len(encoded) <= 255:
        raise ValueError("domain string length")
    return bytes([len(encoded)]) + encoded


def u8(value):
    return struct.pack(">B", value)


def u16(value):
    return struct.pack(">H", value)


def u32(value):
    return struct.pack(">I", value)


def u64(value):
    return struct.pack(">Q", value)


def domain_hash(purpose, *parts, key=b"", out=32):
    """BLAKE2b-256 over DS || parts, optionally keyed, truncated to `out` bytes."""
    digest = hashlib.blake2b(domain_string(purpose) + b"".join(parts), digest_size=32, key=key).digest()
    return digest[:out]


def hkdf(input_key_material, salt, purpose, context=b"", length=32):
    """HKDF-SHA-256 (RFC 5869) with info = DS || context."""
    if not salt:
        salt = bytes(32)
    pseudorandom_key = hmac.new(salt, input_key_material, hashlib.sha256).digest()
    info = domain_string(purpose) + context
    output_key_material, block, counter = b"", b"", 1
    while len(output_key_material) < length:
        block = hmac.new(pseudorandom_key, block + info + bytes([counter]), hashlib.sha256).digest()
        output_key_material += block
        counter += 1
    return output_key_material[:length]


def epoch_of(unix_seconds):
    return unix_seconds // limit("epoch-length")


def node_id(ed25519_public_key):
    return domain_hash("node-id", ed25519_public_key)


def mesh_id_digest(mesh_id, profile):
    encoded = mesh_id.encode("utf-8")
    if not limit("mesh-id-min-length") <= len(encoded) <= limit("mesh-id-max-length"):
        raise ValueError("mesh id length")
    return domain_hash("mesh-id", u16(len(encoded)), encoded, u8(profile))


def mesh_tag_key(digest, mesh_key=None):
    if mesh_key is None:
        return digest
    return hkdf(mesh_key, digest, "mesh-tag-key")


def mesh_tag(tag_key, epoch):
    return domain_hash("mesh-tag", u32(epoch), key=tag_key, out=4)


def mesh_psk(mesh_key, digest):
    return hkdf(mesh_key, digest, "mesh-psk")


def resolvable_tag(resolving_key, epoch):
    return domain_hash("resolvable-tag", u32(epoch), key=resolving_key, out=8)


def public_tag(x25519_public_key, epoch):
    return domain_hash("public-tag", x25519_public_key, u32(epoch), out=8)


def unsecured_tag(node_id, epoch):
    return domain_hash("unsecured-tag", node_id, u32(epoch), out=8)


def conversation_secret(seed, initiator_node_id, responder_node_id):
    return hkdf(seed, b"", "conversation", initiator_node_id + responder_node_id)


def conversation_tag(secret, direction, epoch):
    return domain_hash("conversation-tag", u8(direction), u32(epoch), key=secret, out=8)


def lookup_tag(salt, node_id):
    return domain_hash("lookup-tag", salt, node_id, out=8)


def tombstone_commitment(k):
    return domain_hash("tombstone", k, out=16)


def lookup_reply_key(shared, salt, tag, requester_ephemeral, responder_ephemeral):
    return hkdf(shared, salt + tag, "lookup-reply", requester_ephemeral + responder_ephemeral)


def link_prologue(versions, selected, profile, digest):
    return domain_string("link-prologue") + u8(len(versions)) + bytes(versions) + u8(selected) + u8(profile) + digest


def e2e_prologue(version, profile):
    return domain_string("e2e-prologue") + u8(version) + u8(profile)


def certificate_signing_input(body):
    return domain_string("certificate") + body


def broadcast_signing_input(frame_without_signature):
    # Excludes the hop limit (byte 1), which relays change.
    return domain_string("broadcast") + frame_without_signature[:1] + frame_without_signature[2:]


def hpke_info(sender_static_key, recipient_node_id):
    return domain_string("hpke-first-message") + sender_static_key + recipient_node_id


# ---------------------------------------------------------------------------
# Generic codec (README "Conventions")
# ---------------------------------------------------------------------------


class DecodeError(Exception):
    """Raised with one of the error codes listed in vectors/README.md."""

    def __init__(self, code):
        super().__init__(code)
        self.code = code


def hex_code(code):
    return "0x%02X" % code


def _tlv_registry():
    registry = {}
    for entry in load_data("tlv-types.json")["entries"]:
        registry[(entry["context"], int(entry["code"], 16))] = entry
    return registry


TLVS = _tlv_registry()


class Reader:
    def __init__(self, data):
        self.data = data
        self.position = 0

    def take(self, count):
        if self.position + count > len(self.data):
            raise DecodeError("truncated")
        chunk = self.data[self.position:self.position + count]
        self.position += count
        return chunk

    def rest(self):
        remaining = self.data[self.position:]
        self.position = len(self.data)
        return remaining

    def left(self):
        return len(self.data) - self.position


INT_SIZES = {"u8": 1, "u16": 2, "u32": 4, "u64": 8}


def _check_range(value, minimum, maximum):
    if (minimum is not None and value < minimum) or (maximum is not None and value > maximum):
        raise DecodeError("out-of-range")


def decode_tlvs(reader, context, placement=None):
    """Decodes TLVs of [context]; in [placement], a registered TLV not placed there counts as unknown."""
    out, last = [], -1
    while reader.left():
        type_code = reader.take(1)[0]
        length = struct.unpack(">H", reader.take(2))[0]
        value = reader.take(length)
        if type_code <= last:
            raise DecodeError("tlv-order")
        last = type_code
        entry = TLVS.get((context, type_code))
        if entry is not None and placement is not None and placement not in entry["placements"]:
            entry = None
        if entry is None:
            if type_code & 0x80:
                raise DecodeError("unknown-critical-tlv")
        elif entry["length"] is not None and length != entry["length"]:
            raise DecodeError("tlv-length")
        out.append({"type": hex_code(type_code), "value": value.hex()})
    return out


def encode_tlvs(items):
    encoded = b""
    for item in items:
        value = bytes.fromhex(item["value"])
        encoded += u8(int(item["type"], 16)) + u16(len(value)) + value
    return encoded


def decode_fields(reader, fields):
    out = {}
    for field in fields:
        field_type, name = field[0], field[1]
        if field_type in INT_SIZES:
            value = int.from_bytes(reader.take(INT_SIZES[field_type]), "big")
            _check_range(value, field[2] if len(field) > 2 else None, field[3] if len(field) > 3 else None)
            out[name] = value
        elif field_type == "bytes":
            out[name] = reader.take(field[2]).hex()
        elif field_type == "vbytes":
            count = int.from_bytes(reader.take(field[2]), "big")
            _check_range(count, field[3], field[4])
            out[name] = reader.take(count).hex()
        elif field_type == "rest":
            value = reader.rest()
            _check_range(len(value), field[2], field[3])
            out[name] = value.hex()
        elif field_type == "list":
            count = int.from_bytes(reader.take(field[2]), "big")
            _check_range(count, field[3], field[4])
            out[name] = [decode_fields(reader, field[5]) for _ in range(count)]
        elif field_type == "tlvs":
            out[name] = decode_tlvs(reader, field[2])
        elif field_type == "tlvblock":
            count = struct.unpack(">H", reader.take(2))[0]
            out[name] = decode_tlvs(Reader(reader.take(count)), field[2], field[3] if len(field) > 3 else None)
        elif field_type == "union":
            kind = reader.take(1)[0]
            if kind not in field[2]:
                raise DecodeError("unknown-kind")
            variant = decode_fields(reader, field[2][kind])
            out[name] = dict({"kind": hex_code(kind)}, **variant)
        else:
            raise AssertionError(field_type)
    return out


def encode_fields(values, fields):
    encoded = b""
    for field in fields:
        field_type, name = field[0], field[1]
        value = values[name]
        if field_type in INT_SIZES:
            encoded += int(value).to_bytes(INT_SIZES[field_type], "big")
        elif field_type == "bytes":
            encoded += bytes.fromhex(value)
        elif field_type == "vbytes":
            raw = bytes.fromhex(value)
            encoded += len(raw).to_bytes(field[2], "big") + raw
        elif field_type == "rest":
            encoded += bytes.fromhex(value)
        elif field_type == "list":
            encoded += len(value).to_bytes(field[2], "big") + b"".join(encode_fields(item, field[5]) for item in value)
        elif field_type == "tlvs":
            encoded += encode_tlvs(value)
        elif field_type == "tlvblock":
            block = encode_tlvs(value)
            encoded += u16(len(block)) + block
        elif field_type == "union":
            kind = int(value["kind"], 16)
            encoded += u8(kind) + encode_fields(value, field[2][kind])
        else:
            raise AssertionError(field_type)
    return encoded


# ---------------------------------------------------------------------------
# Layouts (link.md, routing.md, end-to-end.md, discovery.md, identity.md)
# ---------------------------------------------------------------------------

ID8 = [("bytes", "id", 8)]
MESSAGE_ID = [("bytes", "message_id", 12)]
TOMBSTONE = [("bytes", "message_id", 12), ("bytes", "k", 16)]


def _frame_types():
    out = {}
    for entry in load_data("frame-types.json")["entries"]:
        out[int(entry["code"], 16)] = entry
    return out


FRAME_TYPES = _frame_types()


def _frame_type(name):
    for code, entry in FRAME_TYPES.items():
        if entry["name"] == name:
            return code
    raise KeyError(name)


def _containers(kinds, payload_max):
    frame_max = limit("frame-max")
    all_kinds = {
        0x01: [("vbytes", "noise_message", 4, 1, frame_max)],
        0x02: [("vbytes", "noise_message", 4, 1, frame_max)],
        0x03: [("u64", "nonce"), ("vbytes", "ciphertext", 4, 17, frame_max)],
        0x04: [("bytes", "sender_node_id", 32), ("vbytes", "plaintext", 4, 0, payload_max)],
        0x05: [("bytes", "origin_key", 32), ("vbytes", "payload", 2, 0, payload_max),
               ("bytes", "signature", 64)],
    }
    return {kind: all_kinds[kind] for kind in kinds}


UNICAST_HEADER = [("u8", "hop_limit", 1, 255), ("u8", "attempt"), ("bytes", "message_id", 12), ("u32", "expiry"),
                  ("bytes", "destination_tag", 8), ("bytes", "source_tag", 8)]
FLOOD_HEADER = [("u8", "hop_limit", 1, 255), ("bytes", "message_id", 12), ("u32", "expiry")]


def frame_layouts():
    frame_max = limit("frame-max")
    record_body_max = limit("record-body-max")
    return {
        _frame_type("FRAGMENT"): [("u8", "stream_id"), ("u16", "index"), ("rest", "data", 1, record_body_max - 4)],
        _frame_type("HANDSHAKE"): [("u8", "version", 1, 255), ("u8", "step", 1, 3),
                           ("rest", "noise_message", 1, limit("handshake-message-max"))],
        _frame_type("PLAIN_HELLO"): [("u8", "version", 1, 255), ("u8", "profile", 0, 0),
                             ("bytes", "mesh_id_digest", 32), ("bytes", "node_id", 32)],
        _frame_type("CLOSE"): [("u8", "reason")],
        _frame_type("REKEY"): [],
        _frame_type("BUSY"): [("u8", "stream_id"), ("u8", "reason")],
        _frame_type("NEIGHBOR_LIST"): [("bytes", "own_id", 8), ("bytes", "next_id", 8),
                               ("list", "neighbors", 1, 0, limit("neighbor-list-max"), ID8)],
        _frame_type("SHUFFLE"): [("list", "entries", 1, 1, limit("shuffle-entries-max"), ID8)],
        _frame_type("SHUFFLE_REPLY"): [("list", "entries", 1, 0, limit("shuffle-entries-max"), ID8)],
        _frame_type("CATCH_UP"): [
            ("list", "offered", 2, 0, limit("catch-up-offered-max"), MESSAGE_ID),
            ("list", "held", 2, 0, limit("catch-up-held-max"),
             [("bytes", "message_id", 12), ("bytes", "destination_tag", 8)]),
            ("list", "tombstones", 2, 0, limit("catch-up-tombstones-max"), TOMBSTONE)],
        _frame_type("IHAVE"): [("list", "message_ids", 1, 1, limit("ihave-ids-max"), MESSAGE_ID)],
        _frame_type("GRAFT"): [("bytes", "message_id", 12)],
        _frame_type("PRUNE"): [],
        _frame_type("RESOLVING_KEY_UPDATE"): [("bytes", "resolving_key", 32), ("u32", "not_after")],
        _frame_type("BEARER_SWITCH"): [],
        _frame_type("CREDIT"): [("u16", "credits", 1, None)],
        _frame_type("MESSAGE"): UNICAST_HEADER + [
            ("bytes", "commitment", 16),
            ("union", "container", _containers([1, 3, 4], frame_max))],
        _frame_type("DELIVERY_RECEIPT"): UNICAST_HEADER + [
            ("list", "tombstones", 1, 1, limit("receipt-batch-max"), TOMBSTONE),
            ("union", "container", _containers([2, 3, 4], frame_max))],
        _frame_type("READ_RECEIPT"): UNICAST_HEADER + [("union", "container", _containers([1, 3, 4], frame_max))],
        _frame_type("NOT_TAKEN"): UNICAST_HEADER + [("union", "container", _containers([3], frame_max))],
        _frame_type("ROUTE_REPLY"): UNICAST_HEADER + [
            ("bytes", "target_tag", 8), ("u32", "target_sequence", 1, None), ("u8", "hop_count")],
        _frame_type("LOOKUP_REPLY"): UNICAST_HEADER + [
            ("bytes", "ephemeral_key", 32),
            ("vbytes", "sealed_certificate", 2, limit("certificate-classical-length") + 16,
             limit("certificate-post-quantum-length") + 16)],
        _frame_type("BROADCAST"): FLOOD_HEADER + [
            ("union", "container", _containers([4, 5], limit("broadcast-payload-max")))],
        _frame_type("ROUTE_REQUEST"): FLOOD_HEADER + [
            ("bytes", "target_tag", 8), ("bytes", "origin_tag", 8),
            ("u32", "origin_sequence", 1, None), ("u32", "target_sequence"), ("u8", "hop_count")],
        _frame_type("LOOKUP_REQUEST"): FLOOD_HEADER + [
            ("bytes", "salt", 8), ("bytes", "lookup_tag", 8), ("bytes", "ephemeral_key", 32)],
    }


FRAMES = frame_layouts()


def frame_class(code):
    if 0x01 <= code <= 0x3F:
        return "link-local"
    if 0x40 <= code <= 0x7F:
        return "unicast"
    if 0x80 <= code <= 0xBF:
        return "flood"
    return "reserved"


def decode_frame(data):
    """Returns (fields, result). result is "valid" or "acceptable" (unknown routed type)."""
    if not data:
        raise DecodeError("truncated")
    reader = Reader(data)
    type_code = reader.take(1)[0]
    category = frame_class(type_code)
    if category == "reserved":
        raise DecodeError("reserved-type")
    if type_code in FRAMES:
        out = {"type": hex_code(type_code)}
        out.update(decode_fields(reader, FRAMES[type_code]))
        result = "valid"
    elif category == "link-local":
        raise DecodeError("unknown-type")
    else:
        header = UNICAST_HEADER if category == "unicast" else FLOOD_HEADER
        out = {"type": hex_code(type_code)}
        out.update(decode_fields(reader, header + [("rest", "body", 0, None)]))
        result = "acceptable"
    if reader.left():
        raise DecodeError("trailing-bytes")
    if len(data) > limit("frame-max"):
        raise DecodeError("too-long")
    return out, result


def encode_frame(fields):
    type_code = int(fields["type"], 16)
    if type_code in FRAMES:
        layout = FRAMES[type_code]
    else:
        header = UNICAST_HEADER if frame_class(type_code) == "unicast" else FLOOD_HEADER
        layout = header + [("rest", "body", 0, None)]
    return u8(type_code) + encode_fields(fields, layout)


def decode_record(data):
    reader = Reader(data)
    out = decode_fields(reader, [("vbytes", "body", 2, limit("record-body-min"), limit("record-body-max"))])
    if reader.left():
        raise DecodeError("trailing-bytes")
    return out


def encode_record(fields):
    body = bytes.fromhex(fields["body"])
    return u16(len(body)) + body


def decode_advertisement(data):
    if len(data) != limit("advertisement-length"):
        raise DecodeError("bad-length")
    layout = data[0] >> 5
    if layout != limit("advertisement-layout-version"):
        raise DecodeError("unknown-version")
    flags = data[0] & 0x1F
    out = {"layout_version": layout, "flags": flags, "mesh_tag": data[1:5].hex(),
           "resolvable_tag": data[5:13].hex(), "random": data[13:16].hex()}
    return out, ("acceptable" if flags & ~ADVERTISEMENT_KNOWN_FLAGS else "valid")


def _advertisement_known_flags():
    mask = 0
    for entry in load_data("codes.json")["entries"]:
        if entry["registry"] == "advertisement-flag":
            mask |= 1 << int(entry["code"], 16)
    return mask


ADVERTISEMENT_KNOWN_FLAGS = _advertisement_known_flags()


def encode_advertisement(fields):
    return (u8((fields["layout_version"] << 5) | fields["flags"]) + bytes.fromhex(fields["mesh_tag"])
            + bytes.fromhex(fields["resolvable_tag"]) + bytes.fromhex(fields["random"]))


CAPABILITY = [("list", "versions", 1, 1, limit("versions-max"), [("u8", "version", 1, 255)]),
              ("tlvs", "extensions", "capability")]


def decode_capability(data):
    if len(data) > limit("capability-record-max"):
        raise DecodeError("too-long")
    out = decode_fields(Reader(data), CAPABILITY)
    versions = [entry["version"] for entry in out["versions"]]
    if any(earlier <= later for earlier, later in zip(versions, versions[1:])):
        raise DecodeError("version-order")
    return out


def encode_capability(fields):
    return encode_fields(fields, CAPABILITY)


CERTIFICATE_KEYS = [("bytes", "ed25519_key", 32), ("bytes", "x25519_key", 32)]
CERTIFICATE_TAIL = [("u32", "not_before"), ("u32", "not_after"), ("bytes", "signature", 64)]
CERTIFICATE_PROFILES = {0x01: CERTIFICATE_KEYS + CERTIFICATE_TAIL,
                 0x02: CERTIFICATE_KEYS + [("bytes", "xwing_key", 1216)] + CERTIFICATE_TAIL}


def decode_certificate(data):
    reader = Reader(data)
    version = reader.take(1)[0]
    if version != limit("certificate-version"):
        raise DecodeError("unknown-version")
    profile = reader.take(1)[0]
    if profile not in CERTIFICATE_PROFILES:
        raise DecodeError("unknown-kind")
    out = {"version": version, "profile": hex_code(profile)}
    out.update(decode_fields(reader, CERTIFICATE_PROFILES[profile]))
    if reader.left():
        raise DecodeError("trailing-bytes")
    span = out["not_after"] - out["not_before"]
    if span <= 0 or span > limit("certificate-validity-max"):
        raise DecodeError("out-of-range")
    return out


def encode_certificate(fields):
    profile = int(fields["profile"], 16)
    return u8(fields["version"]) + u8(profile) + encode_fields(fields, CERTIFICATE_PROFILES[profile])


def decode_handshake_payload(data):
    return {"tlvs": decode_tlvs(Reader(data), "handshake")}


def encode_handshake_payload(fields):
    return encode_tlvs(fields["tlvs"])


INNER = {
    "message": [("bytes", "message_id", 12), ("u32", "expiry"), ("bytes", "k", 16),
                ("tlvblock", "extensions", "e2e"), ("rest", "payload", 0, limit("unicast-payload-max"))],
    "receipt": [("bytes", "message_id", 12), ("u32", "expiry"), ("tlvblock", "extensions", "e2e")],
}


def placement_content(placement):
    """The content ("message" or "receipt") and whether it is secured, of a placement like "MESSAGE 0x01"."""
    frame, kind = placement.split()
    return ("message" if frame == "MESSAGE" else "receipt"), kind != "0x04"


def decode_inner(data, placement):
    content, secured = placement_content(placement)
    reader = Reader(data)
    length = struct.unpack(">I", reader.take(4))[0]
    body = reader.take(length)
    padding = reader.rest()
    block = limit("padding-block")
    if secured:
        if len(data) % block or len(padding) >= block or any(padding):
            raise DecodeError("bad-padding")
    elif padding:
        raise DecodeError("bad-padding")
    content_reader = Reader(body)
    out = decode_fields(content_reader, [field + (placement,) if field[0] == "tlvblock" else field for field in INNER[content]])
    if content_reader.left():
        raise DecodeError("trailing-bytes")
    return out


def encode_inner(fields, placement):
    content, secured = placement_content(placement)
    body = encode_fields(fields, INNER[content])
    encoded = u32(len(body)) + body
    if secured:
        encoded += bytes(-len(encoded) % limit("padding-block"))
    return encoded

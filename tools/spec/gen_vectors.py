#!/usr/bin/env python3
"""Generate MeshLink protocol 1 tier-1 test vectors into docs/spec/vectors.

Python 3 standard library only. Deterministic: every byte comes from fixed
labels, so a rerun produces identical files. Signatures, public keys and
ciphertexts in layout vectors are placeholders: those vectors test framing only.
"""

import hashlib
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import mlspec  # noqa: E402

PLACEHOLDER = "Placeholder"


def deterministic_bytes(label, length):
    """Deterministic pseudo-random bytes for a label (SHA-256 counter mode)."""
    output, counter = b"", 0
    while len(output) < length:
        output += hashlib.sha256(("MeshLink spec vectors|%s|%d" % (label, counter)).encode()).digest()
        counter += 1
    return output[:length]


def deterministic_hex(label, length):
    return deterministic_bytes(label, length).hex()


class File:
    def __init__(self, name, algorithm, kind, notes):
        self.name, self.algorithm, self.kind, self.notes = name, algorithm, kind, notes
        self.groups = []
        self.count = 0

    def group(self, **attributes):
        group = dict(attributes)
        group["tests"] = []
        self.groups.append(group)
        return group

    def add(self, group, comment, result, flags=(), **fields):
        self.count += 1
        test = {"tcId": self.count, "comment": comment, "flags": list(flags), "result": result}
        test.update(fields)
        group["tests"].append(test)

    def write(self):
        schema = self.name.replace(".json", ".schema.json")
        document = {"$schema": "./" + schema, "algorithm": self.algorithm,
               "schema": schema, "generatorVersion": "1",
               "numberOfTests": self.count, "notes": self.notes,
               "testGroups": self.groups}
        _dump(os.path.join(mlspec.VECTORS, self.name), document)
        _dump(os.path.join(mlspec.VECTORS, schema), vector_schema(self.kind, self.name))


def _dump(path, document):
    with open(path, "w", encoding="utf-8") as file:
        json.dump(document, file, indent=2, sort_keys=False)
        file.write("\n")


HEX = {"type": "string", "pattern": "^([0-9a-f]{2})*$"}


def vector_schema(kind, name):
    base = {
        "tcId": {"type": "integer", "minimum": 1},
        "comment": {"type": "string"},
        "flags": {"type": "array", "items": {"type": "string"}},
        "result": {"enum": ["valid", "invalid", "acceptable"]},
    }
    if kind == "derivation":
        test = {"type": "object", "required": ["tcId", "comment", "flags", "result", "inputs", "output"],
                "properties": dict(base, inputs={"type": "object"}, output=HEX),
                "additionalProperties": False}
        group = {"type": "object", "required": ["derivation", "tests"],
                 "properties": {"derivation": {"type": "string"}, "domain": {"type": "string"},
                                "tests": {"type": "array", "items": test}},
                 "additionalProperties": False}
    else:
        test = {"type": "object", "required": ["tcId", "comment", "flags", "result", "encoded"],
                "properties": dict(base, encoded=HEX, decoded={"type": "object"}, error={"type": "string"}),
                "additionalProperties": False}
        group = {"type": "object", "required": ["layout", "tests"],
                 "properties": {"layout": {"type": "string"}, "placement": {"type": "string"},
                                "tests": {"type": "array", "items": test}},
                 "additionalProperties": False}
    return {
        "$schema": "https://json-schema.org/draft/2020-12/schema",
        "$id": name.replace(".json", ".schema.json"),
        "title": "MeshLink protocol 1 test vectors: " + name,
        "type": "object",
        "required": ["algorithm", "schema", "generatorVersion", "numberOfTests", "notes", "testGroups"],
        "properties": {
            "$schema": {"type": "string"},
            "algorithm": {"type": "string"},
            "schema": {"type": "string"},
            "generatorVersion": {"type": "string"},
            "numberOfTests": {"type": "integer", "minimum": 1},
            "notes": {"type": "object"},
            "testGroups": {"type": "array", "minItems": 1, "items": group},
        },
        "additionalProperties": False,
    }


# ---------------------------------------------------------------------------
# Layout helpers: expected outcomes are cross-checked against the reference codec
# ---------------------------------------------------------------------------


def _decode(layout, data, group):
    if layout == "frame":
        return mlspec.decode_frame(data)
    if layout == "record":
        return mlspec.decode_record(data), "valid"
    if layout == "advertisement":
        return mlspec.decode_advertisement(data)
    if layout == "capability":
        return mlspec.decode_capability(data), "valid"
    if layout == "certificate":
        return mlspec.decode_certificate(data), "valid"
    if layout == "handshake-payload":
        return mlspec.decode_handshake_payload(data), "valid"
    if layout.startswith("inner-"):
        return mlspec.decode_inner(data, group["placement"]), "valid"
    raise AssertionError(layout)


def outcome(layout, data, group):
    try:
        fields, result = _decode(layout, data, group)
        return result, fields, None
    except mlspec.DecodeError as error:
        return "invalid", None, error.code


def add_ok(file, group, comment, data, flags=(), expect="valid"):
    result, fields, error = outcome(group["layout"], data, group)
    assert result == expect, (comment, result, error)
    file.add(group, comment, result, flags, encoded=data.hex(), decoded=fields)
    return data


def add_bad(file, group, comment, data, error, flags=()):
    result, _, actual_error = outcome(group["layout"], data, group)
    assert result == "invalid" and actual_error == error, (comment, result, actual_error, error)
    file.add(group, comment, "invalid", flags, encoded=data.hex(), error=error)


def auto_mutations(file, group, name, data):
    """Truncated and trailing-byte variants, added only where they are invalid."""
    result, _, error = outcome(group["layout"], data[:-1], group)
    if result == "invalid" and error == "truncated":
        add_bad(file, group, name + ": last byte missing", data[:-1], "truncated", ["Truncated"])
    result, _, error = outcome(group["layout"], data + b"\x00", group)
    if result == "invalid" and error == "trailing-bytes":
        add_bad(file, group, name + ": one trailing byte", data + b"\x00", "trailing-bytes", ["TrailingBytes"])


# ---------------------------------------------------------------------------
# Derivations
# ---------------------------------------------------------------------------


def gen_derivations():
    file = File("derivations.json", "MeshLink/1 derivations", "derivation",
             {"Derivation": "Hash-only derivations; recomputable with BLAKE2b and HKDF-SHA-256."})
    epochs = [mlspec.epoch_of(1798761600), mlspec.epoch_of(1798761600) + 1, 0]

    group = file.group(derivation="epoch")
    for unix_seconds in (0, 299, 300, 1798761600, 4294967295):
        file.add(group, "unix %d" % unix_seconds, "valid", inputs={"unix_seconds": unix_seconds}, output=mlspec.u32(mlspec.epoch_of(unix_seconds)).hex())

    group = file.group(derivation="node-id", domain=mlspec.DOMAINS["node-id"])
    for index in range(3):
        public_key = deterministic_bytes("ed25519-pk-%d" % index, 32)
        file.add(group, "Ed25519 key %d (placeholder bytes)" % index, "valid", inputs={"ed25519_key": public_key.hex()},
              output=mlspec.node_id(public_key).hex())

    group = file.group(derivation="mesh-id-digest", domain=mlspec.DOMAINS["mesh-id"])
    for mesh_id, profile in (("Festival", 1), ("Festival", 2), ("a", 0), ("Ünïcödé mesh", 1), ("x" * 64, 2)):
        file.add(group, "mesh id %r profile %d" % (mesh_id if len(mesh_id) < 20 else mesh_id[:8] + "...", profile), "valid",
              inputs={"mesh_id_utf8": mesh_id.encode().hex(), "profile": profile},
              output=mlspec.mesh_id_digest(mesh_id, profile).hex())

    group = file.group(derivation="mesh-tag-key", domain=mlspec.DOMAINS["mesh-tag-key"])
    for index in range(2):
        digest = mlspec.mesh_id_digest("Field team %d" % index, 1)
        mesh_key = deterministic_bytes("mesh-key-%d" % index, 32)
        file.add(group, "gated mesh %d" % index, "valid", inputs={"mesh_key": mesh_key.hex(), "mesh_id_digest": digest.hex()},
              output=mlspec.mesh_tag_key(digest, mesh_key).hex())

    group = file.group(derivation="mesh-tag", domain=mlspec.DOMAINS["mesh-tag"])
    digest = mlspec.mesh_id_digest("Festival", 1)
    for epoch in epochs:
        file.add(group, "open mesh, key = mesh id digest, epoch %d" % epoch, "valid",
              inputs={"tag_key": digest.hex(), "epoch": epoch}, output=mlspec.mesh_tag(digest, epoch).hex())
    tag_key = mlspec.mesh_tag_key(mlspec.mesh_id_digest("Field team 0", 1), deterministic_bytes("mesh-key-0", 32))
    for epoch in epochs[:2]:
        file.add(group, "gated mesh, derived tag key, epoch %d" % epoch, "valid",
              inputs={"tag_key": tag_key.hex(), "epoch": epoch}, output=mlspec.mesh_tag(tag_key, epoch).hex())

    group = file.group(derivation="mesh-psk", domain=mlspec.DOMAINS["mesh-psk"])
    for index in range(2):
        digest = mlspec.mesh_id_digest("Field team %d" % index, 1 + index)
        mesh_key = deterministic_bytes("mesh-key-%d" % index, 32)
        file.add(group, "gated mesh %d" % index, "valid", inputs={"mesh_key": mesh_key.hex(), "mesh_id_digest": digest.hex()},
              output=mlspec.mesh_psk(mesh_key, digest).hex())

    group = file.group(derivation="resolvable-tag", domain=mlspec.DOMAINS["resolvable-tag"])
    resolving_key = deterministic_bytes("resolving-key", 32)
    for epoch in epochs:
        file.add(group, "epoch %d" % epoch, "valid", inputs={"resolving_key": resolving_key.hex(), "epoch": epoch},
              output=mlspec.resolvable_tag(resolving_key, epoch).hex())

    group = file.group(derivation="public-tag", domain=mlspec.DOMAINS["public-tag"])
    x25519_key = deterministic_bytes("x25519-pk-0", 32)
    for epoch in epochs:
        file.add(group, "epoch %d (placeholder X25519 key)" % epoch, "valid", inputs={"x25519_key": x25519_key.hex(), "epoch": epoch},
              output=mlspec.public_tag(x25519_key, epoch).hex())

    group = file.group(derivation="unsecured-tag", domain=mlspec.DOMAINS["unsecured-tag"])
    node_id = mlspec.node_id(deterministic_bytes("ed25519-pk-0", 32))
    for epoch in epochs:
        file.add(group, "epoch %d" % epoch, "valid", inputs={"node_id": node_id.hex(), "epoch": epoch},
              output=mlspec.unsecured_tag(node_id, epoch).hex())

    group = file.group(derivation="conversation-secret", domain=mlspec.DOMAINS["conversation"])
    initiator_node_id, responder_node_id = mlspec.node_id(deterministic_bytes("ed25519-pk-0", 32)), mlspec.node_id(deterministic_bytes("ed25519-pk-1", 32))
    seed = deterministic_bytes("conversation-seed", 32)
    file.add(group, "initiator 0, responder 1", "valid",
          inputs={"seed": seed.hex(), "initiator_node_id": initiator_node_id.hex(), "responder_node_id": responder_node_id.hex()},
          output=mlspec.conversation_secret(seed, initiator_node_id, responder_node_id).hex())
    file.add(group, "roles swapped give a different secret", "valid",
          inputs={"seed": seed.hex(), "initiator_node_id": responder_node_id.hex(), "responder_node_id": initiator_node_id.hex()},
          output=mlspec.conversation_secret(seed, responder_node_id, initiator_node_id).hex())

    group = file.group(derivation="conversation-tag", domain=mlspec.DOMAINS["conversation-tag"])
    secret = mlspec.conversation_secret(seed, initiator_node_id, responder_node_id)
    for direction in (1, 2):
        for epoch in epochs[:2]:
            file.add(group, "direction %d epoch %d" % (direction, epoch), "valid",
                  inputs={"conversation_secret": secret.hex(), "direction": direction, "epoch": epoch},
                  output=mlspec.conversation_tag(secret, direction, epoch).hex())

    group = file.group(derivation="lookup-tag", domain=mlspec.DOMAINS["lookup-tag"])
    for index in range(3):
        salt = deterministic_bytes("lookup-salt-%d" % index, 8)
        file.add(group, "salt %d" % index, "valid", inputs={"salt": salt.hex(), "node_id": node_id.hex()},
              output=mlspec.lookup_tag(salt, node_id).hex())

    group = file.group(derivation="tombstone-commitment", domain=mlspec.DOMAINS["tombstone"])
    for index in range(3):
        k = deterministic_bytes("tombstone-k-%d" % index, 16)
        file.add(group, "k %d" % index, "valid", inputs={"k": k.hex()}, output=mlspec.tombstone_commitment(k).hex())

    group = file.group(derivation="lookup-reply-key", domain=mlspec.DOMAINS["lookup-reply"])
    salt = deterministic_bytes("lookup-salt-0", 8)
    tag = mlspec.lookup_tag(salt, node_id)
    shared_secret, requester_ephemeral, responder_ephemeral = deterministic_bytes("x25519-shared", 32), deterministic_bytes("eph-req", 32), deterministic_bytes("eph-resp", 32)
    file.add(group, "HKDF step only; shared secret is placeholder bytes", "valid", [PLACEHOLDER],
          inputs={"shared_secret": shared_secret.hex(), "salt": salt.hex(), "lookup_tag": tag.hex(),
                  "requester_ephemeral": requester_ephemeral.hex(), "responder_ephemeral": responder_ephemeral.hex()},
          output=mlspec.lookup_reply_key(shared_secret, salt, tag, requester_ephemeral, responder_ephemeral).hex())

    group = file.group(derivation="link-prologue", domain=mlspec.DOMAINS["link-prologue"])
    for versions, selected, profile, mesh_id in (([1], 1, 1, "Festival"), ([2, 1], 1, 2, "Field team 0")):
        digest = mlspec.mesh_id_digest(mesh_id, profile)
        file.add(group, "versions %s selected %d profile %d" % (versions, selected, profile), "valid",
              inputs={"versions": versions, "selected": selected, "profile": profile, "mesh_id_digest": digest.hex()},
              output=mlspec.link_prologue(versions, selected, profile, digest).hex())

    group = file.group(derivation="e2e-prologue", domain=mlspec.DOMAINS["e2e-prologue"])
    for profile in (1, 2):
        file.add(group, "profile %d" % profile, "valid", inputs={"version": 1, "profile": profile},
              output=mlspec.e2e_prologue(1, profile).hex())

    group = file.group(derivation="hpke-info", domain=mlspec.DOMAINS["hpke-first-message"])
    file.add(group, "sender 0 to recipient 1", "valid",
          inputs={"sender_static_key": deterministic_hex("x25519-pk-0", 32), "recipient_node_id": responder_node_id.hex()},
          output=mlspec.hpke_info(deterministic_bytes("x25519-pk-0", 32), responder_node_id).hex())

    group = file.group(derivation="certificate-signing-input", domain=mlspec.DOMAINS["certificate"])
    body = sample_certificate(1)[:-64]
    file.add(group, "classical certificate body (placeholder keys)", "valid", [PLACEHOLDER],
          inputs={"certificate_without_signature": body.hex()},
          output=mlspec.certificate_signing_input(body).hex())

    group = file.group(derivation="broadcast-signing-input", domain=mlspec.DOMAINS["broadcast"])
    frame = sample_broadcast_signed()[:-64]
    file.add(group, "signed broadcast without signature; hop limit byte removed", "valid", [PLACEHOLDER],
          inputs={"frame_without_signature": frame.hex()},
          output=mlspec.broadcast_signing_input(frame).hex())
    file.write()
    return file


# ---------------------------------------------------------------------------
# Sample values
# ---------------------------------------------------------------------------

EXPIRY = 1798762200
MESSAGE_IDS = [deterministic_bytes("message-id-%d" % index, 12).hex() for index in range(8)]
TAG = [deterministic_bytes("tag-%d" % index, 8).hex() for index in range(8)]


def sample_certificate(profile, not_before=1798761600, span=86400):
    fields = {"version": 1, "profile": mlspec.hex_code(profile),
         "ed25519_key": deterministic_hex("ed25519-pk-0", 32), "x25519_key": deterministic_hex("x25519-pk-0", 32),
         "not_before": not_before, "not_after": not_before + span, "signature": deterministic_hex("placeholder-signature", 64)}
    if profile == 2:
        fields["xwing_key"] = deterministic_hex("xwing-pk-0", 1216)
    return mlspec.encode_certificate(fields)


def unicast_header(type_code, **overrides):
    fields = {"type": mlspec.hex_code(type_code), "hop_limit": 255, "attempt": 0, "message_id": MESSAGE_IDS[0], "expiry": EXPIRY,
         "destination_tag": TAG[0], "source_tag": TAG[1]}
    fields.update(overrides)
    return fields


def flood_header(type_code, **overrides):
    fields = {"type": mlspec.hex_code(type_code), "hop_limit": 64, "message_id": MESSAGE_IDS[1], "expiry": EXPIRY}
    fields.update(overrides)
    return fields


def sample_broadcast_signed():
    return mlspec.encode_frame(flood_header(0x80, container={
        "kind": "0x05", "origin_key": deterministic_hex("ed25519-pk-0", 32), "payload": b"Water at gate 3".hex(),
        "signature": deterministic_hex("placeholder-signature", 64)}))


# ---------------------------------------------------------------------------
# Layout files
# ---------------------------------------------------------------------------


def gen_records():
    file = File("records.json", "MeshLink/1 link record", "layout",
             {"Framing": "Body bytes are placeholders; in secured profiles they are Noise transport messages."})
    group = file.group(layout="record")
    for length in (1, 16, 1024):
        add_ok(file, group, "body of %d B" % length, mlspec.u16(length) + deterministic_bytes("record-%d" % length, length), ["Framing"])
    add_bad(file, group, "zero length", mlspec.u16(0), "out-of-range", ["BadLength"])
    add_bad(file, group, "length 1,025 exceeds the record cap", mlspec.u16(1025) + bytes(1025), "out-of-range", ["BadLength"])
    add_bad(file, group, "length says 16, body has 15", mlspec.u16(16) + bytes(15), "truncated", ["Truncated"])
    add_bad(file, group, "length field cut", b"\x00", "truncated", ["Truncated"])
    add_bad(file, group, "one byte after the body", mlspec.u16(2) + b"\x01\x02\x03", "trailing-bytes", ["TrailingBytes"])
    file.write()
    return file


def gen_advertisement():
    file = File("advertisement.json", "MeshLink/1 advertisement payload", "layout", {})
    group = file.group(layout="advertisement")
    base = {"layout_version": 1, "flags": 0, "mesh_tag": deterministic_hex("adv-mesh", 4),
            "resolvable_tag": deterministic_hex("adv-res", 8), "random": deterministic_hex("adv-rand", 3)}
    for flags, comment in ((0, "no flags"), (1, "COC_AVAILABLE"), (2, "PHY_2M"), (3, "COC_AVAILABLE and PHY_2M")):
        add_ok(file, group, comment, mlspec.encode_advertisement(dict(base, flags=flags)))
    add_ok(file, group, "reserved flag bit 4 set: ignored", mlspec.encode_advertisement(dict(base, flags=0x13)),
           ["ReservedBits"], expect="acceptable")
    good = mlspec.encode_advertisement(base)
    add_bad(file, group, "15 B", good[:15], "bad-length", ["BadLength"])
    add_bad(file, group, "17 B", good + b"\x00", "bad-length", ["BadLength"])
    for layout_version in (0, 2, 7):
        add_bad(file, group, "layout version %d" % layout_version, mlspec.encode_advertisement(dict(base, layout_version=layout_version)),
                "unknown-version", ["UnknownVersion"])
    file.write()
    return file


def gen_capability():
    file = File("capability.json", "MeshLink/1 GATT capability record", "layout", {})
    group = file.group(layout="capability")
    psm = {"type": "0x01", "value": mlspec.u16(0x0081).hex()}
    advertisement = {"type": "0x02", "value": deterministic_hex("adv-full", 16)}
    add_ok(file, group, "version 1, no extensions", mlspec.encode_capability({"versions": [{"version": 1}], "extensions": []}))
    add_ok(file, group, "version 1, PSM and advertisement",
           mlspec.encode_capability({"versions": [{"version": 1}], "extensions": [psm, advertisement]}))
    add_ok(file, group, "versions 2 and 1, PSM",
           mlspec.encode_capability({"versions": [{"version": 2}, {"version": 1}], "extensions": [psm]}), ["Upgrade"])
    add_ok(file, group, "unknown non-critical TLV 0x7F is ignored",
           mlspec.encode_capability({"versions": [{"version": 1}], "extensions": [psm, {"type": "0x7F", "value": "00"}]}),
           ["UnknownTlv"])
    version_one = b"\x01\x01"
    add_bad(file, group, "zero versions", b"\x00", "out-of-range", ["BadLength"])
    add_bad(file, group, "nine versions", b"\x09" + bytes(range(9, 0, -1)), "out-of-range", ["BadLength"])
    add_bad(file, group, "version 0", b"\x01\x00", "out-of-range")
    add_bad(file, group, "versions ascending", b"\x02\x01\x02", "version-order")
    add_bad(file, group, "unknown critical TLV 0xF0", version_one + b"\xf0\x00\x00", "unknown-critical-tlv", ["UnknownTlv"])
    add_bad(file, group, "PSM with 3 B value", version_one + b"\x01\x00\x03\x00\x81\x00", "tlv-length", ["BadLength"])
    add_bad(file, group, "TLVs out of order", version_one + mlspec.encode_tlvs([advertisement, psm]), "tlv-order")
    add_bad(file, group, "duplicate TLV", version_one + mlspec.encode_tlvs([psm, psm]), "tlv-order")
    add_bad(file, group, "TLV value cut", version_one + b"\x01\x00\x02\x00", "truncated", ["Truncated"])
    add_bad(file, group, "record over 512 B", version_one + mlspec.encode_tlvs([{"type": "0x7F", "value": "00" * 520}]), "too-long",
            ["BadLength"])
    file.write()
    return file


def gen_certificate():
    file = File("certificate.json", "MeshLink/1 identity certificate layout", "layout",
             {PLACEHOLDER: "Keys and signatures are placeholder bytes: only the framing is tested. "
                           "Signature vectors are tier 2."})
    group = file.group(layout="certificate")
    classical = add_ok(file, group, "classical, 24 h validity", sample_certificate(1), [PLACEHOLDER])
    post_quantum = add_ok(file, group, "post-quantum, 24 h validity", sample_certificate(2), [PLACEHOLDER])
    assert len(classical) == mlspec.limit("certificate-classical-length") and len(post_quantum) == mlspec.limit("certificate-post-quantum-length")
    add_ok(file, group, "classical, 1 s validity", sample_certificate(1, span=1), [PLACEHOLDER])
    for certificate, label in ((classical, "classical"), (post_quantum, "post-quantum")):
        auto_mutations(file, group, label, certificate)
    add_bad(file, group, "version 2", b"\x02" + classical[1:], "unknown-version", ["UnknownVersion"])
    add_bad(file, group, "profile unsecured (0x00) has no certificate", classical[:1] + b"\x00" + classical[2:], "unknown-kind")
    add_bad(file, group, "profile 0x03", classical[:1] + b"\x03" + classical[2:], "unknown-kind")
    add_bad(file, group, "classical profile with post-quantum body", post_quantum[:1] + b"\x01" + post_quantum[2:], "trailing-bytes")
    add_bad(file, group, "validity 86,401 s", sample_certificate(1, span=86401), "out-of-range")
    add_bad(file, group, "not-after equals not-before", sample_certificate(1, span=0), "out-of-range")
    file.write()
    return file


def gen_handshake_payload():
    file = File("handshake-payload.json", "MeshLink/1 link handshake payload TLVs", "layout",
             {PLACEHOLDER: "Certificate bytes are placeholders; the payload is carried inside Noise (tier 2)."})
    group = file.group(layout="handshake-payload")
    certificate = {"type": "0x81", "value": sample_certificate(1).hex()}
    resolving_key = {"type": "0x02", "value": deterministic_hex("resolving-key", 32) + mlspec.u32(1798848000).hex()}
    add_ok(file, group, "empty payload (XX message 1)", b"")
    add_ok(file, group, "certificate only (open mesh)", mlspec.encode_tlvs([certificate]), [PLACEHOLDER])
    add_ok(file, group, "resolving key and certificate (gated mesh)", mlspec.encode_tlvs([resolving_key, certificate]), [PLACEHOLDER])
    add_ok(file, group, "unknown non-critical TLV ignored", mlspec.encode_tlvs([resolving_key, {"type": "0x10", "value": "abcd"}, certificate]),
           [PLACEHOLDER, "UnknownTlv"])
    add_bad(file, group, "unknown critical TLV", mlspec.encode_tlvs([certificate, {"type": "0x90", "value": ""}]),
            "unknown-critical-tlv", ["UnknownTlv"])
    add_bad(file, group, "certificate before resolving key", mlspec.encode_tlvs([certificate, resolving_key]), "tlv-order")
    add_bad(file, group, "resolving key of 32 B", mlspec.encode_tlvs([{"type": "0x02", "value": deterministic_hex("resolving-key", 32)}]),
            "tlv-length", ["BadLength"])
    add_bad(file, group, "TLV header cut", b"\x81\x00", "truncated", ["Truncated"])
    file.write()
    return file


def gen_link_frames():
    file = File("link-frames.json", "MeshLink/1 link-local frames", "layout",
             {PLACEHOLDER: "Noise messages are placeholder bytes: only the framing is tested."})
    group = file.group(layout="frame")
    samples = [
        ("FRAGMENT first of a stream", {"type": "0x01", "stream_id": 3, "index": 0, "data": deterministic_hex("frag", 1000)}),
        ("FRAGMENT last, index 5", {"type": "0x01", "stream_id": 3, "index": 0x8005, "data": deterministic_hex("frag5", 10)}),
        ("HANDSHAKE step 1", {"type": "0x02", "version": 1, "step": 1, "noise_message": deterministic_hex("xx1", 32)}),
        ("HANDSHAKE step 2", {"type": "0x02", "version": 1, "step": 2, "noise_message": deterministic_hex("xx2", 240)}),
        ("PLAIN_HELLO", {"type": "0x03", "version": 1, "profile": 0,
                         "mesh_id_digest": mlspec.mesh_id_digest("Picnic", 0).hex(), "node_id": deterministic_hex("nid", 32)}),
        ("CLOSE duplicate link", {"type": "0x04", "reason": 1}),
        ("CLOSE unknown reason (treated as NORMAL)", {"type": "0x04", "reason": 0x7F}),
        ("REKEY", {"type": "0x05"}),
        ("BUSY", {"type": "0x06", "stream_id": 9, "reason": 1}),
        ("NEIGHBOR_LIST empty", {"type": "0x07", "own_id": TAG[2], "next_id": TAG[6], "neighbors": []}),
        ("NEIGHBOR_LIST three entries", {"type": "0x07", "own_id": TAG[2], "next_id": TAG[6],
                                         "neighbors": [{"id": TAG[index]} for index in (3, 4, 5)]}),
        ("SHUFFLE", {"type": "0x08", "entries": [{"id": TAG[index]} for index in range(5)]}),
        ("SHUFFLE_REPLY empty", {"type": "0x09", "entries": []}),
        ("CATCH_UP empty", {"type": "0x0A", "offered": [], "held": [], "tombstones": []}),
        ("CATCH_UP all sections", {"type": "0x0A", "offered": [{"message_id": MESSAGE_IDS[2]}],
                                   "held": [{"message_id": MESSAGE_IDS[3], "destination_tag": TAG[6]}],
                                   "tombstones": [{"message_id": MESSAGE_IDS[4], "k": deterministic_hex("tombstone-k-0", 16)}]}),
        ("IHAVE two IDs", {"type": "0x0B", "message_ids": [{"message_id": MESSAGE_IDS[5]}, {"message_id": MESSAGE_IDS[6]}]}),
        ("GRAFT", {"type": "0x0C", "message_id": MESSAGE_IDS[5]}),
        ("PRUNE", {"type": "0x0D"}),
        ("RESOLVING_KEY_UPDATE", {"type": "0x0E", "resolving_key": deterministic_hex("resolving-key-next", 32),
                                  "not_after": 1798934400}),
        ("BEARER_SWITCH", {"type": "0x0F"}),
        ("CREDIT full window", {"type": "0x10", "credits": mlspec.limit("gatt-credit-window")}),
    ]
    encoded = {}
    for comment, frame in samples:
        flags = [PLACEHOLDER] if frame["type"] == "0x02" else []
        encoded[comment] = add_ok(file, group, comment, mlspec.encode_frame(frame), flags)
    for comment, data in encoded.items():
        auto_mutations(file, group, comment, data)
    max_catch = {"type": "0x0A", "offered": [{"message_id": MESSAGE_IDS[0]}] * mlspec.limit("catch-up-offered-max"),
                 "held": [{"message_id": MESSAGE_IDS[0], "destination_tag": TAG[0]}] * mlspec.limit("catch-up-held-max"),
                 "tombstones": [{"message_id": MESSAGE_IDS[0], "k": "00" * 16}] * mlspec.limit("catch-up-tombstones-max")}
    data = add_ok(file, group, "CATCH_UP at every section cap", mlspec.encode_frame(max_catch), ["Limit"])
    assert len(data) == 7127, len(data)
    add_bad(file, group, "unknown link-local type 0x3F", b"\x3f\x00", "unknown-type", ["UnknownType"])
    add_bad(file, group, "reserved type 0x00", b"\x00", "reserved-type", ["UnknownType"])
    add_bad(file, group, "reserved type 0xC0", b"\xc0" + bytes(17), "reserved-type", ["UnknownType"])
    add_bad(file, group, "reserved type 0xFF", b"\xff", "reserved-type", ["UnknownType"])
    add_bad(file, group, "FRAGMENT with no data", b"\x01\x03\x00\x00", "out-of-range", ["BadLength"])
    add_bad(file, group, "FRAGMENT data larger than a record", b"\x01\x03\x00\x00" + bytes(1021), "out-of-range",
            ["BadLength"])
    add_bad(file, group, "HANDSHAKE step 4", b"\x02\x01\x04" + bytes(32), "out-of-range")
    add_bad(file, group, "HANDSHAKE version 0", b"\x02\x00\x01" + bytes(32), "out-of-range")
    add_bad(file, group, "HANDSHAKE message over 4,096 B", b"\x02\x01\x01" + bytes(4097), "out-of-range", ["BadLength"])
    add_bad(file, group, "HANDSHAKE with empty message", b"\x02\x01\x01", "out-of-range", ["BadLength"])
    add_bad(file, group, "PLAIN_HELLO with classical profile", b"\x03\x01\x01" + bytes(64), "out-of-range")
    add_bad(file, group, "NEIGHBOR_LIST with 33 entries", b"\x07" + bytes(16) + b"\x21" + bytes(8 * 33), "out-of-range",
            ["BadLength"])
    add_bad(file, group, "NEIGHBOR_LIST count says 2, one entry", b"\x07" + bytes(16) + b"\x02" + bytes(8), "truncated",
            ["Truncated"])
    add_bad(file, group, "SHUFFLE with no entries", b"\x08\x00", "out-of-range", ["BadLength"])
    add_bad(file, group, "SHUFFLE with 6 entries", b"\x08\x06" + bytes(48), "out-of-range", ["BadLength"])
    add_bad(file, group, "CATCH_UP with 129 offered IDs", b"\x0a\x00\x81" + bytes(12 * 129) + bytes(4), "out-of-range",
            ["BadLength"])
    add_bad(file, group, "CREDIT granting zero", b"\x10\x00\x00", "out-of-range")
    add_bad(file, group, "IHAVE with zero IDs", b"\x0b\x00", "out-of-range", ["BadLength"])
    add_bad(file, group, "IHAVE with 33 IDs", b"\x0b\x21" + bytes(12 * 33), "out-of-range", ["BadLength"])
    file.write()
    return file


def gen_routed_frames():
    file = File("routed-frames.json", "MeshLink/1 routed frames", "layout",
             {PLACEHOLDER: "Noise messages, ciphertexts, keys and signatures are placeholder bytes: "
                           "only the framing is tested."})
    group = file.group(layout="frame")
    tombstones = [{"message_id": MESSAGE_IDS[0], "k": deterministic_hex("tombstone-k-0", 16)}]
    commitment = mlspec.tombstone_commitment(deterministic_bytes("tombstone-k-0", 16)).hex()
    samples = [
        ("MESSAGE, IK initiator container", unicast_header(0x40, commitment=commitment, container={
            "kind": "0x01", "noise_message": deterministic_hex("ik1", 160)})),
        ("MESSAGE, transport container", unicast_header(0x40, hop_limit=7, attempt=3, commitment=commitment, container={
            "kind": "0x03", "nonce": 41, "ciphertext": deterministic_hex("ct", 80)})),
        ("MESSAGE, unsecured container", unicast_header(0x40, commitment=commitment, container={
            "kind": "0x04", "sender_node_id": deterministic_hex("nid", 32), "plaintext": b"hello".hex()})),
        ("DELIVERY_RECEIPT, one tombstone, transport", unicast_header(0x41, tombstones=tombstones, container={
            "kind": "0x03", "nonce": 3, "ciphertext": deterministic_hex("ct-r", 48)})),
        ("DELIVERY_RECEIPT, two tombstones, IK responder", unicast_header(0x41, tombstones=tombstones + [
            {"message_id": MESSAGE_IDS[1], "k": deterministic_hex("tombstone-k-1", 16)}], container={
            "kind": "0x02", "noise_message": deterministic_hex("ik2r", 96)})),
        ("READ_RECEIPT, transport", unicast_header(0x42, container={"kind": "0x03", "nonce": 9, "ciphertext": deterministic_hex("ct-rr", 48)})),
        ("READ_RECEIPT, IK initiator (new session)", unicast_header(0x42, container={
            "kind": "0x01", "noise_message": deterministic_hex("ik1-rr", 160)})),
        ("ROUTE_REPLY", unicast_header(0x43, target_tag=TAG[4], target_sequence=17, hop_count=3)),
        ("LOOKUP_REPLY, classical certificate", unicast_header(0x44, destination_tag=deterministic_hex("lookup-salt-0", 8),
                                                    ephemeral_key=deterministic_hex("eph-resp", 32),
                                                    sealed_certificate=deterministic_hex("sealed", 154))),
        ("LOOKUP_REPLY, post-quantum certificate", unicast_header(0x44, destination_tag=deterministic_hex("lookup-salt-0", 8),
                                                       ephemeral_key=deterministic_hex("eph-resp", 32),
                                                       sealed_certificate=deterministic_hex("sealed-pq", 1370))),
        ("BROADCAST, signed", None),
        ("BROADCAST, unsecured", flood_header(0x80, container={"kind": "0x04", "sender_node_id": deterministic_hex("nid", 32),
                                                       "plaintext": b"Lost dog, black".hex()})),
        ("ROUTE_REQUEST", flood_header(0x81, target_tag=TAG[4], origin_tag=TAG[5], origin_sequence=1,
                               target_sequence=0, hop_count=0)),
        ("LOOKUP_REQUEST", flood_header(0x82, salt=deterministic_hex("lookup-salt-0", 8),
                                lookup_tag=mlspec.lookup_tag(deterministic_bytes("lookup-salt-0", 8),
                                                        mlspec.node_id(deterministic_bytes("ed25519-pk-0", 32))).hex(),
                                ephemeral_key=deterministic_hex("eph-req", 32))),
    ]
    encoded = {}
    for comment, frame in samples:
        if frame is None:
            data = sample_broadcast_signed()
        else:
            data = mlspec.encode_frame(frame)
        encoded[comment] = add_ok(file, group, comment, data, [PLACEHOLDER])
    for comment, data in encoded.items():
        auto_mutations(file, group, comment, data)
    route_request = encoded["ROUTE_REQUEST"]
    assert len(route_request) == 18 + 25 and len(encoded["LOOKUP_REQUEST"]) == 18 + 48
    add_ok(file, group, "unknown unicast type 0x7E: relayed by header, not delivered",
           mlspec.encode_frame(unicast_header(0x7E, body="0102")), ["UnknownType"], expect="acceptable")
    add_ok(file, group, "unknown flood type 0xBF: relayed by header, not delivered", mlspec.encode_frame(flood_header(0xBF, body="")), ["UnknownType"], expect="acceptable")
    add_bad(file, group, "unknown unicast type with cut header", b"\x7e\x05" + bytes(10), "truncated", ["UnknownType", "Truncated"])
    message = encoded["MESSAGE, transport container"]
    add_bad(file, group, "hop limit 0", message[:1] + b"\x00" + message[2:], "out-of-range")
    add_bad(file, group, "MESSAGE container kind 0x05", message[:51] + b"\x05" + message[52:], "unknown-kind")
    add_bad(file, group, "MESSAGE container kind 0x00", message[:51] + b"\x00" + message[52:], "unknown-kind")
    add_bad(file, group, "MESSAGE with IK responder container", message[:51] + b"\x02" + mlspec.u32(4) + bytes(4), "unknown-kind")
    read_receipt = encoded["READ_RECEIPT, transport"]
    add_bad(file, group, "READ_RECEIPT with IK responder container", read_receipt[:35] + b"\x02" + mlspec.u32(4) + bytes(4), "unknown-kind")
    delivery_receipt = encoded["DELIVERY_RECEIPT, one tombstone, transport"]
    add_bad(file, group, "DELIVERY_RECEIPT with IK initiator container", delivery_receipt[:64] + b"\x01" + mlspec.u32(4) + bytes(4), "unknown-kind")
    add_bad(file, group, "DELIVERY_RECEIPT with zero tombstones", delivery_receipt[:35] + b"\x00" + delivery_receipt[64:], "out-of-range", ["BadLength"])
    add_bad(file, group, "DELIVERY_RECEIPT with 33 tombstones", delivery_receipt[:35] + b"\x21" + bytes(28 * 33) + delivery_receipt[64:], "out-of-range", ["BadLength"])
    add_bad(file, group, "transport ciphertext shorter than the AEAD tag", message[:52] + mlspec.u64(1) + mlspec.u32(16) + bytes(16), "out-of-range", ["BadLength"])
    add_bad(file, group, "ciphertext length says 80, 79 present", message[:-1], "truncated", ["Truncated"])
    broadcast = sample_broadcast_signed()
    big = flood_header(0x80, container={"kind": "0x04", "sender_node_id": deterministic_hex("nid", 32), "plaintext": "00" * 1025})
    add_bad(file, group, "BROADCAST payload 1,025 B", mlspec.encode_frame(big), "out-of-range", ["BadLength"])
    add_bad(file, group, "BROADCAST container kind 0x03", broadcast[:18] + b"\x03" + broadcast[19:], "unknown-kind")
    add_bad(file, group, "ROUTE_REQUEST origin sequence 0", route_request[:34] + mlspec.u32(0) + route_request[38:], "out-of-range")
    lookup_reply = encoded["LOOKUP_REPLY, classical certificate"]
    add_bad(file, group, "LOOKUP_REPLY sealed certificate of 153 B", lookup_reply[:67] + mlspec.u16(153) + bytes(153), "out-of-range", ["BadLength"])
    # Frames added after protocol 1's first vectors go last, so earlier tcIds stay stable.
    container = {"kind": "0x03", "nonce": 12, "ciphertext": deterministic_hex("ct-nt", 48)}
    not_taken = add_ok(file, group, "NOT_TAKEN, transport", mlspec.encode_frame(unicast_header(0x45, container=container)), [PLACEHOLDER])
    auto_mutations(file, group, "NOT_TAKEN, transport", not_taken)
    for kind, name in ((b"\x01", "IK initiator"), (b"\x04", "unsecured")):
        add_bad(file, group, f"NOT_TAKEN with {name} container", not_taken[:35] + kind + mlspec.u32(4) + bytes(4), "unknown-kind")
    file.write()
    return file


def gen_inner():
    file = File("inner-plaintext.json", "MeshLink/1 end-to-end plaintext", "layout",
             {"Framing": "The plaintext that Noise or HPKE encrypts, or that kind 0x04 carries in clear.",
              "Placement": "A TLV outside its placement counts as unknown: critical fails, other ignored."})
    seed = {"type": "0x82", "value": deterministic_hex("conversation-seed", 32)}
    read_receipt_request = {"type": "0x04", "value": ""}
    certificate = {"type": "0x01", "value": sample_certificate(1).hex()}
    ids = {"type": "0x83", "value": MESSAGE_IDS[0] + MESSAGE_IDS[1]}
    for placement in ("MESSAGE 0x01", "MESSAGE 0x04"):
        secured = placement != "MESSAGE 0x04"
        group = file.group(layout="inner-message", placement=placement)
        message = {"message_id": MESSAGE_IDS[0], "expiry": EXPIRY, "k": deterministic_hex("tombstone-k-0", 16), "extensions": [],
               "payload": b"hi".hex()}
        short_message = add_ok(file, group, "short message", mlspec.encode_inner(message, placement))
        if secured:
            add_ok(file, group, "first message with seed, receipt request and certificate",
                   mlspec.encode_inner(dict(message, extensions=[certificate, read_receipt_request, seed]), placement), [PLACEHOLDER])
            add_ok(file, group, "content already a multiple of 32 B", mlspec.encode_inner(dict(message, payload="00" * 28),
                                                                              placement), ["Padding"])
            add_bad(file, group, "non-zero padding byte", short_message[:-1] + b"\x01", "bad-padding", ["Padding"])
            add_bad(file, group, "32 B of padding", short_message + bytes(32), "bad-padding", ["Padding"])
            add_bad(file, group, "total not a multiple of 32", short_message[:-1], "bad-padding", ["Padding"])
            add_bad(file, group, "MESSAGE_IDS in a message", mlspec.encode_inner(dict(message, extensions=[ids]), placement),
                    "unknown-critical-tlv", ["Placement"])
        else:
            add_bad(file, group, "padding in unsecured", short_message + b"\x00", "bad-padding", ["Padding"])
            add_bad(file, group, "conversation seed in unsecured", mlspec.encode_inner(dict(message, extensions=[read_receipt_request, seed]),
                                                                            placement),
                    "unknown-critical-tlv", ["Placement"])
            add_ok(file, group, "sender certificate in unsecured is ignored",
                   mlspec.encode_inner(dict(message, extensions=[certificate, read_receipt_request]), placement), [PLACEHOLDER, "Placement"])
        add_bad(file, group, "content length beyond the buffer", mlspec.u32(4096) + bytes(28), "truncated", ["Truncated"])
        add_bad(file, group, "unknown critical TLV", mlspec.encode_inner(dict(message, extensions=[{"type": "0xA0", "value": ""}]),
                                                             placement), "unknown-critical-tlv", ["UnknownTlv"])
        if secured:
            add_bad(file, group, "conversation seed of 16 B",
                    mlspec.encode_inner(dict(message, extensions=[{"type": "0x82", "value": "00" * 16}]), placement),
                    "tlv-length", ["BadLength"])
    group = file.group(layout="inner-message", placement="MESSAGE 0x03")
    message = {"message_id": MESSAGE_IDS[1], "expiry": EXPIRY, "k": deterministic_hex("tombstone-k-1", 16), "extensions": [read_receipt_request],
           "payload": b"hi".hex()}
    add_ok(file, group, "session message asking for a read receipt", mlspec.encode_inner(message, "MESSAGE 0x03"))
    add_ok(file, group, "sender certificate in a session message is ignored",
           mlspec.encode_inner(dict(message, extensions=[certificate, read_receipt_request]), "MESSAGE 0x03"), [PLACEHOLDER, "Placement"])
    add_bad(file, group, "conversation seed in a session message",
            mlspec.encode_inner(dict(message, extensions=[read_receipt_request, seed]), "MESSAGE 0x03"), "unknown-critical-tlv", ["Placement"])
    for placement in ("DELIVERY_RECEIPT 0x02", "DELIVERY_RECEIPT 0x03", "DELIVERY_RECEIPT 0x04",
                      "READ_RECEIPT 0x01", "READ_RECEIPT 0x03", "READ_RECEIPT 0x04", "NOT_TAKEN 0x03"):
        secured = not placement.endswith("0x04")
        group = file.group(layout="inner-receipt", placement=placement)
        receipt = {"message_id": MESSAGE_IDS[2], "expiry": EXPIRY, "extensions": [ids]}
        add_ok(file, group, "receipt listing two message IDs", mlspec.encode_inner(receipt, placement))
        if placement == "DELIVERY_RECEIPT 0x03":
            add_ok(file, group, "certificate refresh", mlspec.encode_inner(dict(receipt, extensions=[certificate, ids]), placement),
                   [PLACEHOLDER])
            add_ok(file, group, "READ_RECEIPT_REQUESTED of 1 B in a receipt is ignored",
                   mlspec.encode_inner(dict(receipt, extensions=[{"type": "0x04", "value": "00"}, ids]), placement),
                   ["Placement"])
            add_bad(file, group, "conversation seed in a delivery receipt",
                    mlspec.encode_inner(dict(receipt, extensions=[seed, ids]), placement), "unknown-critical-tlv",
                    ["Placement"])
        if placement == "READ_RECEIPT 0x01":
            add_ok(file, group, "first read receipt with certificate and seed",
                   mlspec.encode_inner(dict(receipt, extensions=[certificate, seed, ids]), placement), [PLACEHOLDER])
        if placement == "READ_RECEIPT 0x03":
            add_bad(file, group, "conversation seed in a session read receipt",
                    mlspec.encode_inner(dict(receipt, extensions=[seed, ids]), placement), "unknown-critical-tlv",
                    ["Placement"])
        if placement == "NOT_TAKEN 0x03":
            add_bad(file, group, "conversation seed in a not-taken notice", mlspec.encode_inner(dict(receipt, extensions=[seed, ids]), placement),
                    "unknown-critical-tlv", ["Placement"])
        if placement in ("DELIVERY_RECEIPT 0x03", "READ_RECEIPT 0x04"):
            body = mlspec.encode_fields(receipt, mlspec.INNER["receipt"]) + b"\x00"
            raw = mlspec.u32(len(body)) + body
            if secured:
                raw += bytes(-len(raw) % 32)
            add_bad(file, group, "trailing byte inside the content", raw, "trailing-bytes", ["TrailingBytes"])
    file.write()
    return file


def main():
    files = [gen_derivations(), gen_records(), gen_advertisement(), gen_capability(), gen_certificate(),
             gen_handshake_payload(), gen_link_frames(), gen_routed_frames(), gen_inner()]
    for file in files:
        print("%-24s %3d tests" % (file.name, file.count))


if __name__ == "__main__":
    main()

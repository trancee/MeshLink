#!/usr/bin/env python3
"""Check the MeshLink protocol 1 spec for internal consistency.

Python 3 standard library only. Exits non-zero on any failure. Checks:

1. Data files and vector files match the basic shape of their JSON Schemas.
2. Data registries are self-consistent (unique keys, code ranges, critical bits).
3. Every Markdown table preceded by `<!-- data: FILE [field=value] -->` agrees
   with the data file, and every data entry appears in at least one table.
4. Every `[D-nn]` used in the spec exists in decisions.md and vice versa.
5. Every tier-1 vector is recomputed with the reference codec and derivations.
6. No prose outside a limit's defining section restates its value (one_definition.py).
"""

import glob
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

import mlspec  # noqa: E402
import one_definition  # noqa: E402

ERRORS = []


def fail(message):
    ERRORS.append(message)


def relative(path):
    return os.path.relpath(path, mlspec.ROOT)


# ---------------------------------------------------------------------------
# 1. Minimal JSON Schema (draft 2020-12 subset) validation
# ---------------------------------------------------------------------------

TYPES = {"object": dict, "array": list, "string": str, "boolean": bool, "null": type(None)}


def _type_ok(value, type_name):
    if type_name == "integer":
        return isinstance(value, int) and not isinstance(value, bool)
    if type_name == "number":
        return isinstance(value, (int, float)) and not isinstance(value, bool)
    return isinstance(value, TYPES[type_name])


def validate(value, schema, path):
    if "type" in schema:
        type_names = schema["type"] if isinstance(schema["type"], list) else [schema["type"]]
        if not any(_type_ok(value, type_name) for type_name in type_names):
            return fail("%s: expected type %s" % (path, schema["type"]))
    if "enum" in schema and value not in schema["enum"]:
        fail("%s: %r not in enum" % (path, value))
    if "const" in schema and value != schema["const"]:
        fail("%s: %r != const" % (path, value))
    if isinstance(value, str):
        if "pattern" in schema and not re.search(schema["pattern"], value):
            fail("%s: %r does not match %s" % (path, value[:40], schema["pattern"]))
        if len(value) < schema.get("minLength", 0):
            fail("%s: too short" % path)
    if _type_ok(value, "number") and "minimum" in schema and value < schema["minimum"]:
        fail("%s: below minimum" % path)
    if isinstance(value, list):
        if len(value) < schema.get("minItems", 0):
            fail("%s: too few items" % path)
        if "items" in schema:
            for index, item in enumerate(value):
                validate(item, schema["items"], "%s[%d]" % (path, index))
    if isinstance(value, dict):
        for key in schema.get("required", []):
            if key not in value:
                fail("%s: missing %s" % (path, key))
        properties = schema.get("properties", {})
        for key, item in value.items():
            if key in properties:
                validate(item, properties[key], path + "." + key)
            elif schema.get("additionalProperties") is False:
                fail("%s: unexpected property %s" % (path, key))


def load(path):
    with open(path, encoding="utf-8") as file:
        return json.load(file)


def check_schemas():
    for path in sorted(glob.glob(os.path.join(mlspec.DATA, "*.json")) + glob.glob(os.path.join(mlspec.VECTORS, "*.json"))):
        if path.endswith(".schema.json"):
            schema = load(path)
            if schema.get("$schema") != "https://json-schema.org/draft/2020-12/schema":
                fail("%s: not a draft 2020-12 schema" % relative(path))
            continue
        schema_path = path.replace(".json", ".schema.json")
        if not os.path.exists(schema_path):
            fail("%s: no schema file" % relative(path))
            continue
        document = load(path)
        if document.get("$schema") != "./" + os.path.basename(schema_path):
            fail("%s: $schema must point to %s" % (relative(path), os.path.basename(schema_path)))
        validate(document, load(schema_path), relative(path))


# ---------------------------------------------------------------------------
# 2. Registry consistency
# ---------------------------------------------------------------------------

KEYS = {"limits.json": ("name",), "frame-types.json": ("code",), "tlv-types.json": ("context", "code"),
        "domain-strings.json": ("purpose",), "codes.json": ("registry", "code"), "constants.json": ("name",)}


# Each end-to-end placement: a frame and a container kind it allows (end-to-end.md "Containers").
PLACEMENTS = {"MESSAGE 0x01", "MESSAGE 0x03", "MESSAGE 0x04", "DELIVERY_RECEIPT 0x02", "DELIVERY_RECEIPT 0x03",
              "DELIVERY_RECEIPT 0x04", "READ_RECEIPT 0x01", "READ_RECEIPT 0x03", "READ_RECEIPT 0x04", "NOT_TAKEN 0x03"}


def entries(name):
    return load(os.path.join(mlspec.DATA, name))["entries"]


def check_registries():
    for name, key in KEYS.items():
        seen = set()
        for entry in entries(name):
            identity = tuple(entry[field] for field in key)
            if identity in seen:
                fail("%s: duplicate %s" % (name, identity))
            seen.add(identity)
    names = set()
    for entry in entries("frame-types.json"):
        if mlspec.frame_class(int(entry["code"], 16)) != entry["class"]:
            fail("frame-types.json: %s outside the %s range" % (entry["code"], entry["class"]))
        if entry["name"] in names:
            fail("frame-types.json: duplicate name %s" % entry["name"])
        names.add(entry["name"])
    for entry in entries("tlv-types.json"):
        if bool(int(entry["code"], 16) & 0x80) != entry["critical"]:
            fail("tlv-types.json: %s critical flag disagrees with the top bit" % entry["code"])
        if ("placements" in entry) != (entry["context"] == "e2e"):
            fail("tlv-types.json: %s %s placements belong to end-to-end TLVs only" % (entry["context"], entry["code"]))
        for placement in entry.get("placements", []):
            if placement not in PLACEMENTS:
                fail("tlv-types.json: %s placement %s is no frame and container kind" % (entry["code"], placement))
    for entry in entries("domain-strings.json"):
        if entry["string"] != "MeshLink/1 " + entry["purpose"] or len(entry["string"]) > 255:
            fail("domain-strings.json: bad string for %s" % entry["purpose"])


# ---------------------------------------------------------------------------
# 3. Markdown tables against data files
# ---------------------------------------------------------------------------

MARKER = re.compile(r"<!--\s*data:\s*([\w.-]+)((?:\s+[\w-]+=[\w.-]+)*)\s*-->")


def normalize(value):
    if value is None:
        return "-"
    if isinstance(value, list):
        return ", ".join(normalize(item) for item in value)
    if isinstance(value, bool):
        return "yes" if value else "no"
    text = str(value).replace("`", "").strip()
    if text in ("—", "–", ""):
        return "-"
    if re.fullmatch(r"\d{1,3}(,\d{3})+", text):
        text = text.replace(",", "")
    if text.lower() == "variable":
        return "-"
    return text


def split_row(line):
    return [cell.strip() for cell in line.strip().strip("|").split("|")]


def parse_table(lines, index):
    while index < len(lines) and not lines[index].strip():
        index += 1
    if index + 1 >= len(lines) or not lines[index].lstrip().startswith("|"):
        return None, []
    header = [heading.lower().replace(" ", "_") for heading in split_row(lines[index])]
    rows = []
    index += 2
    while index < len(lines) and lines[index].lstrip().startswith("|"):
        rows.append(split_row(lines[index]))
        index += 1
    return header, rows


def check_tables():
    covered = {name: set() for name in KEYS}
    covered["vectors"] = set()
    markdown_files = sorted(glob.glob(os.path.join(mlspec.SPEC, "**", "*.md"), recursive=True))
    for path in markdown_files:
        lines = open(path, encoding="utf-8").read().split("\n")
        for line_number, line in enumerate(lines):
            marker = MARKER.search(line)
            if not marker:
                continue
            name = marker.group(1)
            filters = dict(pair.split("=") for pair in marker.group(2).split())
            header, rows = parse_table(lines, line_number + 1)
            where = "%s:%d" % (relative(path), line_number + 1)
            if header is None:
                fail("%s: marker without a table" % where)
                continue
            if name == "vectors":
                check_vector_table(where, header, rows, covered)
                continue
            if name not in KEYS:
                fail("%s: unknown data file %s" % (where, name))
                continue
            data = [entry for entry in entries(name) if all(str(entry.get(field)) == value for field, value in filters.items())]
            key = [field for field in KEYS[name] if field not in filters]
            if len(key) != 1 or header[0] != key[0]:
                fail("%s: first column must be %s" % (where, key))
                continue
            index = {normalize(entry[key[0]]): entry for entry in data}
            for row in rows:
                entry = index.get(normalize(row[0]))
                if entry is None:
                    fail("%s: %s not in %s %s" % (where, row[0], name, filters))
                    continue
                covered[name].add(tuple(entry[field] for field in KEYS[name]))
                for column, cell in zip(header, row):
                    if column in entry and normalize(cell) != normalize(entry[column]):
                        fail("%s: %s %s is %r in Markdown, %r in %s" % (where, row[0], column, cell, entry[column], name))
    for name in KEYS:
        for entry in entries(name):
            if tuple(entry[field] for field in KEYS[name]) not in covered[name]:
                fail("%s: entry %s appears in no marked table" % (name, [entry[field] for field in KEYS[name]]))
    for path in vector_files():
        if os.path.basename(path) not in covered["vectors"]:
            fail("%s: not listed in a vectors table" % relative(path))


def vector_files():
    return sorted(path for path in glob.glob(os.path.join(mlspec.VECTORS, "*.json")) if not path.endswith(".schema.json"))


def check_vector_table(where, header, rows, covered):
    if header[:2] != ["file", "tests"]:
        return fail("%s: vectors table needs columns file, tests" % where)
    for row in rows:
        file_name = normalize(row[0]).strip("[]").split("](")[0].strip("[`")
        path = os.path.join(mlspec.VECTORS, file_name)
        if not os.path.exists(path):
            fail("%s: no vector file %s" % (where, file_name))
            continue
        covered["vectors"].add(file_name)
        if normalize(row[1]) != str(load(path)["numberOfTests"]):
            fail("%s: %s has %d tests, table says %s" % (where, file_name, load(path)["numberOfTests"], row[1]))


# ---------------------------------------------------------------------------
# 4. Decision log
# ---------------------------------------------------------------------------


def check_decisions():
    log = os.path.join(mlspec.SPEC, "decisions.md")
    text = open(log, encoding="utf-8").read()
    defined = set(re.findall(r"^### (D-\d{2})\b", text, re.M))
    used = set()
    for path in glob.glob(os.path.join(mlspec.SPEC, "*.md")):
        if path != log:
            used |= set(re.findall(r"\[(D-\d{2})\]", open(path, encoding="utf-8").read()))
    for name in KEYS:
        for entry in entries(name):
            if entry.get("decision", "-") != "-":
                used.add(entry["decision"])
    for decision in sorted(used - defined):
        fail("decisions.md: %s used but not defined" % decision)
    for decision in sorted(defined - used):
        fail("decisions.md: %s defined but never used" % decision)


# ---------------------------------------------------------------------------
# 5. Vectors
# ---------------------------------------------------------------------------


def from_hex(text):
    return bytes.fromhex(text)


DERIVE = {
    "epoch": lambda inputs: mlspec.u32(mlspec.epoch_of(inputs["unix_seconds"])),
    "node-id": lambda inputs: mlspec.node_id(from_hex(inputs["ed25519_key"])),
    "mesh-id-digest": lambda inputs: mlspec.mesh_id_digest(from_hex(inputs["mesh_id_utf8"]).decode("utf-8"), inputs["profile"]),
    "mesh-tag-key": lambda inputs: mlspec.mesh_tag_key(from_hex(inputs["mesh_id_digest"]), from_hex(inputs["mesh_key"])),
    "mesh-tag": lambda inputs: mlspec.mesh_tag(from_hex(inputs["tag_key"]), inputs["epoch"]),
    "mesh-psk": lambda inputs: mlspec.mesh_psk(from_hex(inputs["mesh_key"]), from_hex(inputs["mesh_id_digest"])),
    "resolvable-tag": lambda inputs: mlspec.resolvable_tag(from_hex(inputs["resolving_key"]), inputs["epoch"]),
    "public-tag": lambda inputs: mlspec.public_tag(from_hex(inputs["x25519_key"]), inputs["epoch"]),
    "unsecured-tag": lambda inputs: mlspec.unsecured_tag(from_hex(inputs["node_id"]), inputs["epoch"]),
    "conversation-secret": lambda inputs: mlspec.conversation_secret(from_hex(inputs["seed"]), from_hex(inputs["initiator_node_id"]),
                                                           from_hex(inputs["responder_node_id"])),
    "conversation-tag": lambda inputs: mlspec.conversation_tag(from_hex(inputs["conversation_secret"]), inputs["direction"], inputs["epoch"]),
    "lookup-tag": lambda inputs: mlspec.lookup_tag(from_hex(inputs["salt"]), from_hex(inputs["node_id"])),
    "tombstone-commitment": lambda inputs: mlspec.tombstone_commitment(from_hex(inputs["k"])),
    "lookup-reply-key": lambda inputs: mlspec.lookup_reply_key(from_hex(inputs["shared_secret"]), from_hex(inputs["salt"]), from_hex(inputs["lookup_tag"]),
                                                     from_hex(inputs["requester_ephemeral"]), from_hex(inputs["responder_ephemeral"])),
    "link-prologue": lambda inputs: mlspec.link_prologue(inputs["versions"], inputs["selected"], inputs["profile"], from_hex(inputs["mesh_id_digest"])),
    "e2e-prologue": lambda inputs: mlspec.e2e_prologue(inputs["version"], inputs["profile"]),
    "hpke-info": lambda inputs: mlspec.hpke_info(from_hex(inputs["sender_static_key"]), from_hex(inputs["recipient_node_id"])),
    "certificate-signing-input": lambda inputs: mlspec.certificate_signing_input(from_hex(inputs["certificate_without_signature"])),
    "broadcast-signing-input": lambda inputs: mlspec.broadcast_signing_input(from_hex(inputs["frame_without_signature"])),
}

CODECS = {
    "frame": (mlspec.decode_frame, mlspec.encode_frame),
    "record": (lambda data: (mlspec.decode_record(data), "valid"), mlspec.encode_record),
    "advertisement": (mlspec.decode_advertisement, mlspec.encode_advertisement),
    "capability": (lambda data: (mlspec.decode_capability(data), "valid"), mlspec.encode_capability),
    "certificate": (lambda data: (mlspec.decode_certificate(data), "valid"), mlspec.encode_certificate),
    "handshake-payload": (lambda data: (mlspec.decode_handshake_payload(data), "valid"), mlspec.encode_handshake_payload),
}


def codec(group):
    layout = group["layout"]
    if layout.startswith("inner-"):
        placement = group["placement"]
        if mlspec.placement_content(placement)[0] != layout[6:]:
            fail("inner-plaintext.json: placement %s in a %s group" % (placement, layout))
        return (lambda data: (mlspec.decode_inner(data, placement), "valid"),
                lambda fields: mlspec.encode_inner(fields, placement))
    return CODECS[layout]


# Tier 2 files come from the Rust reference (tools/reference). The crypto itself is proven by
# regenerating them there and by the Kotlin runner; this checks every rule the stdlib can recompute.

LAYOUT_ERRORS = ("unknown-version", "unknown-kind", "truncated", "trailing-bytes")
SKEW = 30  # ADR 0008 clock skew, identity.md Validation rules 5 and 6.
KEM_PUBLIC, KEM_CIPHERTEXT, TAG, X25519 = 1184, 1088, 16, 32
XWING_ENC = 1120


def constant(name):
    return next(entry["value"] for entry in entries("constants.json") if entry["name"] == name)


def tier2_certificate(group, test, where):
    certificate, now = from_hex(test["certificate"]), test["now"]
    try:
        fields = mlspec.decode_certificate(certificate)
        error = "unknown-kind" if fields["profile"] != group["profile"] else None
    except mlspec.DecodeError as exception:
        fields, error = None, exception.code
    if error is None:
        not_before, not_after = fields["not_before"], fields["not_after"]
        checks = [(mlspec.node_id(from_hex(fields["ed25519_key"])).hex() != test["node_id"], "node-id-mismatch"),
                  (now >= not_after + SKEW, "expired"), (now + SKEW < not_before, "not-yet-valid")]
        error = next((code for broken, code in checks if broken), None)
        # A bad signature comes first; only Ed25519 can confirm it.
        if test.get("error") == "bad-signature":
            error = "bad-signature"
    if test.get("error") != error or test["result"] != ("invalid" if error else "valid"):
        fail("%s: expected %s, file says %s" % (where, error, test.get("error")))
    if ("signing_input" in test) == (error in LAYOUT_ERRORS):
        fail("%s: signing_input belongs to exactly the well-formed certificates" % where)
    elif "signing_input" in test and test["signing_input"] != mlspec.certificate_signing_input(certificate[:-64]).hex():
        fail("%s: signing_input mismatch" % where)


def tier2_broadcast(group, test, where):
    frame = from_hex(test["frame"])
    try:
        fields, _ = mlspec.decode_frame(frame)
        container = fields["container"]
    except mlspec.DecodeError as exception:
        return fail("%s: frame %s" % (where, exception.code))
    if fields["type"] != "0x80" or container["kind"] != "0x05":
        fail("%s: not a signed broadcast" % where)
    elif test["signing_input"] != mlspec.broadcast_signing_input(frame[:-64]).hex():
        fail("%s: signing_input mismatch" % where)
    elif test["node_id"] != mlspec.node_id(from_hex(container["origin_key"])).hex():
        fail("%s: node_id mismatch" % where)
    # Only Ed25519 can confirm the signature, so the file may only claim a bad one.
    elif test.get("error") not in (None, "bad-signature") or test["result"] != ("invalid" if test.get("error") else "valid"):
        fail("%s: unexpected result %s/%s" % (where, test["result"], test.get("error")))


def tier2_prologue(side, profile, where):
    prologue = from_hex(side["prologue"])
    head = mlspec.domain_string("link-prologue")
    count = prologue[len(head)] if len(prologue) > len(head) else 0
    versions = list(prologue[len(head) + 1:len(head) + 1 + count])
    rest = prologue[len(head) + 1 + count:]
    if not prologue.startswith(head) or len(rest) != 34 or mlspec.link_prologue(versions, rest[0], rest[1], rest[2:]) != prologue:
        fail("%s: prologue does not re-encode" % where)
    elif rest[1] != profile:
        fail("%s: prologue profile must be 0x%02x" % (where, profile))
    return prologue


def tier2_payload(data, gated, profile, node_id, now, where):
    try:
        tlvs = mlspec.decode_handshake_payload(data)["tlvs"]
    except mlspec.DecodeError as exception:
        return fail("%s: payload %s" % (where, exception.code))
    if [tlv["type"] for tlv in tlvs] != (["0x02", "0x81"] if gated else ["0x81"]):
        return fail("%s: payload TLVs %s" % (where, [tlv["type"] for tlv in tlvs]))
    certificate = mlspec.decode_certificate(from_hex(tlvs[-1]["value"]))
    if certificate["profile"] != "0x%02x" % profile or mlspec.node_id(from_hex(certificate["ed25519_key"])).hex() != node_id:
        fail("%s: payload certificate is not the profile 0x%02x certificate of %s" % (where, profile, node_id))
    if not certificate["not_before"] - SKEW <= now < certificate["not_after"] + SKEW:
        fail("%s: payload certificate not valid at now" % where)


# Each link pattern: its profile byte, whether it has a KEM, and whether it takes the mesh psk.
PATTERNS = {"noise-xx": (0x01, False, False), "noise-xxpsk3": (0x01, False, True),
            "noise-xxhfs": (0x02, True, False), "noise-xxhfspsk3": (0x02, True, True)}


def tier2_handshake(group, test, where):
    gated = group["gated"]
    pattern = next((shape for pattern_name, shape in PATTERNS.items() if constant(pattern_name) == group["protocol"]), None)
    if pattern is None or pattern[2] != gated:
        return fail("%s: protocol %s for gated=%s" % (where, group["protocol"], gated))
    profile, kem = pattern[0], pattern[1]
    initiator, responder = test["initiator"], test["responder"]
    if ("kem_keygen_seed" in initiator, "kem_encaps_seed" in responder) != (kem, kem):
        fail("%s: KEM inputs belong to KEM patterns only" % where)
    prologues = [tier2_prologue(side, profile, where) for side in (initiator, responder)]
    for side in (initiator, responder):
        if ("psk" in side) != gated or ("mesh_key" in side) != gated:
            fail("%s: psk and mesh_key belong to gated meshes only" % where)
        elif gated and mlspec.mesh_psk(from_hex(side["mesh_key"]), from_hex(side["prologue"])[-32:]).hex() != side["psk"]:
            fail("%s: psk mismatch" % where)
    payloads = [from_hex(payload) for payload in test["payloads"]]
    if payloads[0]:
        fail("%s: message 1 payload must be empty" % where)
    tier2_payload(payloads[1], gated, profile, test["responder_node_id"], test["now"], where)
    tier2_payload(payloads[2], gated, profile, test["initiator_node_id"], test["now"], where)
    # With a psk, the "e" token also calls MixKey (Noise 9.2), so e1 and the message 1 payload are encrypted.
    ephemeral_size, ekem_size = (KEM_PUBLIC + (TAG if gated else 0), KEM_CIPHERTEXT + TAG) if kem else (0, 0)
    sizes = [X25519 + ephemeral_size + len(payloads[0]) + (TAG if gated else 0),
             X25519 + ekem_size + (X25519 + TAG) + len(payloads[1]) + TAG,
             (X25519 + TAG) + len(payloads[2]) + TAG]
    messages = [from_hex(message) for message in test["messages"]]
    if [len(message) for message in messages] != sizes[:len(messages)]:
        fail("%s: message sizes %s, expected %s" % (where, [len(message) for message in messages], sizes[:len(messages)]))
    causes = []
    if "tampered_step" in test:
        causes.append(("tampered", test["tampered_step"]))
    if prologues[0] != prologues[1]:
        causes.append(("prologue", 2))
    if gated and initiator["psk"] != responder["psk"]:
        causes.append(("psk", 3))
    if test["result"] == "valid":
        if causes or len(messages) != 3 or "rejected_step" in test:
            fail("%s: a valid handshake has three messages and nothing to reject" % where)
        elif [record["direction"] for record in test["transport"]] != ["initiator-to-responder", "responder-to-initiator"] or any(
                len(from_hex(record["ciphertext"])) != len(from_hex(record["plaintext"])) + TAG for record in test["transport"]):
            fail("%s: transport messages" % where)
        return
    step = test.get("rejected_step")
    if test.get("error") != "handshake-failed" or len(causes) != 1 or step != len(messages) or "transport" in test:
        return fail("%s: an invalid handshake has one cause and ends at rejected_step" % where)
    cause, earliest = causes[0]
    if step < earliest or (cause != "tampered" and step != earliest):
        fail("%s: %s cannot be rejected at message %s" % (where, cause, step))


def tier2_seal(group, test, where):
    expect = {"mode": constant("hpke-mode"), "kem_id": constant("hpke-kem"), "kdf_id": constant("hpke-kdf"),
              "aead_id": constant("hpke-aead")}
    if any(group[key] != int(value, 16) for key, value in expect.items()):
        fail("%s: HPKE suite differs from constants.json" % where)
    if mlspec.hpke_info(from_hex(test["sender_static_key"]), from_hex(test["recipient_node_id"])).hex() != test["info"]:
        fail("%s: info mismatch" % where)
    plaintext, payload = from_hex(test["plaintext"]), from_hex(test["payload"])
    if len(plaintext) % mlspec.limit("padding-block"):
        fail("%s: plaintext is not padded" % where)
    if test["result"] == "valid" and len(payload) != XWING_ENC + len(plaintext) + TAG:
        fail("%s: payload is %d B, expected enc + plaintext + tag" % (where, len(payload)))
    if test["result"] == "invalid" and test.get("error") != "open-failed":
        fail("%s: an invalid seal fails with open-failed" % where)


# Each first-message pattern: its profile byte and whether it has a KEM.
FIRST_PATTERNS = {"noise-ik": (0x01, False), "noise-ikhfs": (0x02, True)}
FIRST_CAUSES = {(): None, ("Tampered",): "handshake-failed", ("WrongResponderKey",): "handshake-failed",
                ("TamperedSeal",): "open-failed"}


def tier2_first_message(group, test, where):
    pattern = next((shape for pattern_name, shape in FIRST_PATTERNS.items() if constant(pattern_name) == group["protocol"]), None)
    if pattern is None or pattern[0] != group["profile"]:
        return fail("%s: protocol %s for profile %s" % (where, group["protocol"], group["profile"]))
    profile, kem = pattern
    initiator, responder = test["initiator"], test["responder"]
    if ("kem_keygen_seed" in initiator, "xwing_secret_key" in responder, "info" in test, "encapsulation_randomness" in test) != (kem,) * 4:
        fail("%s: KEM and seal inputs belong to IKhfs only" % where)
    if {initiator["prologue"], responder["prologue"]} != {mlspec.e2e_prologue(1, profile).hex()}:
        fail("%s: both prologues must be the e2e prologue for profile 0x%02x" % (where, profile))
    plaintext, payload = from_hex(test["plaintext"]), from_hex(test["payload"])
    try:
        content = mlspec.decode_inner(plaintext, "MESSAGE 0x01")
    except mlspec.DecodeError as exception:
        return fail("%s: plaintext %s" % (where, exception.code))
    tlvs = {tlv["type"]: from_hex(tlv["value"]) for tlv in content["extensions"]}
    certificate = mlspec.decode_certificate(tlvs.get("0x01", b""))
    if sorted(tlvs) != ["0x01", "0x82"] or len(tlvs["0x82"]) != 32:
        fail("%s: plaintext must carry SENDER_CERTIFICATE and a 32 B CONVERSATION_SEED" % where)
    elif certificate["profile"] != "0x%02x" % profile or mlspec.node_id(from_hex(certificate["ed25519_key"])).hex() != test["initiator_node_id"]:
        fail("%s: SENDER_CERTIFICATE is not the profile 0x%02x certificate of the initiator" % (where, profile))
    elif not certificate["not_before"] - SKEW <= test["now"] < certificate["not_after"] + SKEW:
        fail("%s: SENDER_CERTIFICATE not valid at now" % where)
    if kem:
        if mlspec.hpke_info(from_hex(certificate["x25519_key"]), from_hex(test["responder_node_id"])).hex() != test["info"]:
            fail("%s: info must name the initiator's static key and the responder NodeId" % where)
        if len(payload) != XWING_ENC + len(plaintext) + TAG:
            fail("%s: payload is not a seal of plaintext" % where)
    elif payload != plaintext:
        fail("%s: the IK payload is the plaintext" % where)
    size = X25519 + ((KEM_PUBLIC + TAG) if kem else 0) + (X25519 + TAG) + len(payload) + TAG
    if len(from_hex(test["message"])) != size:
        fail("%s: message is %d B, expected %d" % (where, len(from_hex(test["message"])), size))
    causes = tuple(test["flags"])
    if causes not in FIRST_CAUSES or (causes == ("TamperedSeal",) and not kem):
        return fail("%s: flags %s" % (where, causes))
    expected = FIRST_CAUSES[causes]
    if test.get("error") != expected or test["result"] != ("invalid" if expected else "valid"):
        fail("%s: expected %s, file says %s" % (where, expected, test.get("error")))


def tier2_link(group, test, where):
    pattern = next((shape for pattern_name, shape in PATTERNS.items() if constant(pattern_name) == group["protocol"]), None)
    if pattern is None or pattern[2]:
        return fail("%s: protocol %s is not an open link pattern" % (where, group["protocol"]))
    profile, kem = pattern[0], pattern[1]
    initiator, responder = group["initiator"], group["responder"]
    if ("kem_keygen_seed" in initiator, "kem_encaps_seed" in responder) != (kem, kem):
        fail("%s: KEM inputs belong to KEM patterns only" % where)
    if tier2_prologue(initiator, profile, where) != tier2_prologue(responder, profile, where):
        fail("%s: both sides hold the same prologue" % where)
    def frame(name):
        return bytes([int(next(entry["code"] for entry in entries("frame-types.json") if entry["name"] == name), 16)])

    # A stream turns once: REKEY moves to the next key, BEARER_SWITCH to CoC with the same nonces.
    turns = (frame("REKEY"), frame("BEARER_SWITCH"))
    minimum, maximum = mlspec.limit("record-body-min"), mlspec.limit("record-body-max")
    for name in ("initiator", "responder"):
        frames, stream, at = [from_hex(encoded) for encoded in test[name + "_frames"]], from_hex(test[name + "_stream"]), 0
        for frame in frames:
            length = int.from_bytes(stream[at:at + 2], "big")
            if length != len(frame) + TAG or not minimum <= length <= maximum:
                fail("%s: %s record %d is %d B, expected frame + tag" % (where, name, frames.index(frame) + 1, length))
            at += 2 + length
        if at != len(stream):
            fail("%s: %s stream is not exactly its frames' records" % (where, name))
        if test["result"] == "valid" and frames and sum(map(frames.count, turns)) != 1:
            fail("%s: a valid %s stream carries one REKEY or BEARER_SWITCH" % (where, name))
    sent = [from_hex(encoded) for encoded in test["initiator_frames"]]
    step = test.get("rejected_record")
    if test["result"] == "valid":
        if step is not None or "error" in test:
            fail("%s: a valid stream has nothing to reject" % where)
    elif (
        test.get("error") != "decrypt-failed"
        or step != len(sent)
        or not any(turn in sent[:-1] for turn in turns)
        or test["responder_frames"]
    ):
        fail(
            "%s: an invalid stream ends at rejected_record, after a REKEY or BEARER_SWITCH, and the responder"
            " sends nothing" % where
        )


# Each session test's flags: the error of its first rejected step.
SESSION_CAUSES = {(): None, ("TamperedMessage2",): "handshake-failed", ("OtherFirstMessage",): "handshake-failed",
                  ("ReplayedNonce",): "replayed-nonce", ("BelowWindow",): "nonce-below-window",
                  ("TamperedFrame",): "open-failed"}


def container_kind(name):
    return int(next(entry["code"] for entry in entries("codes.json")
                    if entry["registry"] == "container-kind" and entry["name"] == name), 16)


def tier2_e2e_session(group, test, where):
    pattern = next((shape for pattern_name, shape in FIRST_PATTERNS.items() if constant(pattern_name) == group["protocol"]), None)
    if pattern is None or pattern[0] != group["profile"]:
        return fail("%s: protocol %s for profile %s" % (where, group["protocol"], group["profile"]))
    profile, kem = pattern
    initiator, responder = group["initiator"], group["responder"]
    if ("kem_keygen_seed" in initiator, "kem_encaps_seed" in responder) != (kem, kem):
        fail("%s: KEM inputs belong to IKhfs only" % where)
    if {initiator["prologue"], responder["prologue"]} != {mlspec.e2e_prologue(1, profile).hex()}:
        fail("%s: both prologues must be the e2e prologue for profile 0x%02x" % (where, profile))
    payload, first_id = from_hex(group["payload_1"]), group["first_message_id"]
    size = X25519 + ((KEM_PUBLIC + TAG) if kem else 0) + (X25519 + TAG) + len(payload) + TAG
    if len(from_hex(group["message_1"])) != size:
        fail("%s: message_1 is %d B, expected %d" % (where, len(from_hex(group["message_1"])), size))
    if not kem and mlspec.decode_inner(payload, "MESSAGE 0x01")["message_id"] != first_id:
        fail("%s: the IK payload is the first message's plaintext" % where)
    try:
        receipt = from_hex(group["receipt_plaintext"])
        tlvs = {tlv["type"]: tlv["value"] for tlv in mlspec.decode_inner(receipt, "DELIVERY_RECEIPT 0x02")["extensions"]}
    except mlspec.DecodeError as exception:
        return fail("%s: receipt_plaintext %s" % (where, exception.code))
    if tlvs != {"0x83": first_id}:
        fail("%s: the receipt's only extension is MESSAGE_IDS listing first_message_id" % where)
    container = from_hex(test["container_2"])
    size = X25519 + ((KEM_CIPHERTEXT + TAG) if kem else 0) + len(receipt) + TAG
    if container[0] != container_kind("IK_RESPONDER") or int.from_bytes(container[1:5], "big") != len(container) - 5 \
            or len(container) - 5 != size:
        fail("%s: container_2 is not kind IK_RESPONDER with a %d B message 2" % (where, size))
    causes = tuple(test["flags"])
    expected = SESSION_CAUSES.get(causes, "?")
    if expected == "?":
        return fail("%s: flags %s" % (where, causes))
    if (expected == "handshake-failed") == bool(test["frames"]):
        fail("%s: frames follow exactly the opened sessions" % where)
    accepted, errors, window = {"initiator": set(), "responder": set()}, [], mlspec.limit("e2e-replay-window")
    for number, frame in enumerate(test["frames"], 1):
        nonce, plaintext, container = frame["nonce"], from_hex(frame["plaintext"]), from_hex(frame["container"])
        if container[:13] != bytes([container_kind("TRANSPORT")]) + nonce.to_bytes(8, "big") \
                + (len(plaintext) + TAG).to_bytes(4, "big") or len(container) != 13 + len(plaintext) + TAG:
            fail("%s: frame %d is not kind TRANSPORT at its nonce with plaintext + tag" % (where, number))
        try:
            mlspec.decode_inner(plaintext, "MESSAGE 0x03")
        except mlspec.DecodeError as exception:
            fail("%s: frame %d plaintext %s" % (where, number, exception.code))
        seen = accepted[frame["from"]]
        if seen and nonce + window <= max(seen):
            error = "nonce-below-window"
        elif nonce in seen:
            error = "replayed-nonce"
        else:
            error = frame.get("error") if frame.get("error") == "open-failed" else None
        if frame.get("error") != error:
            fail("%s: frame %d error %s, expected %s" % (where, number, frame.get("error"), error))
        if error is None:
            seen.add(nonce)
        else:
            errors.append(error)
    if (errors[:1] or [None])[0] != (None if expected == "handshake-failed" else expected):
        fail("%s: the first frame error must be %s" % (where, expected))
    if errors.count("open-failed") != (expected == "open-failed"):
        fail("%s: only a TamperedFrame test has one frame that fails to open" % where)
    for number, frame in enumerate(test["frames"], 1):
        if frame.get("error") == "open-failed" and not any(
                (later["from"], later["nonce"]) == (frame["from"], frame["nonce"]) and "error" not in later
                and later["container"] != frame["container"] for later in test["frames"][number:]):
            fail("%s: frame %d fails to open, so the frame as written still opens after it" % (where, number))
    if test.get("error") != expected or test["result"] != ("invalid" if expected else "valid"):
        fail("%s: expected %s, file says %s" % (where, expected, test.get("error")))


# Curve25519 points of low order that the lookup vectors use: zero and a point of order 8.
LOW_ORDER = ("00" * 32, "e0eb7a7c3b41b8ae1656e3faf19fc46ada098deb9c32b1fd866205165f49b800")


def tier2_lookup(group, test, where):
    certificate, now = from_hex(test["certificate"]), test["now"]
    fields = mlspec.decode_certificate(certificate)
    if mlspec.node_id(from_hex(fields["ed25519_key"])).hex() != test["target_node_id"] or not (
        fields["not_before"] <= now + SKEW and now < fields["not_after"] + SKEW
    ):
        fail("%s: the certificate does not validate for target_node_id at now" % where)
    if mlspec.lookup_tag(from_hex(test["salt"]), from_hex(test["target_node_id"])).hex() != test["lookup_tag"]:
        fail("%s: lookup_tag mismatch" % where)
    low = [side for side in ("requester", "responder") if side + "_private" not in test]
    if low != [side for side in ("requester", "responder") if test[side + "_ephemeral"] in LOW_ORDER]:
        fail("%s: exactly the low-order sides lack a private key" % where)
    expected = "low-order-key" if low else ("open-failed" if test["flags"] else None)
    if len(low) > 1 or test.get("error") != expected or test["result"] != ("invalid" if expected else "valid"):
        fail("%s: expected %s, file says %s" % (where, expected, test.get("error")))
    if ("sealed" in test) == (low == ["requester"]):
        fail("%s: the responder seals unless the requester's key has low order" % where)
    if "sealed" in test:
        shared = from_hex(test["shared_secret"])
        if (shared == bytes(X25519)) != bool(low):
            fail("%s: the shared secret is zero exactly for a low-order key" % where)
        key = mlspec.lookup_reply_key(shared, from_hex(test["salt"]), from_hex(test["lookup_tag"]), from_hex(test["requester_ephemeral"]),
                                 from_hex(test["responder_ephemeral"]))
        if key.hex() != test["key"]:
            fail("%s: key mismatch" % where)
        if len(from_hex(test["sealed"])) != len(certificate) + TAG:
            fail("%s: sealed is not certificate + tag" % where)


TIER2 = {"BroadcastVerify": tier2_broadcast, "CertificateVerify": tier2_certificate, "NoiseHandshake": tier2_handshake, "HpkeSeal": tier2_seal,
         "FirstMessage": tier2_first_message, "E2ESession": tier2_e2e_session,
         "LinkTransport": tier2_link, "LookupReplySeal": tier2_lookup}


def check_vectors():
    total = 0
    for path in vector_files():
        document = load(path)
        count = 0
        ids = []
        for group in document["testGroups"]:
            for test in group["tests"]:
                count += 1
                ids.append(test["tcId"])
                where = "%s tcId %d" % (os.path.basename(path), test["tcId"])
                if document.get("tier") == 2:
                    check = TIER2.get(group.get("type"))
                    if check is None:
                        fail("%s: unknown tier 2 group type %s" % (where, group.get("type")))
                    else:
                        check(group, test, where)
                    continue
                if "derivation" in group:
                    derive = DERIVE.get(group["derivation"])
                    if derive is None:
                        fail("%s: unknown derivation" % where)
                    elif derive(test["inputs"]).hex() != test["output"]:
                        fail("%s: derivation mismatch" % where)
                    if "domain" in group and group["domain"] not in mlspec.DOMAINS.values():
                        fail("%s: unregistered domain string" % where)
                    continue
                decode, encode = codec(group)
                data = from_hex(test["encoded"])
                try:
                    fields, result = decode(data)
                    error = None
                except mlspec.DecodeError as exception:
                    fields, result, error = None, "invalid", exception.code
                if result != test["result"]:
                    fail("%s: result %s, expected %s (%s)" % (where, result, test["result"], error))
                elif result == "invalid":
                    if error != test.get("error"):
                        fail("%s: error %s, expected %s" % (where, error, test.get("error")))
                else:
                    if fields != test.get("decoded"):
                        fail("%s: decoded fields differ" % where)
                    if encode(fields) != data:
                        fail("%s: re-encoding differs" % where)
        if count != document["numberOfTests"]:
            fail("%s: numberOfTests %d, found %d" % (relative(path), document["numberOfTests"], count))
        if ids != list(range(1, count + 1)):
            fail("%s: tcIds must be 1..n in order" % relative(path))
        total += count
    return total


def check_one_definition():
    paths = sorted(glob.glob(os.path.join(mlspec.SPEC, "**", "*.md"), recursive=True))
    documents = [(relative(path), open(path, encoding="utf-8").read()) for path in paths]
    for finding in one_definition.restatements(entries("limits.json"), documents):
        fail(finding)


def main():
    check_schemas()
    check_registries()
    check_tables()
    check_decisions()
    check_one_definition()
    total = check_vectors()
    for problem in ERRORS:
        print("FAIL " + problem)
    if ERRORS:
        print("%d problem(s)" % len(ERRORS))
        return 1
    print("spec OK: %d vectors recomputed" % total)
    return 0


if __name__ == "__main__":
    sys.exit(main())

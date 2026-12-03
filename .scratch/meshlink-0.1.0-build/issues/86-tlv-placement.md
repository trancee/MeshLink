# End-to-end TLVs are known only in their placements

Status: done
Type: AFK

## Behavior

The end-to-end TLV registry was one table for every plaintext, so a message could carry `MESSAGE_IDS` or a session message a `CONVERSATION_SEED`, and both decoders accepted it (SPEC_AUDIT 1.3). Each end-to-end TLV now lists its placements; outside them it counts as unknown (critical: `unknown-critical-tlv`; non-critical: ignored). Decoders take a public `Placement`.

## Spec and ADR references

- [D-69](../../../docs/spec/decisions.md#d-69-end-to-end-tlvs-are-known-only-in-their-placements); spec [end-to-end.md](../../../docs/spec/end-to-end.md#plaintext-extensions), [README.md](../../../docs/spec/README.md#tlvs).

## Acceptance criteria

- [x] Misplaced `CONVERSATION_SEED`/`MESSAGE_IDS` fail decode; misplaced non-critical TLVs are ignored; tests red before the fix.
- [x] `tlv-types.json` lists placements; schema requires them; `inner-plaintext.json` groups name their placement; vectors regenerated.

## Proof commands

- `./gradlew :meshlink-core:testAndroidHostTest`
- `python3 tools/spec/gen_vectors.py && python3 tools/spec/check_spec.py`

## Docs to update

`docs/spec/end-to-end.md`, `docs/spec/README.md`, `docs/spec/data/tlv-types.json`, vectors README, D-69.

## Devices needed

None.

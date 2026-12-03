# Secrets are wiped when their owner ends

Status: ready-for-agent
Type: AFK

## Behavior

Long-lived keys are wiped (`SecuredEnd.wipe`, `SymmetricState.destroy`, `IdentityStore`), but link and session ciphers, handshake ephemerals and KEM secrets, `split()` outputs, HKDF intermediates and DH results are left for the garbage collector (CODEBASE_AUDIT S1). Owner decision 2026-12-02: best-effort wiping. A new ADR states the policy: every secret buffer is zeroed when its owner ends (link closed, session evicted, handshake done or failed); on JVM and ART this is best-effort because the collector may have copied it. Bundle the defense-in-depth items: JNI checks in C for lengths the Kotlin wrappers already check, zero `blake2b`'s output on failure (S2), and `memset_s` in `IosKeychain.withAddition` (I3).

## Spec and ADR references

- New ADR (key hygiene); ADR 0002; ADR 0004.

## Acceptance criteria

- [ ] ADR accepted; `LinkCipher` and `EndToEndSession` gain `destroy`, called on close and eviction.
- [ ] Handshake intermediates are zeroed after use; tests observe zeroed buffers.
- [ ] JNI functions reject bad lengths in C; `IosKeychain` uses `memset_s`.

## Proof commands

- `./gradlew check`

## Docs to update

New ADR; threat model.

## Devices needed

None.

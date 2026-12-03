# 0023: Best-effort key wiping

Status: accepted (2026-12-02; 0.1.0 backlog ticket "Secrets are wiped when their owner ends", ticket 98; CODEBASE_AUDIT S1, S2, I3). Version: 2 (amended 2026-12-03, ticket 108).

## Context

- **Need:** an adversary who takes a device after the traffic happened (A7, [threat model](../explanation/threat-model.md)) or reads a heap dump should find as few past keys as possible. Ephemeral keys give links and sessions forward secrecy only if the session keys derived from them are also gone.
- **State before this decision:**
  - Long-lived keys were wiped: rotated static keys (`SecuredEnd`), the chaining key and cipher key of a closed handshake (`SymmetricState.destroy`), the identity seed after it is written (`IdentityStore`).
  - Left to the garbage collector: link and session cipher states, ephemeral X25519 and ML-KEM secret keys drawn by a handshake, DH and KEM shared secrets, HKDF intermediates, `Split()` outputs and the keys a `Rekey()` replaces.
  - The JNI bridge copies fixed-size secrets into stack buffers and zeroes them, but `blake2b` left its output buffer, `GetByteArrayElements` copies were freed without zeroing, and fixed-length reads trusted the Kotlin callers' length checks.
- **Platform limits:**
  - JVM and ART move objects during garbage collection and may leave old copies. Zeroing a `ByteArray` clears the current copy only.
  - Kotlin/Native does not move objects, but nothing guarantees the compiler keeps a store the program never reads again.
  - C compilers may drop a `memset` before `free`; `sodium_memzero` and Darwin's `memset_s` are specified to stay.

## Decision

1. **Owner rule.** Every secret byte array has one owner, and the owner zeroes it when it ends:
   - A **`NoiseHandshake`** ends when it splits, fails or is destroyed. It then zeroes its chaining key, its cipher key and the ephemeral X25519 and ML-KEM secret keys it drew itself. Keys the caller passed in (`NoiseKeys`) stay the caller's.
   - A **Noise step** zeroes each intermediate right after use: DH results, KEM shared secrets, the HKDF pseudorandom key and output, each `MixKey` and `Split()` output once copied into its cipher state, the replaced chaining key, and the `Rekey()` output.
   - A **link** destroys its `LinkCipher` when it is released, and its `LinkHandshake` destroys an unfinished handshake.
   - **`Sessions`** reports each session it drops: on eviction, expiry, wear-out or settlement, and when the node stops. The receipt bookkeeping (`SecuredEnd`) owns the conversation from then on: a message already opened in that session may still need its receipt sealed when the app takes it, until the message expires. It destroys the conversation's ciphers once neither `Sessions` nor an unexpired opened message still holds it.
   - A **first message** (`FirstMessages`) owns its fixed ephemeral X25519 and ML-KEM key pairs through a `MessageOneReplay`, which rebuilds the initiator's handshake after message 1 on demand. The probe that writes message 1 and every rebuilt handshake that reads no answer are destroyed at once. The draft's **`Opening`** destroys the replay once it adopts an answer or is destroyed; **`SecuredEnd`** destroys the opening of each outstanding first message whose message is done, and all of them when the node stops. A responder destroys its handshake after `read`, whether it answered or failed, and a read receipt sent as a first message destroys its replay at once.
   - An **`HpkeContext`** zeroes its key, base nonce and exporter secret when destroyed, and then refuses to seal, open or export. One-shot `Hpke.seal` and `Hpke.open` destroy their context; `sender` and `receiver` zero the KEM shared secret and every key-schedule intermediate.
   - **`Derivations.kdf`** zeroes its extract output; its salt, input key material and output stay the caller's.
   - **`LookupSeal`** zeroes the X25519 shared secret, its own salt buffer and the derived key after each seal or open.
   - **`Lookups`** zeroes the ephemeral key of every request of a lookup when the lookup ends: answered, past its deadline or stopped with the node. An answer zeroes its ephemeral key once sealed, also when a low-order request key refuses the seal.
   - The **sodium provider** zeroes the random seed it drew for a key pair or an encapsulation, and the combined buffers it splits into secret and public parts.
2. **A destroyed cipher refuses work.** A destroyed `CipherState` seals and opens nothing: `NoiseTransport` fails with `CLOSED`, `EndToEndSession.seal` returns `null`, and `LinkCipher.seal` returns `null`, so the link fails the write. No path encrypts with a zeroed key.
3. **Native code checks its own inputs.** The JNI bridge throws `IllegalArgumentException` for an array whose length doesn't fit the primitive, instead of relying on the Kotlin wrappers' checks. It zeroes its stack outputs (`blake2b` included) and every array copy the JVM hands it before releasing that copy. `IosKeychain` zeroes the seed's copy with `memset_s`.
4. **Best effort, stated as such.** On JVM and ART the collector may have copied a secret before it was zeroed. The guarantee is that MeshLink holds no reference to a secret after its owner ends, and that the copy it holds is zeroed, not that no copy exists anywhere in memory.
5. **Not wiped, by design:**
   - The installation identity key and the current static key while the node runs: every handshake needs them. Rotation and deletion follow [ADR 0003](0003-installation-identity-key-model.md).
   - A conversation whose first message was opened but not yet answered: the app may take that message after it expired, and its receipt still opens the session, so wiping would leave a dead session. Its ciphers go to the collector.
   - A dropped conversation that an opened message still needs: it is wiped when that message's entry is forgotten, which happens on the next taken or repeated message after expiry, not at the moment of expiry. Stopping the node does not wipe it.
   - A conversation's secret: drafts waiting for a receipt keep deriving reply-to tags from it until they expire past the clock skew, and an adopted session shares it. It goes with the draft to the collector. A first message's ephemeral key pairs are wiped (decision 1, amendment 2026-12-03).
   - The mesh key (psk) and any key the app passes in configuration: the app owns them.
   - Message payloads, which are the app's data, and the read-only copy of the seed a Keychain read returns (an immutable `CFData`).

## Alternatives

- **Do nothing (rely on the collector):** the current gap. Rejected by the owner (2026-12-02): forward secrecy is a stated guarantee, and keys that outlive their use weaken it on a stolen device.
- **Hold secrets off-heap (`sodium_malloc`, guarded pages) behind a `Secret` handle:** survives a moving collector and can lock pages against swap. It changes every crypto signature in `meshlink-core`, adds a native allocation per handshake step and needs explicit release, which a missed `close` turns into a leak. Rejected for 0.1.0 as too costly for the remaining risk; revisit if an audit or a platform guarantee requires it.
- **Zero only on Kotlin/Native:** iOS gains the most, since its collector doesn't copy. Rejected: the owner rule costs the same everywhere, and one rule is easier to review than two.

## Risks

- **Collector copies stay** on JVM and ART (decision 4).
- **Use after destroy:** a component that keeps a reference to a destroyed cipher gets refusals, not wrong ciphertexts (decision 2). A new owner that forgets to call `destroy` leaves its keys to the collector, as before; review catches it, no gate does.

## Consequences

- **[Threat model](../explanation/threat-model.md):** "Forward secrecy and key compromise" states the wiping guarantee and its limits.
- **[ADR 0002](0002-noise-suites-and-handshake-patterns.md) and [ADR 0004](0004-crypto-provider-libsodium.md):** unchanged; this decision adds hygiene, not primitives.
- **Tests:** a recording provider checks that the DH, KEM and HKDF outputs and the drawn ephemerals of a handshake are zero after it ends, and that destroyed ciphers refuse work. JNI tests check the length refusals.

## Amendments

2026-12-03, remaining owners (ticket 108; CODEBASE_AUDIT follow-up S12):

- **Context:** a review after ticket 98 found secrets still left to the collector: the responder's first-message handshake, the initiator's first-message ephemerals and probe handshake, HPKE contexts and their key schedule, the `kdf` extract output, the lookup seal's shared secret and key, and the ephemeral keys of lookups and their answers. `MessageOne.write` also drew an ML-KEM key pair for every first message and dropped it unwiped when the pattern had no KEM.
- **Change:** decision 1 lists the new owners: first messages, `Opening` and `SecuredEnd`'s outstanding first messages, `HpkeContext`, `Derivations.kdf`, `LookupSeal` and `Lookups`. A first message draws an ML-KEM key pair only for `IKhfs`. Decision 5 keeps only the conversation secret unwiped.
- **Tests:** a shared recording provider in `meshlink-crypto-sodium` checks the HPKE, `kdf`, `LookupSeal` and first-message buffers are zero after each path; `SecuredEndTest` checks a done or stopped first message adopts no answer; `LookupsTest` checks the request and answer keys are zero.

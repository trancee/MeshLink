# A cached certificate lapses at not_after + 30 s

Status: done
Type: AFK

## Behavior

"Validation" made a certificate usable up to `not_after + 30 s` (D-46), but "Static-key rotation" and `Certificates.kt` dropped it at `not_after` (SPEC_AUDIT 3.1). Owner chose D-46 everywhere. Fixing only the cache made `RoutedPeers.update` busy-loop for 30 s, because `SecuredPeerTags` still lapsed the peer key at `not_after`; both now use one `lapseSeconds`.

## Spec and ADR references

- [D-46](../../../docs/spec/decisions.md); spec [identity.md](../../../docs/spec/identity.md#validation).

## Acceptance criteria

- [x] `CertificatesTest` drops a certificate 30 s after `not_after`, not before; red before the fix.
- [x] `RoutedPeersTest` sees a secured routed peer leave at its certificate lapse with no busy loop; red (`UncompletedCoroutinesError`) before the `SecuredPeerTags` fix.

## Proof commands

- `./gradlew :meshlink:testAndroidHostTest --tests '*CertificatesTest' --tests '*RoutedPeersTest'`

## Docs to update

`docs/spec/identity.md` "Static-key rotation".

## Devices needed

None.

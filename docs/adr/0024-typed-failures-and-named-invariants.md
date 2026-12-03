# 0024: Typed failures and named invariants

Status: accepted (2026-12-04; code quality review, ticket 106 "Sealed results and frames: no default branches, no unchecked casts"). Version: 1.

## Context

- **Need:** a step that returns a result type, such as a Noise step returning `NoiseResult`, has to be handled somewhere. The quality review found two bad ways of handling it:
  - **Unchecked casts.** `as NoiseResult.Ok` and `as Opening` turned a real failure into a `ClassCastException`. One of them hid a race: `Links.release()` destroyed a `LinkCipher` outside its write lock, so a writer that had passed the `destroyed` check reached `encrypt`, got `Failed` and crashed on the cast.
  - **Default branches.** An `else` over a sealed type swallowed new variants. `Floods` treated an unknown frame as PRUNE, `Links.accept` ignored every other radio event and `Scanner` cast in its `else`.
- **The fix exposed a second problem.** Making every failure typed adds a branch to each step. Some steps cannot fail on valid inputs:
  - Writing message 1 and message 3 of a link handshake.
  - `split` after a complete handshake.
  - `session()` after a read or written IK answer.
  - The sealer of a secured draft.

  Their failure branches are dead code. They can't be tested, so they break T3, which requires 100% line and branch coverage with no exclusion mechanism ([ADR 0017](0017-testing-architecture.md), [ADR 0022](0022-no-mutation-testing-tool.md)).
- **Telling the two apart is not obvious.** The post-quantum IK answer looks like a step that cannot fail, but it can: encapsulating to a peer's malformed ML-KEM key fails with `INVALID_PUBLIC_KEY`. The test `aPostQuantumFirstMessageWhoseKemKeyCannotBeEncapsulatedToGetsNoAnswerAndIsDropped` showed this.

## Decision

1. **A failure that can happen stays typed.** If a peer, the radio, the clock or a race can cause it, the caller maps it to its own typed outcome:
   - a closed link with a reason,
   - `HandshakeFailed` with a reason,
   - a dropped message,
   - or `null` from a seal.

   This covers:
   - reading any peer frame;
   - a closed or destroyed transport;
   - an invalid certificate;
   - the responder's message 2 write (`ee`, `ekem1`);
   - the post-quantum IK answer write (`ekem1`).

   Each typed failure has a test that reaches it.
2. **A failure that cannot happen names its invariant.** If valid inputs and a correct state machine rule out the failure, the code says so at the call site. It does not branch:
   - **`NoiseResult.expect(invariant)`** returns the value of `Ok`. On `Failed` it throws `IllegalStateException("<invariant>, but the step failed: <failure>")`.
   - **`Draft.sealedBy()`** and **`Draft.opening()`** return the draft's sealer or opening. They throw if the draft is the wrong kind.

   The invariant text reads as a claim, for example `"message 1 carries only public keys"`. If the invariant breaks, the error names the claim that failed, not a cast. `InvariantTest` tests each helper's throw directly, once.
3. **Proof needed before using `expect`:**
   - A comment or the invariant text gives the reason the step cannot fail.
   - No test or fuzz input can reach the failure.

   If a test can reach the failure, decision 1 applies instead. If you are unsure, keep the failure typed: an untested typed branch fails coverage and gets noticed, while a wrong invariant throws on a device.
4. **No unchecked casts, no default branches.** Main code doesn't cast to a sealed subtype (`as NoiseResult.Ok`, `as Opening`, `as RadioEvent.X`). It matches every variant with `when`, or uses one of the helpers above.
   - A consumer that handles only some variants takes a sealed sub-interface. Examples: `RadioEvent.Failure`, `RadioEvent.LinkEvent`, `LinkFrame.Plumtree`. The compiler then checks the narrower `when` for exhaustiveness.
   - Decoding a kind byte that has no meaning throws `IllegalArgumentException`. It does not fall back to a default.

## Alternatives

- **Keep every failure typed, including the ones that can't happen.** Rejected (owner, 2026-12-04, option B): the dead branches either fail T3 or need test-only hooks that force a Noise step to fail.
- **Exclude invariant branches from coverage.** Rejected (option C): Kover has no annotation that excludes a single branch, and an exclusion list is a second thing to keep in sync. It would also hide a real failure that someone wrongly called impossible.
- **`!!` / `error()` inline without a helper.** Rejected: each call site adds its own untested branch for the elvis or the cast. A single tested helper keeps the branch count at zero for its callers and keeps the messages uniform.

## Risks

- **A wrong invariant crashes.** If a step marked impossible can in fact fail, the node throws instead of dropping the input. Decision 3 lowers this risk, and the fuzzing tier ([ADR 0017](0017-testing-architecture.md) decision 9) tries peer input on every read path. Write paths that depend on peer keys stay typed (decision 1).
- **Review-only enforcement.** No gate tells `expect` apart from a typed failure. Reviewers check the reason given for each new `expect`. The compiler's `when` exhaustiveness check covers decision 4 only where no `else` is written.

## Consequences

- **[KOTLIN.md](../../KOTLIN.md) "Code rules"** states decisions 1–4 as coding rules, next to bounded state and naming.
- **[ADR 0017](0017-testing-architecture.md):** T3 stays at 100% with no exclusions. An unreachable failure is restructured according to this decision.
- **[ADR 0023](0023-best-effort-key-wiping.md) decision 2** relies on decision 1: a destroyed cipher refuses work through a typed `null` or `CLOSED`, never through a cast.

## Amendments

None.

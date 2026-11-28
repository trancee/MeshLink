# 0022: No mutation-testing tool

Status: accepted (2026-11-28; 0.1.0 backlog ticket "Prototype mutation testing with mutflow and decide whether to adopt it", ticket 67). Version: 1.

## Context

- **Need:** Kover holds 100% line and branch coverage ([ADR 0017](0017-testing-architecture.md)), which doesn't show that the assertions notice a changed behavior. Mutation testing does. Today each test-first change is checked against mutants written by hand.
- **Candidate:** [mutflow](https://github.com/anschnapp/mutflow) 1.7.1 (Apache-2.0, Kotlin 2.4.x; MeshLink uses Kotlin 2.4.21), driven by the owner's [mutation-testing-agent-toolkit](https://github.com/trancee/mutation-testing-agent-toolkit). Mutants exist only in a second test compilation, `mutatedMain`, so production jars and klibs stay clean.
- **Facts checked (2026-11-28):**
  - mutflow publishes artifacts for `jvm`, `linuxX64` and `mingwX64` only. MeshLink builds an Android library target, `iosArm64` and `iosSimulatorArm64`, and no `jvm()` target.
  - In a Kotlin Multiplatform module the plugin adds `mutflow-annotations` to `commonMain` `implementation`. That would put it in the published POM, and it doesn't resolve for iOS.
  - The plugin instruments `KotlinJvmTarget` and `KotlinNativeTarget` compilations only. Android host tests, and so Robolectric, get no mutated compilation.
  - `MutFlow.underTest` takes a plain block, not a `suspend` one, and keeps its session per thread.
  - The only way to skip one mutation is a `// mutflow:ignore` comment in the production source line.
  - The toolkit (checked at commit `1810ab0`) runs on top of mutflow and adds agents that pick targets and write the wrapped tests, plus a `mutationResults` task that aggregates reports. Its `--kmp` mode covers the JVM target only, needs every declared target to resolve mutflow, and has no Native, Android or JS adapter. Its installer stops on MeshLink ("could not resolve a Kotlin JVM or Multiplatform plugin pin"), because Kotlin is applied by the `build-logic` convention plugins, so it needs manual setup. `mutationResults` doesn't support the Gradle configuration cache, which MeshLink enables globally.
- **Prototype** (branch `prototype/mutflow`, `prototype-67/README.md`, never merged):
  - **Shape A**, a `jvm()` target and the plugin on `meshlink-core` behind `-Pmutflow`, on `Reassembly`: 44 mutations, 42 killed, 2 survived, in about 4.5 s, the same as the module's host tests. One survivor is a real gap: no test reaches the `size > FRAME_SMALL_MAX` boundary. The other is equivalent.
  - **Shape B**, a JVM-only module over the `commonMain` sources of all four library modules behind `-Pmutflow`, on `RadioRegistry` and `MeshLink`: `RadioRegistryTest` lets `release()` be removed (only `meshlink-testing` lifecycle tests catch it). Four wrapped `MeshLinkLifecycleTest` cases gave 34 mutations, 21 killed, 13 survived, in about 20 s. Most survivors are session and L2CAP wiring that suites outside the wrapped set test.
  - Two `MeshLink` mutations make the `runTest` scheduler spin without yielding to interrupts. mutflow then stops the test JVM and leaves every later mutation untested; `runTest(timeout)` doesn't help. The run finishes only with `// mutflow:ignore` on those production lines.
  - Neither shape reaches Robolectric tests, cucumber-kmp scenarios (the generated classes don't call `underTest`, so mutflow doesn't treat them as mutation tests) or iOS.

## Decision

1. MeshLink adopts no mutation-testing tool. No mutflow plugin, artifact or CI job is added, and the dependency register doesn't change.
2. Hand-written mutants stay the check: when a test-first change adds or changes a behavior, the author mutates the code it covers and confirms a test fails, and records any mutant that can't be killed in the ticket or in `docs/agents/lessons.md`.
3. The real gaps the prototype found become tests through an AFK ticket (0.1.0 backlog ticket 83).
4. Revisit mutflow, and the toolkit with it, when both hold: `underTest` (or a test-method wrapper) accepts `suspend` code, and either the plugin instruments the Android Kotlin Multiplatform target or its annotations stay out of `commonMain`.

## Alternatives

- **Shape A, on-demand on pure `commonMain` logic:** cheap to run and found one real gap. But every covered test exists twice, as the plain test and as a `jvmTest` copy wrapped in `MutFlow.underTest`. The `commonTest` originals can't call `underTest`, because `mutflow-runtime` doesn't resolve for Android and iOS. The plugin must stay gated, or the POM and the iOS build break. Rejected: the cost of the copies outweighs one boundary test.
- **Shape B, a gated module with a nightly job:** reaches `MeshLink` and `VirtualAir`, but needs production `// mutflow:ignore` comments for spinning mutations, and wrapped copies of most `meshlink-testing` suites before the survivors mean anything. Rejected.
- **The toolkit on top of shape A:** its agents would write the wrapped copies, which lowers the cost of writing them but not of keeping duplicated tests. It inherits every mutflow limit above and adds manual setup and `--no-configuration-cache` runs. Rejected with mutflow; the revisit triggers (decision 4) cover it.
- **`jvm()` as a real target:** would change the published platform set and the coverage setup for a test tool. Rejected.
- **Another Kotlin mutation tool, such as Pitest with a Kotlin plugin:** not evaluated. Pitest works on JVM bytecode and would face the same Android host-test and iOS limits. Out of scope for this ticket.

## Risks

- **Weak assertions stay undetected** where nobody wrote a mutant. The hand-mutant step (decision 2) is a review habit, not a gate.
- **Hand mutants that hang:** a mutant that stops a loop from making progress hangs a coroutine test instead of failing it (`docs/agents/lessons.md`, "Mutation testing").

## Consequences

- **[ADR 0017](0017-testing-architecture.md):** gains a link to this decision (2026-11-28 amendment).
- **`docs/agents/lessons.md`:** gains a "Mutation testing" section with the prototype's pitfalls.
- **0.1.0 backlog ticket 83:** tests for the `Reassembly` size boundary and for `RadioRegistry.release` by the holder.

## Amendments

None.

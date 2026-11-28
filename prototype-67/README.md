# PROTOTYPE, ticket 67: mutflow mutation testing

Throwaway branch `prototype/mutflow`. Never merge. Question: can mutflow 1.7.1 give MeshLink a useful
mutation signal, and at what cost?

## Facts checked (2026-11-28)

- mutflow 1.7.1 on Maven Central, Apache-2.0, builds with Kotlin 2.4.x (MeshLink: 2.4.21).
- Artifacts only for `jvm`, `linuxX64` and `mingwX64`: no Apple, no Android target.
- In a KMP module the plugin adds `mutflow-annotations` to `commonMain` `implementation`, which
  would leak into the published POM and is unresolvable for iOS. The plugin must stay gated
  behind `-Pmutflow` and must never apply in a normal or publishing build.
- The plugin handles `KotlinJvmTarget` and `KotlinNativeTarget` only. The Android KMP target,
  and so Robolectric host tests, get no `mutatedMain` compilation.
- `MutFlow.underTest(block: () -> T)` takes no `suspend` block, and sessions are keyed by thread.
- The only per-mutation exclusion is a `// mutflow:ignore` comment in production source.

## Shape A: gated `jvm()` target on `meshlink-core`

`./gradlew :meshlink-core:mutflowJvmTest -Pmutflow`, target `Reassembly`, test
`ReassemblyMutationTest` (a copy of `ReassemblyTest` with each action wrapped).

- 44 mutations: 42 killed, 2 survived, 0 timed out.
- Survivors:
  - `(Reassembly.kt:88) 8192 → 8193`: a real gap; no test puts a stream at exactly
    `FRAME_SMALL_MAX` + 1 bytes.
  - `(Reassembly.kt:94) 0 → 1` in `streams.values.any { it.charged > 0 }`: equivalent. `charged` is
    0 or the size of a large stream (above 8192), so `> 1` behaves the same.
- About 4.3–4.5 s warm, the same as `testAndroidHostTest` (4.5 s).
- Mutation tests must live in `jvmTest`: `commonTest` can't call `MutFlow.underTest` because
  `mutflow-runtime` doesn't resolve for Android and iOS.

## Shape B: gated JVM-only module over the library sources

`meshlink-mutation` is included only with `-Pmutflow`. It compiles the `commonMain` sources of
`meshlink-core`, `meshlink-crypto-sodium` (plus its `androidMain` JNI actuals as `jvmMain`),
`meshlink` and `meshlink-testing`. It needs a KMP `jvm()`-only module, because plain
`kotlin("jvm")` rejects `expect`/`actual`.

```sh
./gradlew :meshlink-mutation:mutflowJvmTest -Pmutflow \
  -Pmutflow.targets=ch.trancee.meshlink.internal.RadioRegistry,ch.trancee.meshlink.MeshLink
```

- `RadioRegistryMutationTest`: 1 mutation, 1 survivor. `(PlatformPort.kt:107) release() → removed`
  is caught only by lifecycle tests in `meshlink-testing`, never by `RadioRegistryTest`.
- `LifecycleMutationTest` (4 `MeshLinkLifecycleTest` cases): `start()`/`stop()` suspend, so
  `underTest` must wrap the whole `runTest`, which also mutates the arrange step.
- Two mutations, `(MeshLink.kt:364) isEmpty() → !isEmpty()` and `(MeshLink.kt:369)`, make the
  `runTest` scheduler spin. The thread ignores interrupts, so mutflow aborts the test JVM and leaves
  every later mutation untested. `runTest(timeout = 1.seconds)` doesn't help. Finishing the run
  needed `// mutflow:ignore` on both lines of `MeshLink.kt` (reverted, not committed).
- With those two ignored: 34 mutations, 21 killed, 13 survived. Most survivors are session and
  L2CAP wiring that other `meshlink-testing` suites cover but the 4 wrapped cases don't.
- Survivors are relative to the wrapped tests only. A useful signal would need wrapped copies of
  most suites.
- Clean run (`--no-build-cache --rerun-tasks`): 20.5 s, against 27.5 s for
  `:meshlink:testAndroidHostTest`.

## Not mutable

- Robolectric (`meshlink` Android host tests): the plugin has no Android target support.
  Robolectric would also need a custom runner that routes through `MutFlowRun` and keeps
  `io.github.anschnapp.mutflow` out of the sandbox (mutflow README).
- cucumber-kmp scenarios: the compiler annotates a class only if its own file calls
  `MutFlow.underTest`. Generated feature classes don't, and the step glue lives in other files.
- iOS (`iosArm64`, `iosSimulatorArm64`): no Apple artifacts.

## Cost summary

| Item | Shape A | Shape B |
|---|---|---|
| Build change | gated `jvm()` + plugin per module | gated extra module |
| Test change | wrapped copies in `jvmTest` | wrapped copies in the module |
| Production change | none | `// mutflow:ignore` for scheduler-spinning mutations |
| Covers | pure `commonMain` logic | also `meshlink`, `RadioRegistry`, VirtualAir |
| Run time | about 4.5 s per module | about 20 s |

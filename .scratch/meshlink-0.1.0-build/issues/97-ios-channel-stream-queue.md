# iOS CoC streams run on the radio queue

Status: blocked (by ticket 33)
Type: AFK

## Behavior

`IosChannel` schedules its streams on the main run loop but reads, writes and closes them on the radio queue (CODEBASE_AUDIT I1). `NSStream` isn't documented as safe to use from two threads, and a busy main thread delays the radio. The streams now deliver their events on the radio queue (`CFReadStreamSetDispatchQueue`, `CFWriteStreamSetDispatchQueue`), so every stream call happens there; closing unsets the queue.

## Owner decision (2026-12-02)

Option C: not in the radio-robustness PR. ADR 0009 keeps the main run loop until a device run has used the dispatch queue. Run ticket 33's `link-coc` with the current code first, then the dispatch-queue variant on the same phones, so each run changes one variable.

## Spec and ADR references

- ADR 0009 (bake-off scheduled the streams on the main run loop); Constitution T3 (`config/thin-adapters.txt`).

## Acceptance criteria

- [ ] `IosChannel` sets each stream's dispatch queue to the radio queue and no longer uses `NSRunLoop`.
- [ ] Compiles for `iosArm64`; the `link-coc` run of ticket 33 proves it on phones.

## Proof commands

- `./gradlew :meshlink:compileKotlinIosArm64`

## Docs to update

KDoc of `IosChannel`; ADR 0009 note on stream scheduling.

## Devices needed

Ticket 33 (`link-coc`).

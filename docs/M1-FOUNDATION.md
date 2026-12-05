# M1 — Foundation & Domain Contracts

Status: implementation started on feat/m1-foundation.

## Scope
- M1.1: Gradle project skeleton, Android manifest, version catalog.
- M1.2: Pure Kotlin models for engine state, feature keys, snapshots, telemetry, and Network Shield.
- M1.3: Single-writer event-driven BoosterStateMachine; side effects are emitted separately.
- M1.4: JVM tests for duplicate/concurrent events, stale async completions, and dirty-snapshot recovery.

## State-machine invariants
- Only the actor coroutine writes BoosterState.
- Events are processed sequentially through a channel.
- Every asynchronous completion is matched against both sessionId and generationId.
- DEGRADED is represented by degradedFeatures, not a top-level phase.
- Side effects are emitted as BoosterEffect; adapters report completion as a new event.
- Unresolved restore entries keep the engine in RESTORING; they are not silently marked complete.

## Build environment
- JDK 17, Android SDK Platform 36, Gradle 8.13.
- Android Gradle Plugin 8.13.2, Kotlin 2.2.21.

The repository does not yet include Gradle wrapper scripts/JAR. Generate them locally with Gradle 8.13 (gradle wrapper --gradle-version 8.13) before using ./gradlew.

## Production startup ordering constraint
- `BoosterStateMachine.effects` is a non-replaying SharedFlow. A cold-start recovery effect can be missed if `initialize()` runs before its collector is active.
- In M3 `GameWatcherService` / the owning coordinator, start and confirm the `effects` collector before calling `initialize()`. Do not rely on merely launching a collector and assuming it has subscribed.
- Keep the collector alive for the engine owner's lifetime; route `RecoverDirtySnapshot` to the snapshot recovery coordinator and dispatch its sessionId/generationId-bound completion event back to the state machine.
- Add a service-startup integration test proving dirty-snapshot recovery is observed when the service starts from a cold process.

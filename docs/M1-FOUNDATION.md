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

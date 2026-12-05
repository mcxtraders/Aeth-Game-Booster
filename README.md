# Aeth Game Booster

Android-first game session manager and system tuning companion.

## Current milestone
M1 — Foundation & Domain Contracts is being implemented on feat/m1-foundation. See docs/M1-FOUNDATION.md.

## Architecture direction
- Native Android app, Kotlin-first, Jetpack Compose planned for the UI layer.
- Clean Architecture with pure Kotlin domain contracts.
- Single-writer state machine using sequential events and immutable StateFlow state.
- Transactional snapshot-before-mutate and per-feature recovery.
- Android/OEM capabilities are best-effort and explicitly reported; no unsupported FPS, ping, or process-killing claims.

The main branch is kept untouched while milestone work is developed on feature branches.

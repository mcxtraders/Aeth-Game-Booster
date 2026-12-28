# Xshift — Boost Your Games

Xshift is an Android game-session companion focused on reliable game detection, reversible device tuning, and clear reporting of OEM capability limits.

> Repository identity remains **Aeth-Game-Booster**. The product and application brand is **Xshift**.

## Current build
- Android application shell with a native Jetpack Compose dashboard.
- Dark Xshift visual identity with a chartreuse accent.
- No device settings are modified by the current UI foundation.

## Engineering principles
- Kotlin-first native Android app.
- Clean Architecture and a single-writer state machine.
- Snapshot-before-mutate and explicit restore handling.
- Best-effort OEM capabilities; no unsupported FPS, ping, or process-killing claims.

## Build
- JDK 17
- Android SDK Platform 36
- Gradle 8.13 / Android Gradle Plugin 8.13.2
- Kotlin 2.2.21

The repository currently does not include Gradle wrapper scripts/JAR. Generate the wrapper locally with Gradle 8.13 before using `./gradlew`.

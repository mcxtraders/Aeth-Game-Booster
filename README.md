# Xshift — Boost Your Games

Xshift is an Android game-session companion focused on reliable game detection, reversible device tuning, and clear reporting of OEM capability limits.

> Repository identity remains **Aeth-Game-Booster**. The product and application brand is **Xshift**.

## Current build
- Native Jetpack Compose dashboard with Xshift dark / chartreuse identity.
- Local game library backed by Android SharedPreferences.
- Installed launcher-app discovery and one-tap launch for saved games.
- Local session label with a manual end-session control.
- No device settings are modified; game detection and reversible tuning are not yet wired to OEM APIs.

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


CI builds run on GitHub-hosted Android SDK images; successful debug APKs are published as workflow artifacts.

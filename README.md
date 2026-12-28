# Xshift — Boost Your Games

Android Game Space foundation using Kotlin and Jetpack Compose.

## Build 0.3.0
- Dark game lobby with Explore / Handheld / Gamepad navigation.
- Installed-app discovery runs on Dispatchers.IO.
- Local game library with add, remove, and launch actions.
- User-triggered floating overlay permission flow and closeable overlay service.
- Shizuku API/provider dependencies added as the privileged-backend integration foundation.

## Honest capability status
- Overlay is currently a basic closeable floating label, not a full telemetry HUD.
- Shizuku is included but not yet connected to a UserService; no privileged shell commands are run.
- No CPU/GPU clock control, universal FPS reader, RAM cleaner, or thermal-policy modification is claimed.
- Usage access, notification listener, DND and accessibility onboarding remain future work.
- Overlay starts only after explicit user action and overlay permission.

Build with JDK 17, Android SDK 36, and `gradle :app:testDebugUnitTest :app:assembleDebug`.
Repository remains **Aeth-Game-Booster**; app branding is **Xshift**.
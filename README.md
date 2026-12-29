# MUNYAR AI for Android

Voice-first, multi-model Android agent. The initial scaffold establishes the native app, permission-aware control boundary, provider routing contracts, and CI checks.

## Status
Foundation scaffold — not a complete phone-control agent yet. Screen capture and Accessibility automation require explicit Android user grants and are implemented as separate, auditable capabilities.

## Requirements
- Android Studio Ladybug or newer
- JDK 17
- Android SDK 35
- Gradle wrapper (generate from Android Studio if absent)

## Build
```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

## Architecture
- `app`: Compose UI and app entry point
- `core/agent`: task state and execution contracts
- `core/ai`: provider routing and capability contracts
- `core/security`: API-key storage boundary
- `core/android-control`: permission-aware Android interaction contracts

## Security
Never commit provider API keys. User keys are stored through Android Keystore-backed encryption in a later integration step. Screen capture is user-initiated and must use Android MediaProjection consent. Accessibility service must be explicitly enabled by the user and must not bypass app/system security controls.

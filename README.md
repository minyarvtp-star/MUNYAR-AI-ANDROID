# MUNYAR AI for Android

A native Android foundation for a voice-first, multi-provider AI agent.

## Current status

This repository contains the initial Android app shell, modular Kotlin architecture, model-routing contract, task-state model, security boundary, and automated CI workflow. It is a foundation build, not yet a complete phone-control assistant.

## Requirements

- Android Studio with Android SDK 35
- JDK 17
- Gradle 8.9

## Build and test

From the repository root:

```bash
gradle testDebugUnitTest
gradle assembleDebug
```

The GitHub Actions workflow installs the Android SDK, runs unit tests, builds the debug APK, and uploads the APK as a workflow artifact when successful.

## Modules

- `app`: Android application and Jetpack Compose interface
- `core/agent`: task state and orchestration data types
- `core/ai`: model capability and quota-aware routing
- `core/security`: secret-storage interface; secure implementation still required
- `core/android-control`: permission-aware device-action contracts

## Security and Android permissions

- Never commit provider API keys or signing credentials.
- The production secret store must use Android Keystore-backed encryption.
- Screen capture must use Android MediaProjection and its explicit user-consent flow.
- Accessibility automation must be opt-in, clearly disclosed, and limited to user-authorized actions.
- Background execution must respect Android foreground-service and battery restrictions.

## Next implementation milestones

1. Implement provider adapters and user-managed API-key storage.
2. Add explicit voice input/output and conversation state.
3. Add MediaProjection capture and on-device OCR with clear session indicators.
4. Implement the AccessibilityService with confirmation gates for sensitive actions.
5. Add integration, lifecycle, permission, and security tests.

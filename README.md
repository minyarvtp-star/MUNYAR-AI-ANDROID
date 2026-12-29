# MUNYAR AI for Android

Native Android AI-agent project built with Kotlin and Jetpack Compose.

## Product direction

End users do not enter provider API keys or select AI vendors. The Android app talks to the MUNYAR AI gateway, which owns provider selection, credentials, quotas, abuse controls, and model routing on the server side.

## Android

- Minimum Android: 8.0 (API 26)
- Target SDK: 35
- Kotlin + Jetpack Compose
- HTTPS-only gateway communication
- No provider credentials embedded in the APK

## Backend requirement

The app expects the MUNYAR AI gateway at `https://munyar-ai-api.onrender.com` with a `POST /v1/chat` endpoint. The gateway must be deployed and configured with operator-managed provider credentials before live AI requests can succeed. Those credentials must never be shipped in the APK or requested from end users.

## Android permissions

Microphone, screen capture, and accessibility automation are separate opt-in capabilities. Android requires explicit runtime/system consent for these features. The app must request permissions in context and must not attempt to bypass OS controls.

## Build and tests

```bash
gradle testDebugUnitTest
gradle assembleDebug
```

# MUNYAR AI for Android

Native Android AI-agent project built with Kotlin and Jetpack Compose.

## Product direction

End users do not enter provider API keys or select AI vendors. The Android app talks to the MUNYAR AI gateway. The gateway owns the Gemini credential and model configuration.

## Android

- Minimum Android: 8.0 (API 26)
- Target SDK: 35
- Kotlin + Jetpack Compose
- HTTPS-only gateway communication
- No provider credentials embedded in the APK
- Optional Arabic speech input through Android speech recognition
- Optional spoken assistant replies through Android text-to-speech
- Agent task lifecycle core with explicit wait-for-user and verification states

## Gemini gateway

The deployed gateway is:

- Base URL: `https://munyar-ai-api.onrender.com`
- Chat: `POST /v1/chat`
- Health: `GET /health`
- Provider: Google Gemini
- Model: `gemini-4-hydrogen`
- API: Gemini Interactions API
- Privacy: requests use `store: false` by default

Configure `GEMINI_API_KEY`, `GEMINI_MODEL`, and optionally `GEMINI_INTERACTIONS_URL` only in Render's environment settings. Never commit credentials or embed them in the Android app.

## Privacy and release restrictions

See [PRIVACY.md](PRIVACY.md). The current free Gemini API quota may be used by Google to improve its services and may be reviewed by humans. Do not send sensitive or confidential content. Google's Gemini API terms restrict use to professional/business purposes and prohibit API clients directed to or likely to be accessed by people under 18. The in-app adult/professional confirmation is self-attestation only. Confirm the intended audience and terms compliance before public release.

## Android permissions and automation

Microphone, screen capture, and accessibility automation are separate opt-in capabilities. Android requires explicit runtime/system consent. The app must request permissions in context and must not bypass OS controls. These capabilities are not advertised as complete until their Android services and end-to-end tests are implemented.

## Build and tests

```bash
cd server
npm test
npm run check
cd ..
gradle testDebugUnitTest
gradle assembleDebug
```

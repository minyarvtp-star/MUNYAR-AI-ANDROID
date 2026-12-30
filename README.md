# MUNYAR BRAIN — Voice-first Android

MUNYAR BRAIN is a voice-native conversational assistant. The user interface is intentionally voice-only: there is no text composer, text-chat destination, transcript view, or fallback text conversation.

## Product experience

- One focused home screen with a branded live-audio orb, session status, and one primary start/stop control.
- Arabic-first, RTL-friendly visual system built with Kotlin, Jetpack Compose, and Material 3.
- Natural spoken conversation, follow-up questions, discussion, interruption/barge-in, and spoken responses.
- The microphone permission is requested only when the user starts a voice session.
- The app does not run Android SpeechRecognizer or Android TextToSpeech and does not create or persist a conversation transcript.
- Audio is streamed directly to the configured live speech model and returned audio is played through Android AudioTrack.

## Voice architecture

1. Android AudioRecord captures mono PCM16 audio at 16 kHz.
2. OkHttp WebSocket streams audio frames to the MUNYAR gateway at /v1/live.
3. The gateway proxies the session to the configured Gemini Live model using a server-side API key.
4. Model audio output (PCM16 at 24 kHz) is streamed back and played by Android AudioTrack.
5. Voice function calls can search the shared knowledge base or publish an explicitly requested contribution.

No provider secret is embedded in the APK. The gateway owns GEMINI_API_KEY, GEMINI_LIVE_MODEL, and GEMINI_LIVE_VOICE. Provider quotas and availability apply; the app does not promise unlimited free usage.

## MUNYAR BRAIN 0.11.0 — major phone-agent upgrade

This development phase adds:
- A dedicated Android microphone foreground service with an ongoing session notification and stop action.
- Runtime permission flow for microphone and Android 13+ notifications.
- Bluetooth permission requested only when the user selects a Bluetooth headset.
- An optional floating MUNYAR launcher; Android's overlay special access is requested only when enabled.
- One-tap voice start from the floating launcher (subject to microphone permission).
- Model-generated multi-step task plans, shown to the user for review and explicit approval before execution.
- Sequential allowlisted actions, progress reporting, and cancellation between steps.
- Task plan lifecycle tests and a documented least-privilege permission model.

Current actions remain deliberately limited to opening supported apps, web search, and Android Settings. This release does not automate arbitrary taps, read other apps' screens, send messages, publish content, make purchases, or alter accounts.

## Phone agent capabilities

The voice agent can request a constrained set of native Android actions:
- Open supported installed apps (Facebook, Instagram, WhatsApp, YouTube, Chrome, Telegram, Maps).
- Open a web search in the default browser.
- Open Android Settings.

Actions are executed locally by the Android app through explicit Intents. Unknown actions and unsupported apps are rejected. This phase does not use AccessibilityService, arbitrary screen tapping, screen scraping, text injection, or silent message/post/purchase actions. See [Phone Agent Architecture](docs/PHONE_AGENT_ARCHITECTURE.md).

## Shared knowledge

- The voice agent can search shared approved Q&A before answering knowledge questions.
- It can add a valid contribution immediately when a user explicitly asks to teach/share it.
- Responses do not identify contributors.
- Basic sensitive-data checks are applied. Do not submit passwords, access tokens, financial details, or other confidential data.
- Contributions from users may be inappropriate or inaccurate; project owners are not responsible for user-submitted material.

## Build and verification

- Android min SDK 26, target SDK 35, JDK 17.
- gradle testDebugUnitTest
- gradle assembleDebug

CI creates a debug-signed APK for installation and testing. It is not a Play Store release signature.

## Known release gates

- A successful CI build verifies source compilation, unit tests, APK generation, and debug signature only.
- A real upstream Gemini Live handshake and two-way audio test still require a configured provider key and a deployed gateway.
- Microphone routing, speaker playback, echo cancellation, interruptions, network recovery, and long-session behavior must be verified on physical Android devices before production release.
- Provider usage is subject to the selected model's current quotas and terms.

MUNYAR BRAIN 0.11.2 adds explicit live-session setup diagnostics and approved native actions for alarms, timers, dialer handoff, and map destination lookup.

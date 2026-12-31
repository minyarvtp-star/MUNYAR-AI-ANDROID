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

## Phone agent capabilities (0.21.0)

The user may explicitly enable the Android Accessibility Service to let MUNYAR inspect the active app's exposed accessibility tree and interact with visible controls. Supported primitives include:
- Discover and open launcher-visible installed apps by their displayed name.
- Inspect visible text, accessibility labels, resource IDs, and approximate element positions.
- Click a unique visible text target or accessibility resource ID; use coordinate gestures only after user confirmation.
- Scroll, go back, return home, and enter text into a safe focused editable field.
- Clear or select all text in a safe focused field, and request the focused editor's IME action (Search/Enter/Done/Next/Go/Send) on Android 11+.
- Inspect optional, user-consented screen frames; secure/protected windows remain unavailable.

The field-editing actions reject password fields, unknown editable fields, financial-package screens, and screens matching sensitive-content rules. Coordinate gestures are not eligible for automatic execution because their target cannot be semantically classified. These safeguards are conservative heuristics, not a guarantee that every financial app or sensitive flow can be identified.

Important limits: the current live task schema still prepares one action at a time. A generic multi-step in-app search workflow, reliable wait/retry/state recovery, complete clipboard support, and universal app compatibility are not yet implemented. Apps that expose no useful accessibility nodes, use custom-rendered canvases, or mark windows secure may not be controllable. The service must be enabled by the user in Android Settings.

See [Phone Agent Architecture](docs/PHONE_AGENT_ARCHITECTURE.md).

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

MUNYAR BRAIN 0.12.0 adds explicit live-session setup diagnostics and approved native actions for alarms, timers, dialer handoff, and map destination lookup.


## MUNYAR BRAIN 0.22.0 — live spatial screen map
- Ordinary phone actions (tap, long-press, swipe, typing, clear/select-all, IME, scroll, navigation and app launch) execute directly after the user's request; confirmation is reserved for purchase, payment and money-transfer completion.
- Accessibility elements are indexed with normalized screen bounds, role, label and view ID. The current map is cached locally for up to five minutes and refreshed after window, content, focus and scroll events.
- ML Kit OCR adds visual text-line bounds to the same map. Keyboard keys are mapped individually when the active keyboard exposes them through Android Accessibility.
- Live capture is sampled more frequently and at a higher working resolution. Frames remain ephemeral; password/OTP contents are neither indexed nor sent to the model.
- Coordinates are hints, not permanent truth: targets must be revalidated against the current screen before actions. Android permission/security surfaces and protected windows remain controlled by Android.
- OCR currently uses the bundled Latin ML Kit recognizer; Arabic labels are obtained primarily from the Accessibility tree. Custom canvas controls without accessibility metadata may only be approximated visually.


<!-- CI rerun after Kotlin duplicate-declaration fix. -->


## MUNYAR BRAIN 0.25.0 — PhoneDive-inspired migration increment

- Reviewed PhoneDive's Kotlin/Android architecture: AccessibilityService-based control, semantic screen observations, target freshness checks, command execution, live voice adapters, and local instant commands.
- Added a conservative Arabic-aware target resolver: unique exact matches are preferred, unique partial matches may be used, and ambiguous targets are rejected.
- Enriched the screen map with element identity, revision/fingerprint and actionable state; optional screen frames receive matching numbered Set-of-Marks hints.
- Added deterministic unit tests for Arabic normalization and ambiguity handling.
- Kept the existing MUNYAR voice gateway, safety gates, and native Android architecture. This is an incremental migration, not a claim of full PhoneDive feature parity.
- See [PhoneDive migration review](docs/PHONE_DIVE_MIGRATION.md).


## MUNYAR BRAIN 0.26.0 — bilingual launcher matching
- Ported and adapted PhoneDive's bilingual Arabic/English app-name matching engine into the Android launcher resolver.
- Matching now uses bilingual concept synonyms, Arabic/Latin consonant skeletons, phonetic normalization and edit-distance scoring.
- Launcher results are collapsed by package and equal-confidence collisions are rejected instead of guessing.
- Added an in-app About attribution (Omar Altamimi, https://omartamimi.com, and https://github.com/tamtom/phonedive) plus GPLv3/NOTICE files for the adapted upstream component.
- This increment improves app discovery and launch matching; it does not claim full PhoneDive parity or universal control of every app.


## MUNYAR BRAIN 0.27.0 — bounded in-app text search
- Added `scroll_until_text`: searches the current Android accessibility tree, scrolls a visible container forward up to eight times, and re-checks after every scroll.
- The action only locates text; it never taps or submits anything. The next planner turn inspects the updated screen and chooses a separate action.
- Exact unique matches are preferred; ambiguous results are rejected instead of guessing.
- Existing payment/transaction target checks and password/OTP protections remain in force.

## MUNYAR BRAIN — Android quick controls (in progress)
- Added a Quick Settings tile so the user can open MUNYAR directly from the Android notification shade.
- Added a resizable home-screen widget with a one-tap entry point to the voice session.
- Both entry points use the existing microphone permission flow; neither bypasses Android runtime permissions or starts hidden microphone capture.
- The existing floating launcher remains available as the third in-app control surface.
- Hardware volume-button push-to-talk and Android Default Assistant integration remain separate follow-up tasks; they are not claimed as implemented in this increment.

# MUNYAR BRAIN — Arabic-first Android phone agent

MUNYAR BRAIN is a native Android voice assistant and phone agent built with Kotlin and Jetpack Compose. It combines Gemini Live speech-to-speech with an opt-in Android accessibility bridge and temporary screen vision.

## Current phone-control capabilities

After the user explicitly enables the Android Accessibility service, the agent can:

- Discover and open launcher-visible installed apps by their displayed name.
- Inspect visible accessibility elements, labels, resource IDs, and approximate screen positions.
- Read temporary OCR text from a user-approved screen-sharing session.
- Tap a visible text element or accessibility resource ID; use coordinate taps when a custom control has no semantic click action.
- Long-press, swipe, scroll, go Back, and return Home.
- Enter user-provided text into a focused, non-password editable field and invoke the Search keyboard action only when Android exposes search-like field metadata.
- Execute a task as small verified steps: inspect the screen, perform one action, inspect again, stop on failure, and allow cancellation.

This is native Android automation, not a WebView wrapper. It uses Android AccessibilityService, AccessibilityNodeInfo, GestureDescription, MediaProjection, and on-device ML Kit OCR.

## Voice architecture

1. Android AudioRecord captures mono PCM16 audio at 16 kHz.
2. OkHttp WebSocket streams audio frames to the configured MUNYAR gateway at /v1/live.
3. The gateway proxies the session to Gemini Live using a server-side API key.
4. Model audio output is streamed back and played through Android AudioTrack.
5. When the user separately approves screen sharing, frames are processed locally for OCR and may be streamed as temporary visual context to the configured live model.

No provider secret is embedded in the APK. The gateway owns GEMINI_API_KEY, GEMINI_LIVE_MODEL, and GEMINI_LIVE_VOICE. Provider quotas and availability apply; the app does not promise unlimited free usage.

## Permissions and user control

- Microphone: requested when the user starts a voice session.
- Accessibility: the user must enable MUNYAR BRAIN in Android Accessibility settings. Android does not permit an app to silently grant itself this access.
- Screen sharing: Android displays its own system consent prompt; the user can stop capture through the system or the ongoing notification.
- Notifications: requested on Android 13+ for the foreground voice service.
- Bluetooth Connect: requested only when Bluetooth audio routing is selected.
- Display over other apps: optional, only for the floating launcher.

## Safety boundaries and limitations

- Password fields, detected OTP/security-code fields, and known financial app/screen patterns are blocked by local checks. These are defensive heuristics, not a guarantee that every third-party app labels its fields correctly.
- The agent must not read or extract passwords, OTPs, payment credentials, or private financial information.
- It must not silently send messages, publish content, make purchases, transfer money, delete user data, or complete other consequential actions.
- Android protected windows, permission dialogs, secure surfaces, OEM-specific screens, and apps that expose no accessibility information may prevent automation.
- Screen content shared with Gemini is sent to the configured provider for inference. The app does not persist captured frames or OCR summaries, but provider-side handling is governed by that provider's terms and settings.
- The user can stop the voice session or cancel an active task at any time.

The app does not promise unrestricted control of every app. Android permissions, secure surfaces, and app-specific protections remain in force.

## Build and verification

- Android min SDK 26, target SDK 35, JDK 17.
- Run Android unit tests with `gradle testDebugUnitTest`.
- Build a debug APK with `gradle assembleDebug`.
- CI verifies gateway tests, Android unit tests, APK assembly, and debug signature. A debug-signed APK is for installation/testing, not a Play Store release.

## Physical-device acceptance

A successful CI build does not prove that all apps expose usable accessibility trees or that audio routing works on every OEM device. Validate app discovery, screen inspection, tapping, typing, scrolling, screen-share start/stop, speaker, earpiece, Bluetooth, interruption, network recovery, and cancellation on the target phone.


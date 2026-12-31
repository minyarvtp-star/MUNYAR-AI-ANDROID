# MUNYAR BRAIN — Android phone-agent architecture

## Current implementation

MUNYAR BRAIN connects a native Android client to a Gemini Live gateway. It is not limited to launching apps: it includes an opt-in Android AccessibilityService, native gestures, and a separate user-consented screen-vision service.

### Phone actions

The model may request one bounded action at a time:

- Open any launcher-visible installed app by displayed name.
- Inspect the current visible accessibility tree.
- Tap a unique visible text label or view resource ID.
- Tap by normalized screen coordinates when semantic click actions are unavailable.
- Long-press, swipe, scroll, type into the focused editable field, invoke a search-only IME action when field metadata identifies a search box, press Back, and go Home.
- Open a web search, Settings, dialer handoff, map destination, alarm, or timer using Android intents.

The Android client validates each action and executes it locally. Unknown action names are rejected. A task is advanced step by step: the client reports the result, asks the model to inspect the screen again, and stops on failure or cancellation.

## Screen understanding

- AccessibilityNodeInfo supplies visible labels, hints, resource IDs, editable/clickable state, and screen bounds when the target app exposes them.
- MediaProjection is started only after the user accepts Android's system screen-sharing prompt.
- ML Kit OCR runs on-device. When local safety checks pass, a compressed frame can be sent over the live session as temporary visual context.
- Captured frames and OCR summaries are kept in memory only by this app and are discarded when the screen-vision service stops.

## Permission model

- Accessibility access is explicitly enabled by the user in Android settings. The app cannot grant itself this permission.
- Microphone access is requested when starting a voice session.
- Screen capture requires a separate Android system consent prompt.
- Bluetooth permission is requested only when the user chooses a Bluetooth route.
- Overlay access is optional and used only for the floating launcher.
- The app does not request contacts, SMS, call-log, location, or broad storage access.

## Safety boundaries

- Password and password-like fields are never typed into or read.
- OTP/security-code markers and known financial app/screen patterns cause local screen inspection and automation to fail closed.
- Buttons with high-impact labels such as send, publish, buy, pay, transfer, delete, or confirm are rejected by the current text-action guard.
- The agent must not complete payments, money transfers, purchases, message sending, publishing, destructive account changes, or other consequential actions.
- Heuristic checks cannot guarantee perfect classification of every third-party app. If the screen or target is ambiguous, execution must stop rather than guess.
- Android secure windows, permission prompts, protected system surfaces, and OEM-specific app implementations may remain inaccessible.

Screen sharing sends visual frames to the configured AI provider for inference when the user has enabled capture. Provider-side data handling is governed by that provider's terms; do not describe this as local-only processing.

## Validation

CI must pass:
- Node gateway tests, including the live phone-action round-trip.
- Android unit tests.
- Debug APK assembly and signature verification.

CI does not prove that a given app is installed, that it exposes accessibility nodes, or that audio and screen sharing work on a physical device. Physical-device acceptance remains required.

## Technical references

- [Android AccessibilityService](https://developer.android.com/guide/topics/ui/accessibility/service)
- [Android AccessibilityNodeInfo](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo)
- [Android MediaProjection](https://developer.android.com/media/grow/media-projection)
- [Android intents](https://developer.android.com/guide/components/intents-common)
- [Gemini Live API](https://ai.google.dev/gemini-api/docs/live)
- [Gemini Live function calling](https://ai.google.dev/gemini-api/docs/live-tools)

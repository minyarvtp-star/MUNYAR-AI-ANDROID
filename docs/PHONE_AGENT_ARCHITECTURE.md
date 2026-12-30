# MUNYAR BRAIN — Phone Agent foundation

## Scope in this phase

This branch adds a constrained, native Android action bridge to the existing Gemini Live speech session.

Supported actions:
- Open a small allowlist of common installed apps: Facebook, Instagram, WhatsApp, YouTube, Chrome, Telegram, and Maps.
- Open a web search in the user's default browser.
- Open Android system Settings.

The model requests an action through Gemini Live function calling. The gateway forwards only recognized phone-action calls to the connected Android client. The Android client validates the action name, executes it locally through an Android Intent, and returns a bounded result to the gateway and model.

## Safety boundaries

- No arbitrary taps, swipes, screen scraping, text injection, or background UI automation.
- No sending messages, posting content, purchases, account changes, or other consequential actions.
- No Accessibility Service is declared or enabled by this implementation.
- Unknown apps/actions are rejected. An app must be on the explicit allowlist and installed.
- Web search opens a browser URL; it does not silently submit forms or perform transactions.
- No audio, transcript, or screen content is persisted by this bridge.
- The Gemini provider key remains server-side.

These limits are intentional. Android documents AccessibilityService as a specialized accessibility tool, not a general-purpose automation API. Any future accessibility-based capability must have a legitimate accessibility purpose, clear user-facing disclosure, explicit system enablement, and a separate policy review.

## Protocol

1. Gemini emits `toolCall.functionCalls`.
2. The gateway forwards phone-action calls as WebSocket text frames.
3. Android maps the allowlisted function to a native Intent.
4. Android sends `toolResponse.functionResponses` with the original call ID.
5. The gateway validates action names, response size, and call count before forwarding to Gemini.

The gateway rejects malformed audio/tool frames. Phone-action responses are limited to three calls per frame and 4 KB per response.

## Validation

CI must pass:
- Node gateway tests, including phone-action tool-call round-trip.
- Android unit tests.
- Debug APK assembly and signature verification.

CI does not prove that a given app is installed on a physical device or that OEM-specific Android behavior is identical. Physical-device validation remains required.

## Official technical references

- Gemini Live API function calling and tool configuration: https://ai.google.dev/gemini-api/docs/live
- Gemini Live API asynchronous function calling: https://ai.google.dev/gemini-api/docs/live-tools
- Android package visibility: https://developer.android.com/training/package-visibility
- Android intents and common actions: https://developer.android.com/guide/components/intents-common
- Android AccessibilityService guidance: https://developer.android.com/guide/topics/ui/accessibility/service
- Android foreground service types (for a later always-on microphone phase): https://developer.android.com/develop/background-work/services/fgs/service-types

## Deferred work

- On-device confirmation flow for consequential actions.
- Explicit user-selected default assistant / assistant role integration.
- A user-visible task plan with step-by-step progress and cancellation.
- Foreground microphone service and notification lifecycle, subject to Android version and Play policy constraints.
- Broader app integrations via supported public APIs or Android intents.
- Accessibility functionality only if a genuine accessibility use case is defined and policy-compliant.


## Major upgrade 0.11.0

### Foreground voice lifecycle
- Voice sessions are owned by a dedicated Android microphone foreground service.
- The notification shows the active session and provides a stop action.
- The app requests microphone permission before starting the service and notification permission on Android 13+.
- Bluetooth connect permission is requested only when the user chooses a Bluetooth route.

### Optional floating launcher
- The floating MUNYAR launcher is opt-in and uses Android's special overlay settings screen.
- The overlay only opens the app. It does not capture screen content or control other apps.
- The user can disable it from the main interface or close it from the bubble.

### Confirmed task plans
- Gemini may prepare a short plan containing only allowlisted actions.
- The app displays the goal and steps before execution.
- The user must press "موافقة وتنفيذ"; cancellation is always available.
- The executor stops the plan at the first failed step and reports the result.
- Current supported plan actions remain limited to opening supported apps, opening web search, and opening Android Settings.

### Android permission model
- Microphone: required to start live voice; requested at runtime.
- Notifications: requested on Android 13+ so the foreground session notification can be shown.
- Bluetooth Connect: requested only when Bluetooth routing is selected on Android 12+.
- Display over other apps: optional special access, requested only when enabling the floating launcher.
- No AccessibilityService, contacts, SMS, call log, location, camera, screen capture, or broad storage permissions are requested.

### Privacy and execution
- The foreground service retains audio only in the live streaming pipeline; this feature does not add raw-audio or transcript storage.
- The overlay does not read the screen.
- All state-changing or external side-effect actions are excluded from the plan allowlist. Future additions require an explicit confirmation design and separate tests.

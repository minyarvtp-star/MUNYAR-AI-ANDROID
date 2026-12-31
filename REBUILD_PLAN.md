# MUNYAR BRAIN — PhoneDive Android parity rebuild

This branch is the isolated rebuild track. The existing `main` branch and the previous migration PR are intentionally preserved.

## Upstream baseline

- Upstream: https://github.com/tamtom/phonedive
- Upstream platform target for this rebuild: Android APK.
- Upstream license: GNU GPL-3.0.
- Required attribution: Omar Altamimi, https://github.com/tamtom/phonedive, and the upstream in-app About attribution must remain.
- Distributed derivative source must remain available under GPL-3.0.

## Rebuild scope

Use the upstream Android implementation as the source of truth, not a collection of isolated ports. Reconstruct and validate these layers together:

1. Native Android application, Compose UI, onboarding, preferences and provider selection.
2. Accessibility control, app discovery/launch, screen tree inspection, gestures, typing and keyboard integration.
3. Screen capture, OCR/vision, Set-of-Marks targeting, wait/recheck/recovery and split-screen awareness.
4. Live voice sessions, audio routing, echo cancellation, VAD, wake-word/PTT and interruption handling.
5. Provider integrations and local credential storage.
6. Floating overlay, Volume PTT, Quick Settings tile, home widget and Default Assistant integration.
7. Security boundaries, explicit consent for protected Android surfaces, and confirmation before sensitive actions.
8. Unit tests, Android build, APK artifact verification, and real-device acceptance tests.

## Acceptance gates

- No feature is marked complete solely because it compiles.
- Debug and release builds must pass; unit tests must pass.
- Verify app launch, accessibility actions, text entry, scrolling, vision targeting, live audio in speaker/headset/Bluetooth modes, PTT, overlay, widget and Quick Settings on a physical Android device.
- Preserve Android's permission and protected-surface rules; never claim unrestricted access to every app.
- Do not replace the current production branch until the rebuild passes the acceptance gates.

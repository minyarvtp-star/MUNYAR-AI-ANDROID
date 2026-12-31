# PhoneDive-inspired Android engine migration

This document records the engineering review of [PhoneDive](https://github.com/tamtom/phonedive) and the MUNYAR BRAIN migration direction.

## Source project review

- Android implementation language: Kotlin, Android SDK, Gradle Kotlin DSL.
- UI: native Android UI with Jetpack Compose and Material components.
- Automation: Android AccessibilityService, AccessibilityNodeInfo, GestureDescription and editor actions.
- Observation: semantic accessibility tree, screen geometry, screen-change fingerprints and optional image-based Set-of-Marks annotations.
- Execution: command grammar, semantic target resolution, fresh target checks, action receipts, then re-observation.
- Voice: streaming/live model adapters, local commands, voice activity detection and audio route handling.
- Tests: local parser, command, safety-gate, protocol and state-machine unit tests.

## MUNYAR migration strategy

MUNYAR remains a native Kotlin Android app. We are not replacing it with JavaScript, Flutter or a WebView. The existing MUNYAR voice gateway and audio stack remain the product foundation.

The first migration increment adds a conservative semantic target resolver and tests. The screen map now carries a revision, content fingerprint, element identity, class, enabled/focused/selected/scrollable state, and numbered Set-of-Marks IDs. The model can request `tap_screen_marker` with the marker number and the map's `screen_revision`; Android rebuilds the map and rejects the action if the revision changed, then resolves the marker again, prefers a semantic label or resource ID, and only then uses a guarded coordinate fallback. When optional screen sharing is active, the current actionable elements are drawn as numbered overlays on the ephemeral frame; the planner is instructed to match markers only against the latest map and never reuse stale coordinates. It normalizes Arabic labels, prefers a unique exact match, permits a unique partial match only when there is no exact match, and rejects ambiguity. This addresses a key failure mode in generic screen automation: choosing the first of multiple similar controls.

Completed in this increment:
- Safe element identity and state metadata in the screen map.
- Screen revision and fingerprint.
- Ephemeral Set-of-Marks overlays on shared frames.
- A new `tap_screen_marker` action that rebuilds the map and resolves the marker against the current accessibility tree before clicking.

Next increments are planned in this order:
1. Add action receipts and a bounded multi-action executor. Re-observe after navigation, scrolling, app switches, failed actions or layout changes; batch only when the target set is proven stable.
2. Add deterministic local command handling for stop, pause, resume, mute, back, home, scroll and app launch.
3. Add app-specific navigation/search adapters where public accessibility metadata is insufficient.
4. Expand physical-device tests for Android versions, OEM skins, Arabic/English, WebViews, custom canvases and accessibility failures.
5. Revisit audio VAD, echo handling, route recovery and foreground lifecycle independently from the UI automation engine.

## Direct upstream reuse — 0.26.0

The bilingual app-name matcher in `PhoneDiveBilingualAppMatch.kt` is adapted from PhoneDive's `android/app/src/main/java/app/phonedive/Apps.kt` and its `Words` normalization helper. The code has been moved into the MUNYAR package, renamed, and connected to MUNYAR's existing launcher-intent executor. Its matching tests cover Arabic spoken names, English launcher labels, transliteration variants and generic-word false positives.

The repository now includes the upstream GPLv3 license and Section 7(b) attribution notices. The in-app About dialog credits Omar Altamimi and links to the original repository. Any distributed derivative must remain GPLv3 and provide corresponding source.

This is the first direct source migration increment, not full PhoneDive parity.

## Safety and platform boundaries

- Keep Android Accessibility, microphone and MediaProjection permissions user-enabled and system-controlled.
- Do not read or store password/OTP values.
- Never auto-confirm payment, purchase, transfer or other irreversible financial actions.
- Do not replay stale coordinates after a screen transition.
- Reject ambiguous targets rather than guessing.
- A secure window or an app that exposes no usable accessibility metadata may remain uncontrollable.

## Upstream project and licensing

PhoneDive is the upstream reference project: https://github.com/tamtom/phonedive. Its repository declares GPL-3.0-only and includes additional attribution terms in its source headers and NOTICE. This migration increment is an independently written resolver based on the reviewed interaction pattern; it does not copy PhoneDive source files. Direct PhoneDive source reuse is now present in the bilingual app matcher and is covered by the repository GPLv3 license, NOTICE file, and in-app attribution. Further upstream code reuse must retain the same GPL-3.0 and attribution compliance.


## Bounded screen search — 0.27.0

Added `scroll_until_text` as a separate Android action. It searches the currently visible Accessibility tree, then scrolls a visible scroll container forward in bounded increments (maximum eight) and checks again after each layout update. It returns only a location result; it never clicks the matched text. The planner must inspect the new screen and request a separate click or typing action. Exact unique labels are accepted; multiple matching labels are rejected. Password fields and risky financial commit labels are excluded from the search target.

This is a focused improvement to navigation through long lists and settings screens. It does not provide access to secure windows or apps that expose no usable Accessibility metadata.

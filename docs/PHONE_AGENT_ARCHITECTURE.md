# MUNYAR BRAIN — Phone Agent Architecture (0.21.0)

## Current Android control surface

The app uses an explicitly user-enabled Android AccessibilityService alongside native Android intents. The service:
- Reads the active app's exposed accessibility tree on demand; summaries are bounded and are not persisted.
- Finds a unique visible text target or view resource ID and prefers semantic click actions.
- Performs tap, long-press, and swipe gestures when the current screen passes the safety gate.
- Scrolls, invokes Back/Home, and types into a safe focused editable field.
- Clears or selects all text in a safe focused field.
- Requests the focused editor's IME action on Android 11+; the editor decides whether that maps to Search, Enter, Done, Next, Go, or Send.
- Can display a non-touchable animated pointer overlay while executing an interaction.

Launcher app discovery uses Android's launcher intent query and visible app labels. It does not guarantee discovery of hidden components or all installed packages.

## Execution and safety

- Coordinate tap, long-press, and swipe are excluded from automatic execution. They require explicit confirmation because a coordinate does not reveal whether the target is a safe button or a consequential control.
- Text and view-ID clicks reject ambiguous matches and labels matching the current risky-action heuristics.
- Field editing requires a visible, focused, editable, non-password field with safe metadata.
- Financial package detection and sensitive-screen detection are heuristic and intentionally conservative. They can produce false positives and cannot guarantee detection of every bank, wallet, payment, password, or OTP flow.
- Secure Android windows, permission controllers, protected system UI, and content not exposed through Accessibility remain inaccessible. The app must not bypass those protections.
- No raw audio, transcript, screen frame, password, or OTP is intentionally persisted by these controls.

## Keyboard and in-app search

Keyboard support currently covers safe field entry, clear, select-all, and dispatch of the editor's configured IME action on Android 11+. Android's Accessibility API does not provide a universal, reliable way to force every third-party keyboard key or distinguish all app-specific editor actions. Older Android versions may not support the IME action path.

A complete generic in-app search workflow is not yet available. It requires a stateful loop: inspect the current screen, identify a unique search control, focus it, enter the query, submit the editor action, wait for results, then inspect and verify the resulting screen. The current live tool schema still accepts one action per plan; do not describe this as a finished multi-step workflow.

## Current known limitations / next engineering work

1. Build a bounded multi-step task state machine with per-step verification, timeout, retry policy, cancellation, and safe recovery after navigation or app loading.
2. Add an app catalog with normalized Arabic/English aliases and ambiguity handling, while respecting Android package-visibility requirements.
3. Add robust in-app search and keyboard workflows using inspect → focus → type → IME action → wait → verify.
4. Add UI target confidence and post-action verification; do not equate dispatch success with task success.
5. Add instrumentation tests on emulator and real devices for Accessibility node traversal, semantic click, coordinate geometry, keyboard actions, and OEM behavior.
6. Improve screen understanding for non-accessibility UIs without attempting to read secure windows. ML Kit text recognition does not by itself provide Arabic script coverage.
7. Expand clipboard, text selection, file, notification, contacts, and messaging integrations only through explicit user-visible, least-privilege designs.

## Validation

CI unit tests and debug APK assembly validate compilation and automated checks only. They do not prove physical-device behavior, universal app compatibility, successful in-app search, or reliable interaction across OEMs. Physical-device testing remains required.

## Platform constraints

Android AccessibilityService is a user-enabled accessibility facility, not unrestricted remote control. Some apps expose incomplete trees, custom drawing surfaces, secure windows, or app-specific behavior. No implementation can honestly guarantee control of every app or every screen.


## 0.22.0 spatial perception and execution policy
The agent maintains a local spatial index of visible Android accessibility nodes (role, safe label, resource ID, normalized bounds, click/edit flags) and merges OCR text-line rectangles from the live screen stream. Window/content/scroll/focus events trigger a debounced refresh; a recent map is cached locally for at most five minutes. The agent must revalidate targets against the live tree before dispatching gestures because layouts can move.

Ordinary actions are executed directly when requested. Explicit user confirmation is required only before completing a purchase, payment, or money transfer. Secret field contents are never read into the map or transmitted; entering a secret is allowed on the user's explicit instruction. MediaProjection remains Android-consented and visible, and Android-protected permission surfaces are not bypassed. OCR is Latin-script; Arabic screen text is primarily sourced from Accessibility metadata. Canvas-only elements may not expose exact semantic targets.

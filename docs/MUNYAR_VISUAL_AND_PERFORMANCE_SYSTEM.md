# MUNYAR BRAIN — Visual and interaction system

## Brand foundations

- Primary amber: `#F28C28`
- Warm highlight: `#FFB45C`
- Deep ink: `#17120D`
- Dark canvas: `#101010`
- Dark elevated surface: `#1F1F1F`
- Light canvas: `#FFF8F1`
- Light elevated surface: `#FFFFFF`

Amber is reserved for primary actions, selected states, focus, and meaningful activity indicators. It is not used as a general body-text color. Text and icons must retain strong contrast in both system themes.

## Surface and motion rules

- Use translucent surfaces only where the background remains visually calm.
- Keep card borders subtle and preserve clear separation between interactive controls.
- Avoid blur-heavy effects, continuous decorative animation, and large shadows that add GPU work without improving hierarchy.
- Respect Android font scaling, display cutouts, RTL layout, and touch target sizing.
- Honor the system light/dark appearance. Do not hard-code light text on light surfaces or dark text on dark surfaces.

## Native rendering and component technology

The current Android app is a native Kotlin/View application, not a web page embedded in a WebView. Keep its existing architecture and use the already-present Material 3 Android theme as the component baseline. The MUNYAR skin layers:

- Android VectorDrawable assets for crisp density-independent icons and cursor artwork.
- Native Canvas/Drawable rendering for the animated hero artwork and gradient canvas.
- GradientDrawable surfaces for low-cost translucent cards, fields, and capsule controls.
- Edge-to-edge system bars and Android DayNight resources for system appearance adaptation.
- Native accessibility semantics, minimum touch targets, and RTL-aware layout.

Do not add a large graphics dependency just to imitate blur. Real-time blur can increase GPU and battery cost on mid-range phones; use restrained translucent fills, fine strokes, layered gradients, and elevation instead. Any future Compose/Material 3 migration must be a separately tested UI layer and must not replace or bypass the upstream agent, voice, accessibility, or task execution code.

## Iconography

The branding overlay creates a consistent Android VectorDrawable family under `res/drawable`:

- `ic_munyar_brain`, `ic_munyar_screen`, `ic_munyar_search`, `ic_munyar_phone`
- `ic_munyar_shield`, `ic_munyar_wave`, `ic_munyar_apps`, `ic_munyar_keyboard`
- `ic_munyar_tasks`, `ic_munyar_bluetooth`, `ic_munyar_check`, `ic_munyar_alert`

Use the existing tint-aware icon view helper when placing these assets in UI. Keep icons semantic, consistent in stroke weight, and accompanied by accessible content descriptions when interactive.

The adaptive launcher icon uses a dedicated MUNYAR monogram foreground over the charcoal-to-amber background. Original PhoneDive credits and GPL notices remain intact.

## Performance and execution quality

The existing PhoneDive agent, voice, screen-observation, and accessibility executor remain the execution foundation. Visual work must not add blocking operations to the main thread or expensive continuous effects.

Performance changes must be driven by measurements:
- time-to-first-interaction after cold start;
- voice start-to-first-audio latency;
- screen observation and target-resolution latency;
- action dispatch-to-observed-result latency;
- memory and CPU during a multi-step task.

For command accuracy, report task completion only after checking the observed result. Prefer stable accessibility identifiers and semantic labels over coordinates; re-observe after navigation or layout changes; retry only transient failures; and prevent duplicate actions after a confirmed success.

## Release gates

A green CI build confirms source compilation, unit tests, APK assembly, and signature verification. It does not establish real-device visual quality, provider availability, audio routing, or universal third-party app automation. Those require physical-device tests across representative Android versions and apps.

## Signing and Play Protect

- APK signature validity is not the same as a trusted production identity. The CI workflow can use a private release keystore supplied through GitHub Actions secrets; without it, Gradle falls back to its debug signing certificate and the artifact is test-only.
- Never commit a keystore, passwords, API keys, or signing material to the repository.
- Configure the following GitHub Actions secrets before producing a public release: `MUNYAR_RELEASE_KEYSTORE_BASE64`, `MUNYAR_RELEASE_STORE_PASSWORD`, `MUNYAR_RELEASE_KEY_ALIAS`, and `MUNYAR_RELEASE_KEY_PASSWORD`.
- Keep the same release key for future updates. Changing the signing identity can prevent Android from installing an update over an existing installation.
- A side-loaded APK can still receive a Play Protect warning even when correctly signed. Signing does not guarantee that Google will classify an app as safe. For broad distribution, use Google Play's testing tracks and Play App Signing, complete the required declarations and policy review, and address any specific Play Protect detection through Google's review/reporting process. Do not ask users to disable device protection.
- The app includes powerful, user-enabled Accessibility, notification-listener, microphone, overlay, and screen-capture capabilities. Keep each capability opt-in, clearly disclosed, and limited to its stated purpose. Do not remove security prompts or hide service behavior to avoid warnings.

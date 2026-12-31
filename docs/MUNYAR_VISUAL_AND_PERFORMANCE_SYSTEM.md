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

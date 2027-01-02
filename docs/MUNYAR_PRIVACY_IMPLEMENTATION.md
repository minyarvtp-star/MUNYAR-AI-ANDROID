# MUNYAR privacy and data-handling implementation checklist

> Engineering document, not a legally reviewed public privacy policy. Do not publish this file as the final policy without verifying every item against the shipped build and each selected AI provider's current terms.

## Data flows that must be disclosed

MUNYAR is an on-device Android agent that can use Android Accessibility, microphone, notification-listener, overlay and MediaProjection capabilities after the user enables the relevant system access. Depending on the chosen provider and requested task, the app may transmit user prompts, recognized speech, selected screen content or screenshots, and tool results to that provider. Provider processing, storage, training use and retention are governed by the provider's own terms and account settings.

The app can also store settings, provider configuration and locally saved routines/notes in its private application storage. API credentials use Android Keystore-backed protection in the existing implementation; local JSON skill/note files are not independently encrypted at file level in the inspected baseline. Do not describe all locally stored content as encrypted until that gap is addressed and tested.

## Required implementation before public release

- Add an in-app Privacy & Data page reachable from the main settings screen.
- Explain each sensitive Android permission at the point of request, including what feature uses it, when it is active, and how to revoke it.
- Show a visible active-session state for microphone and screen capture and provide an immediate stop action.
- Provide controls to clear local conversation/skill/note data and explain the effect of each control.
- Minimize screen data sent to providers; do not capture or transmit screen content unless needed for the active user request and permitted by Android's APIs.
- Redact API keys, authentication headers, screen text and other sensitive values from logs and crash reports.
- Audit exported components, PendingIntent mutability, deep links, notification actions, WebView/browser hand-offs and network security.
- Document every provider endpoint, category of data transmitted, purpose, retention/processing caveat and opt-out control.
- Verify local storage encryption for sensitive memory and notes, including migration and key-loss behavior.
- Keep Accessibility service descriptions truthful and narrowly scoped. Do not use the service to bypass other apps' security controls or capture credentials.
- Complete a data inventory and Play Console Data safety declarations from observed runtime behavior, not assumptions.

## Release review checklist

- [ ] Public privacy policy URL is live and linked in-app and in the store listing.
- [ ] Provider-specific data flows and retention statements have been checked against current provider documentation.
- [ ] Permission onboarding and revocation have been tested on supported Android versions.
- [ ] No secrets or sensitive screen/audio content appear in logs, analytics or exported files.
- [ ] Data deletion behavior is verified on a physical device.
- [ ] Accessibility and screen-capture use are user initiated, visible and consistent with platform policy.
- [ ] Google Play Data safety and permission declarations match the release binary.

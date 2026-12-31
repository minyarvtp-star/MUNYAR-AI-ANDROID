# MUNYAR BRAIN — Privacy Notice (development draft)

Last updated: 2026-12-31

## Voice conversations

When you start a voice session, microphone audio is streamed in real time through the MUNYAR gateway to Google Gemini Live for speech-to-speech processing. The Android app does not ask end users for provider credentials; the Gemini key remains on the server. MUNYAR does not intentionally save raw microphone audio or transcripts, and does not log conversation content. Network and hosting infrastructure may process connection metadata such as IP address and timing.

## Optional screen sharing and visual control

Screen sharing is off by default. It starts only after you press the screen-vision control and approve Android's system screen-capture dialog. Android shows its screen-sharing indicator and MUNYAR displays a persistent notification with a stop action.

While screen sharing is enabled and a voice session is connected:
- The app captures a reduced-resolution screen frame approximately every 1.3 seconds.
- A local on-device OCR pass and an AccessibilityService safety check run before a frame can be sent.
- Frames that fail the safety check or contain recognized sensitive markers are not sent.
- Eligible JPEG frames are streamed transiently to Gemini Live to help it understand the current phone screen.
- Frames are not saved to app storage or intentionally logged by MUNYAR. OCR text is held in memory and is supplied to the model only when needed for a screen-inspection task.

The OCR model bundled in this build recognizes Latin-script text; Arabic UI text is primarily obtained through Android's accessibility tree. The safety filter is best-effort and cannot guarantee detection of every sensitive screen or data field. Do not enable screen sharing on banking, payment, password, one-time-code, identity, health, or other private screens. You can stop sharing at any time from the app or the Android notification.

## Accessibility permission

The optional MUNYAR AccessibilityService reads visible interface labels and performs explicitly planned taps, text entry, scrolling, Back, and Home actions. It is not enabled automatically. You must enable it in Android Accessibility settings. Visible text needed to complete a task may be sent transiently to Gemini; MUNYAR does not intentionally persist it. Sensitive-screen and risky-action checks are best-effort, not a substitute for user supervision.

## Google Gemini free-tier processing

This development build may use unpaid Gemini API quota. Google's Gemini API Additional Terms describe how inputs and outputs submitted through unpaid services may be used to improve Google products and machine-learning technologies, and may be reviewed by humans. MUNYAR's `store: false` setting does not override Google's separate data-use terms. Do not submit sensitive, confidential, or regulated information.

## Storage and logs

MUNYAR does not intentionally persist screen frames, OCR output, raw audio, or voice transcripts. Task state and temporary observations are kept in memory while needed. The gateway logs operational event categories and counts, not prompt, audio, screen, or transcript contents. Hosting infrastructure may process connection metadata.

## Permissions

Microphone, screen capture, overlay, and Accessibility permissions are separate and optional. Each is requested only when the related feature is enabled. Android's own permission and screen-sharing controls remain authoritative.

## Age and intended use

This is a development draft. Before public release, the operator must complete the legal contact details, jurisdictional disclosures, data-retention review, and platform-policy review. Do not distribute to children or represent this draft as legal advice.

## Provider terms

- Google Gemini API Additional Terms: https://ai.google.dev/gemini-api/terms
- Google Privacy Policy: https://policies.google.com/privacy
- Android MediaProjection: https://developer.android.com/develop/background-work/services/fgs/service-types#media-projection

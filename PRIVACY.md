# MUNYAR AI — Privacy Notice (development draft)

Last updated: 2026-12-30

## What the app sends

When you submit a prompt, MUNYAR AI sends the conversation turns needed for that response to the MUNYAR AI gateway at `https://munyar-ai-api.onrender.com`. The gateway forwards the text to Google Gemini using the operator-managed API key. The Android app does not ask end users for provider credentials.

## Google Gemini free-tier processing

This development build uses unpaid Gemini API quota. Under Google's Gemini API Additional Terms, Google may use submitted prompts and generated responses to improve its products and machine-learning technologies, and human reviewers may read or process API inputs and outputs. Do not submit passwords, personal information, confidential business information, or other sensitive content while using unpaid quota.

The gateway sets `store: false` on Interactions API requests. This disables Gemini's server-side interaction history for those requests; it does not override Google's separate unpaid-service data-use terms.

## Storage and logs

The app keeps the visible conversation in memory while the app process is running; it does not currently provide persistent chat history. The gateway does not intentionally log prompts, API keys, or provider response bodies. Hosting infrastructure may process connection metadata such as IP addresses and request timing.

## Permissions and features

This build provides text chat, optional Arabic speech-to-text through the Android speech-recognition activity, and optional on-device text-to-speech using the installed Android TTS engine. Speech recognition may be processed by the selected Android recognition provider; the app does not directly upload microphone recordings to the MUNYAR gateway. Screen capture and Accessibility automation are not yet implemented. Future versions must request each Android permission only when the user explicitly starts the related feature and must describe what data is shared.

## Age and intended use

This integration is intended only for adults aged 18 or older and professional/business workflows, subject to Google's Gemini API Additional Terms. The in-app confirmation is a self-attestation, not verified age assurance. Public distribution must not target or be likely to be accessed by people under 18.

## Contact and publication

This is a development draft, not a complete legal privacy policy. Before public release, replace this section with the operator's legal name, contact email, applicable jurisdiction, and any additional disclosures required by law and by the app distribution platform.

## Provider terms

- Google Gemini API Additional Terms: https://ai.google.dev/gemini-api/terms
- Google Privacy Policy: https://policies.google.com/privacy

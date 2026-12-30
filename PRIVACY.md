# MUNYAR AI — Privacy Notice (on-device development build)

Last updated: 2026-12-30

## How AI processing works

MUNYAR AI uses the LiteRT-LM runtime to run the Qwen2.5-1.5B-Instruct language model locally on the Android device. After the model is installed, prompts and generated responses are processed on-device. The app does not send chat messages to Google Gemini, the MUNYAR gateway, Hugging Face inference providers, or another cloud inference API.

No provider API key, provider account, or cloud AI subscription is required.

## First model download

On first use, the user explicitly starts downloading the model artifact from the public LiteRT Community repository on Hugging Face. The download is approximately 1.6 GB and is configured for unmetered Wi-Fi. During this download, Hugging Face and network operators may receive ordinary connection metadata such as IP address, request timing, and transferred bytes. No chat prompts are sent as part of the model download.

The model is distributed under the Apache-2.0 license. Users should review the model card and license before use:
https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct

## Storage

The model file is stored in the app-specific external files directory. The current app keeps visible chat messages in memory for the active app process; persistent chat history and cloud synchronization are not implemented. Android removes app-specific files when the app is uninstalled.

## Permissions and network

The app currently requests Internet access only for downloading the model. Microphone permission has been removed from this text-only build. The app does not currently implement screen capture or Accessibility automation.

## Device processing

Local inference consumes device storage, RAM, CPU resources, and battery. The model may not load on devices with insufficient available memory. No model or device performance guarantee is made until physical-device testing is complete.

## Legacy service

The repository still contains a legacy Gemini gateway and an existing Render service for migration/audit purposes. The current Android app does not call that service. The legacy service is not required for AI chat in this build.

## Contact and publication

This is a development privacy notice, not a complete legal privacy policy. Before public release, replace this section with the operator's legal name, contact email, applicable jurisdiction, retention details, and any disclosures required by law and by the app distribution platform.
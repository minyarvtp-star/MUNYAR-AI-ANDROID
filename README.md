# MUNYAR AI for Android

Native Android AI assistant built with Kotlin, Jetpack Compose, and Google's LiteRT-LM runtime.

## Product direction

MUNYAR AI now runs its language model directly on the Android device. User prompts and chat content are processed locally; the app does not call Gemini, a cloud inference API, or the legacy MUNYAR gateway. No provider API key, provider account, or server-side AI credential is required.

## On-device AI stack

- Runtime: Google LiteRT-LM Kotlin API (litertlm-android 0.21.0)
- Model: Qwen2.5-1.5B-Instruct, LiteRT-LM Q8, 4,096-token context
- Model artifact: Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm
- Model source: https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct
- Model license: Apache-2.0
- Approximate download: 1.6 GB, downloaded on demand to app-private storage
- Backend: CPU for broad device compatibility; GPU/NPU acceleration can be enabled after device compatibility testing
- Offline use: available after the model has been downloaded successfully

The model is not bundled in the APK. The first-run download requires an internet connection and is restricted to unmetered Wi-Fi. Later prompts are processed on-device and are not uploaded.

## Android

- Minimum Android: 8.0 (API 26)
- Target SDK: 35
- Kotlin + Jetpack Compose
- HTTPS-only model download
- No provider credentials embedded in the APK
- Chat content is held in memory for the current app session; persistent chat history is not implemented

## Legacy gateway

The server directory and the existing Render service are retained temporarily for migration/audit purposes only. The Android app no longer references them. They are not required for local inference. Do not configure or expose Gemini API keys for this Android build. The legacy service should be retired separately after confirming no other client depends on it.

## Model and device requirements

The selected Q8 model is approximately 1.6 GB and needs additional runtime memory. The app must be tested on representative low-, mid-, and high-memory Android devices before public release. A device may have enough storage but still fail to load the model if available RAM is insufficient. A smaller quantized model may be added as a low-memory option after compatibility validation.

## Privacy

See PRIVACY.md. Model download contacts Hugging Face to retrieve the public model artifact. Once installed, text prompts and generated responses remain on the device.

## Build and tests

    gradle --no-daemon projects
    gradle --no-daemon testDebugUnitTest
    gradle --no-daemon assembleDebug

A successful source commit is not a release. The LiteRT dependency, model loading, Arabic response quality, memory use, and APK must pass CI and physical-device testing before distribution.
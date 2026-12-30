# MUNYAR BRAIN for Android

MUNYAR BRAIN is a native Kotlin + Jetpack Compose knowledge system. Its primary response path is a local deterministic reasoning engine over persistent knowledge stored on the device. It does not call a generative AI provider and does not require API keys or model downloads.

## Core architecture
- **Neural Memory:** SQLite-backed persistent fact storage.
- **Knowledge Graph:** subject–predicate–value relations with source and confidence.
- **Learning Engine:** explicit fact ingestion and parsing.
- **Three-way learning gate:** LEARN, IGNORE, REVIEW.
- **Reasoning Engine:** answers from stored knowledge and fixed project identity; it says when it does not know.
- **Immutable project identity:** foundational facts about the product and architecture are stored separately from learned facts.

Read [MUNYAR BRAIN foundation](docs/MUNYAR_BRAIN_FOUNDATION.md) for the product policy and current limitations.

## Current learning examples
- Teach: `علّمني: الأرض كوكب`
- Ask: `ما هي الأرض؟`

The first parser intentionally supports a limited set of explicit Arabic/English patterns. It is not yet a general language model, independent fact-checker, or autonomous web learner. User-taught claims are marked as such and are not treated as independently verified truth.

## Android
- Minimum Android: 8.0 (API 26)
- Target SDK: 35
- Kotlin + Jetpack Compose
- Persistent local SQLite storage
- No provider API key, external model endpoint, or model download required by the Brain core

## Build
```bash
gradle testDebugUnitTest
gradle assembleDebug
```

The Debug APK is automatically signed by Android Gradle Plugin for installation and testing. It is not a Play Store release signature.

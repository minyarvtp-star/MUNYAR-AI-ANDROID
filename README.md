# MUNYAR BRAIN — PhoneDive-based Android phone agent

**MUNYAR brand and original derivative contributions: Copyright © 2027 Monyar (MUNYAR).** Upstream PhoneDive and third-party materials remain owned by their respective rights holders and retain their original licenses and notices.

MUNYAR BRAIN is a branded derivative of [PhoneDive](https://github.com/tamtom/phonedive), based on the upstream Android project at the pinned commit recorded by the `phonedive` Git submodule.

**This repository intentionally uses the original PhoneDive Android implementation as its foundation.** The original Android UI, app architecture, accessibility automation, voice stack, AI-provider integrations, bundled assets, and tests are retained from upstream. MUNYAR-specific changes are applied by the reproducible branding overlay in `branding/apply-munyar-branding.py`.

## Build

The Android project is in `phonedive/android`.

GitHub Actions checks out the pinned upstream source, applies the MUNYAR name/package identity and the additional MUNYAR attribution, runs the original Android unit tests, assembles the release-variant APK, verifies the APK signature, and uploads the APK and SHA-256 checksum as an artifact.

For a local build:

```bash
git submodule update --init --recursive
python3 branding/apply-munyar-branding.py
cd phonedive/android
./gradlew testDebugUnitTest assembleRelease
```

The output APK is created at `phonedive/android/app/build/outputs/apk/release/app-release.apk`. Unless a release keystore is configured, the release variant is signed with the Android debug key and is for testing only, not Play Store publication.

## Attribution and license

- Original PhoneDive code and original in-app attribution: **Omar Altamimi (عمر التميمي)** — [omartamimi.com](https://omartamimi.com) — [tamtom/phonedive](https://github.com/tamtom/phonedive).
- MUNYAR brand, product identity, and original MUNYAR-specific branding overlay: **Monyar (MUNYAR), Copyright © 2027** — [minyarvtp-star/MUNYAR-AI-ANDROID](https://github.com/minyarvtp-star/MUNYAR-AI-ANDROID).
- The original project is licensed under **GNU GPL-3.0**. This derivative retains the upstream license and notices. Distributed derivative builds must comply with GPL-3.0, including providing complete corresponding source and preserving the original in-app attribution. See `phonedive/LICENSE` and `phonedive/NOTICE.md`.

## Android permissions and safety

Phone control depends on Android's user-granted Accessibility permission. Microphone, screen capture, and other protected capabilities remain subject to Android system prompts and app-level safeguards. This project does not bypass Android security controls or claim unrestricted access to every app.

#!/usr/bin/env python3
"""Apply the MUNYAR identity without changing PhoneDive's UI or engine design."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ANDROID = ROOT / "phonedive" / "android"
GRADLE = ANDROID / "app" / "build.gradle.kts"
MAIN = ANDROID / "app" / "src" / "main" / "java" / "app" / "phonedive" / "MainActivity.kt"

if not (ANDROID / "gradlew").is_file():
    raise SystemExit("PhoneDive submodule is missing. Run: git submodule update --init --recursive")

gradle = GRADLE.read_text(encoding="utf-8")
old_id = 'applicationId = "app.phonedive"'
new_id = 'applicationId = "com.munyar.brain"'
if new_id not in gradle:
    if old_id not in gradle:
        raise SystemExit("Could not locate the expected PhoneDive applicationId; refusing an unsafe patch.")
    gradle = gradle.replace(old_id, new_id, 1)
gradle = gradle.replace('versionName = "1.0.11"', 'versionName = "1.0.0-munyar"', 1)
GRADLE.write_text(gradle, encoding="utf-8")

for relative in (
    "app/src/main/res/values/strings.xml",
    "app/src/main/res/values-ar/strings.xml",
):
    path = ANDROID / relative
    content = path.read_text(encoding="utf-8")
    content = content.replace("PhoneDive", "MUNYAR")
    path.write_text(content, encoding="utf-8")

main = MAIN.read_text(encoding="utf-8")
upstream_credit = 'Triple(getString(R.string.about_github), "github.com/tamtom/phonedive", "https://github.com/tamtom/phonedive"),'
munyar_credit = 'Triple("MUNYAR Project", "github.com/minyarvtp-star/MUNYAR-AI-ANDROID", "https://github.com/minyarvtp-star/MUNYAR-AI-ANDROID"),'
if upstream_credit not in main:
    raise SystemExit("Original PhoneDive About attribution was not found; refusing to remove or replace it.")
if munyar_credit not in main:
    main = main.replace(upstream_credit, upstream_credit + "\n                " + munyar_credit, 1)
MAIN.write_text(main, encoding="utf-8")

# Assert the original attribution remains in the distributed app source.
check = MAIN.read_text(encoding="utf-8")
if "Omar Altamimi" not in check or "github.com/tamtom/phonedive" not in check:
    raise SystemExit("Required original PhoneDive attribution is missing.")
if "github.com/minyarvtp-star/MUNYAR-AI-ANDROID" not in check:
    raise SystemExit("MUNYAR attribution was not applied.")

print("MUNYAR branding applied. Original PhoneDive attribution preserved.")

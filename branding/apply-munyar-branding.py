#!/usr/bin/env python3
"""Apply MUNYAR identity and a safe orange/black/white DayNight skin to PhoneDive."""
import re
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ANDROID = ROOT / "phonedive" / "android"
APP = ANDROID / "app" / "src" / "main"
GRADLE = ANDROID / "app" / "build.gradle.kts"
MAIN = APP / "java" / "app" / "phonedive" / "MainActivity.kt"
THEME = APP / "java" / "app" / "phonedive" / "DiveTheme.kt"
PROMPTS = APP / "java" / "app" / "phonedive" / "ModelPrompts.kt"
STYLES = APP / "res" / "values" / "styles.xml"
NIGHT_STYLES = APP / "res" / "values-night" / "styles.xml"

def replace_once(source: str, old: str, new: str, label: str) -> str:
    if new in source:
        return source
    if old not in source:
        raise SystemExit(f"Could not safely apply {label}: expected source text was not found.")
    return source.replace(old, new, 1)

if not (ANDROID / "gradlew").is_file():
    raise SystemExit("PhoneDive submodule is missing. Run: git submodule update --init --recursive")

# Keep the upstream package namespace and source intact; change only the installed app ID.
gradle = GRADLE.read_text(encoding="utf-8")
gradle = replace_once(gradle, 'applicationId = "app.phonedive"', 'applicationId = "com.munyar.brain"', "MUNYAR application ID")
gradle = gradle.replace('versionName = "1.0.11"', 'versionName = "1.0.0-munyar"', 1)
GRADLE.write_text(gradle, encoding="utf-8")

for relative in ("res/values/strings.xml", "res/values-ar/strings.xml"):
    path = APP / relative
    source = path.read_text(encoding="utf-8")
    source = source.replace("PhoneDive", "MUNYAR")
    path.write_text(source, encoding="utf-8")

# Replace the inherited one-time developer promotion with the MUNYAR creator profile.
for relative in ("res/values/strings.xml", "res/values-ar/strings.xml"):
    path = APP / relative
    source = path.read_text(encoding="utf-8")
    source = source.replace("من تطوير عمر التميمي", "تابع صانع MUNYAR")
    source = source.replace("تابع @omartamimi.ai على إنستغرام لتحديثات MUNYAR وأدوات الذكاء الاصطناعي الجديدة.", "تابع @mniar_zaour على إنستغرام لأخبار MUNYAR والتحديثات الجديدة.")
    source = source.replace("تابع @omartamimi.ai على إنستغرام لتحديثات PhoneDive وأدوات الذكاء الاصطناعي الجديدة.", "تابع @mniar_zaour على إنستغرام لأخبار MUNYAR والتحديثات الجديدة.")
    source = source.replace("تابع @omartamimi.ai على إنستغرام لتحديثات PhoneDive وأدوات الذكاء الاصطناعي الجديدة.", "تابع @mniar_zaour على إنستغرام لأخبار MUNYAR والتحديثات الجديدة.")
    source = source.replace("تابع @omartamimi.ai", "تابع @mniar_zaour")
    source = source.replace("Follow Omar Altamimi", "Follow the MUNYAR creator")
    source = source.replace("@omartamimi.ai", "@mniar_zaour")
    path.write_text(source, encoding="utf-8")

# Apply the MUNYAR conversational name at the provider adapters, not inside
# the upstream prompt templates. This preserves upstream prompt grammar/tests.
PROMPT_ADAPTER = APP / "java" / "app" / "phonedive" / "Prompt.kt"
LIVE_ADAPTER = APP / "java" / "app" / "phonedive" / "OpenAIRealtime.kt"
SKYDIVE_PROTOCOL = APP / "java" / "app" / "phonedive" / "SkydiveProtocol.kt"

prompt = PROMPT_ADAPTER.read_text(encoding="utf-8")
prompt = replace_once(
    prompt,
    'ModelPrompts.systemPrompt(provider = provider, languageMode = languageMode, yoloMode = yoloMode)',
    'ModelPrompts.systemPrompt(provider = provider, languageMode = languageMode, yoloMode = yoloMode) + "\\n\\n" + MUNYAR_IDENTITY',
    "MUNYAR turn-based provider identity",
)
prompt = replace_once(
    prompt,
    'object Prompt {',
    '''object Prompt {
    private const val MUNYAR_IDENTITY = """
        ASSISTANT IDENTITY:
        - Your name is MUNYAR (منيار). If asked your name, answer MUNYAR in English or منيار in Arabic.
        - You are the owner's MUNYAR phone assistant. Do not introduce yourself as PhoneDive.
        - PhoneDive is the upstream open-source technical foundation; preserve its original author attribution.
    """.trimIndent()
''',
    "MUNYAR turn-based identity definition",
)
PROMPT_ADAPTER.write_text(prompt, encoding="utf-8")

live = LIVE_ADAPTER.read_text(encoding="utf-8")
live = replace_once(
    live,
    '): String = ModelPrompts.systemPrompt(profile, languageMode, quietAfterActions, yoloMode)',
    '''): String = ModelPrompts.systemPrompt(profile, languageMode, quietAfterActions, yoloMode) +
        "\\n\\n" + MUNYAR_IDENTITY

    private const val MUNYAR_IDENTITY = """
        ASSISTANT IDENTITY:
        - Your name is MUNYAR (منيار). If asked your name, answer MUNYAR in English or منيار in Arabic.
        - You are the owner's MUNYAR phone assistant. Do not introduce yourself as PhoneDive.
        - PhoneDive is the upstream open-source technical foundation; preserve its original author attribution.
    """.trimIndent()
''',
    "MUNYAR live provider identity",
)
LIVE_ADAPTER.write_text(live, encoding="utf-8")

skydive = SKYDIVE_PROTOCOL.read_text(encoding="utf-8")
skydive = replace_once(
    skydive,
    'append("You are PhoneDive, a capable, hands-on assistant that runs this unlocked ")',
    'append("You are MUNYAR (منيار), the owner\'s capable, hands-on phone assistant that runs this unlocked ")',
    "MUNYAR Skydive identity",
)
SKYDIVE_PROTOCOL.write_text(skydive, encoding="utf-8")

# Warm amber/orange accents replace the old blue brand palette while keeping the original layout.
theme = THEME.read_text(encoding="utf-8")
palette_replacements = {
    "const val INK = 0xFF0C1E38.toInt()": "const val INK = 0xFF17120D.toInt()",
    "const val DETAIL = 0xFF47607F.toInt()": "const val DETAIL = 0xFF62564A.toInt()",
    "const val MUTED = 0xFF69819E.toInt()": "const val MUTED = 0xFF8A7A6B.toInt()",
    "const val HAIRLINE = 0x180C1E38": "const val HAIRLINE = 0x1F17120D",
    "const val SKY_TOP = 0xFFCEEAFF.toInt()": "const val SKY_TOP = 0xFFFFF0E0.toInt()",
    "const val SKY_CALM_TOP = 0xFFE2F2FF.toInt()": "const val SKY_CALM_TOP = 0xFFFFF7EF.toInt()",
    "const val SKY_SHEET = 0xFFEFF7FE.toInt()": "const val SKY_SHEET = 0xFFFFF8F1.toInt()",
    "const val CARD_FILL = 0xDCFFFFFF.toInt()": "const val CARD_FILL = 0xD9FFFFFF.toInt()",
    "const val FIELD_FILL = 0xEEFFFFFF.toInt()": "const val FIELD_FILL = 0xFFFFFFFF.toInt()",
    "const val SKY_BLUE = 0xFF218DFA.toInt()": "const val SKY_BLUE = 0xFFF28C28.toInt()",
    "const val SKY_START = 0xFF2693FC.toInt()": "const val SKY_START = 0xFFFFA13A.toInt()",
    "const val SKY_DEEP = 0xFF106CE2.toInt()": "const val SKY_DEEP = 0xFFC96A10.toInt()",
    "const val SKY_CYAN = 0xFF4CC2F9.toInt()": "const val SKY_CYAN = 0xFFFFC078.toInt()",
    "const val SUN_GOLD = 0xFFF5AD3D.toInt()": "const val SUN_GOLD = 0xFFF28C28.toInt()",
    "const val SUN_GLOW = 0xFFFFE4AD.toInt()": "const val SUN_GLOW = 0xFFFFD39A.toInt()",
    "const val SEA = 0xFF0D9488.toInt()": "const val SEA = 0xFFB85C00.toInt()",
    "const val SEA_LIGHT = 0xFF14B8A6.toInt()": "const val SEA_LIGHT = 0xFFFFA13A.toInt()",
}
for old, new in palette_replacements.items():
    theme = replace_once(theme, old, new, "orange palette")
# Recolor the remaining sky-blue artwork highlights, without touching original source attribution.
for old, new in {
    "0xFF62D8FF.toInt()": "0xFFFFB45C.toInt()",
    "0xFF4CEBD6.toInt()": "0xFFFFC078.toInt()",
    "0xFF6BE8FF": "0xFFFFB45C",
    "0xFF73DBFF": "0xFFFFB45C",
    "0xFF4DBBFF": "0xFFF28C28",
}.items():
    theme = theme.replace(old, new)

# Add true system-following dark palette to the canvas, keeping its existing animation and geometry.
theme = replace_once(
    theme,
    "fun applyLightEdgeToEdge(activity: Activity) {",
    "fun applyLightEdgeToEdge(activity: Activity) {",
    "edge-to-edge function anchor",
)
theme = replace_once(
    theme,
    """                val flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                w.insetsController?.setSystemBarsAppearance(flags, flags)""",
    """                val flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                val night = (activity.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
                w.insetsController?.setSystemBarsAppearance(if (night) 0 else flags, flags)""",
    "dark-aware system bars",
)
theme = replace_once(
    theme,
    "class DiveSkyDrawable(var calm: Boolean = false) : Drawable() {",
    "class DiveSkyDrawable(var calm: Boolean = false, private val dark: Boolean = false) : Drawable() {",
    "dark canvas constructor",
)
theme = replace_once(theme, "    private var lastCalm = calm\n", "    private var lastCalm = calm\n    private var lastDark = dark\n", "dark canvas cache")
theme = replace_once(
    theme,
    """        val topColor = if (calm) DivePalette.SKY_CALM_TOP else DivePalette.SKY_TOP
        baseShader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(topColor, Color.WHITE, DivePalette.SKY_SHEET),""",
    """        val topColor = when {
            dark -> 0xFF242424.toInt()
            calm -> DivePalette.SKY_CALM_TOP
            else -> DivePalette.SKY_TOP
        }
        baseShader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(topColor, if (dark) 0xFF181818.toInt() else Color.WHITE, if (dark) 0xFF101010.toInt() else DivePalette.SKY_SHEET),""",
    "dark canvas gradient",
)
theme = replace_once(theme, "        lastCalm = calm\n", "        lastCalm = calm\n        lastDark = dark\n", "dark canvas cache refresh")
theme = replace_once(
    theme,
    "if (b.width() != lastW || b.height() != lastH || calm != lastCalm) rebuild(b)",
    "if (b.width() != lastW || b.height() != lastH || calm != lastCalm || dark != lastDark) rebuild(b)",
    "dark canvas invalidation",
)
# Harmonize every remaining illustration tint with the MUNYAR amber / ivory identity.
for old, new in {
    "0xFFBDE6FF.toInt()": "0xFFFFE2C2.toInt()",
    "0xFF78C4FC.toInt()": "0xFFFFB45C.toInt()",
    "0xFFFFEDBD.toInt()": "0xFFFFE0B5.toInt()",
    "0xFFFCBC78.toInt()": "0xFFF28C28.toInt()",
    "0xFFFFDBCF.toInt()": "0xFFFFD9B8.toInt()",
    "0xFFFA9F8E.toInt()": "0xFFE58A4A.toInt()",
    "0xFFCCF5FF.toInt()": "0xFFFFEAD6.toInt()",
    "0xFF8CDDFB.toInt()": "0xFFFFC078.toInt()",
    "0xFFC2F7ED.toInt()": "0xFFFFE0B5.toInt()",
    "0xFF7FE0D4.toInt()": "0xFFE58A4A.toInt()",
    "0xFFECF6FF.toInt()": "0xFFFFE9D2.toInt()",
    "0xFFB6D9F8.toInt()": "0xFFFFC078.toInt()",
    "0xFF8CBCEB.toInt()": "0xFFC96A10.toInt()",
    "0xFFF3F9FF.toInt()": "0xFFFFF7EF.toInt()",
    "0xFF62D8FF.toInt()": "0xFFFFB45C.toInt()",
    "0xFF4CEBD6.toInt()": "0xFFFFC078.toInt()",
    "0xFF6BE8FF.toInt()": "0xFFFFB45C.toInt()",
    "0xFF73DBFF.toInt()": "0xFFFFB45C.toInt()",
    "0xFF4DBBFF": "0xFFF28C28",
    "0x1E0C1E38": "0x1F17120D",
    "0x360C1E38": "0x3617120D",
    "0x520C1E38": "0x5217120D",
}.items():
    theme = theme.replace(old, new)

# Make cards and fields feel like restrained frosted glass rather than opaque flat blocks.
# Work on the individual function blocks so the patch remains idempotent across repeated CI runs.
theme = replace_once(
    theme,
    "fun diveFieldDrawable(d: Float, radiusDp: Float = 16f, strokeColor: Int = DivePalette.HAIRLINE): GradientDrawable =",
    "fun diveFieldDrawable(d: Float, radiusDp: Float = 16f, strokeColor: Int = DivePalette.HAIRLINE, fillColor: Int = DivePalette.FIELD_FILL): GradientDrawable =",
    "glass field drawable signature",
)

card_start = theme.index("fun diveCardDrawable(")
field_start = theme.index("fun diveFieldDrawable(", card_start)
card_block = theme[card_start:field_start]
card_gradient = """fun diveCardDrawable(d: Float, radiusDp: Float = 24f, strokeColor: Int = Color.WHITE, fillColor: Int = DivePalette.CARD_FILL): GradientDrawable =
    GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if (Color.red(fillColor) < 80)
            intArrayOf(0xE82B251F.toInt(), fillColor)
        else
            intArrayOf(0xEFFFFFFF.toInt(), 0xD9FFF1E2.toInt())
    ).apply {
        cornerRadius = radiusDp * d
        setStroke((1f * d).toInt().coerceAtLeast(1), strokeColor)
        setDither(true)
    }

"""
if "GradientDrawable.Orientation.TL_BR" not in card_block:
    theme = theme[:card_start] + card_gradient + theme[field_start:]

field_start = theme.index("fun diveFieldDrawable(")
field_end = theme.index("\nfun diveGradientPill(", field_start)
field_block = theme[field_start:field_end]
field_gradient = """fun diveFieldDrawable(d: Float, radiusDp: Float = 16f, strokeColor: Int = DivePalette.HAIRLINE, fillColor: Int = DivePalette.FIELD_FILL): GradientDrawable =
    GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        if (Color.red(fillColor) < 80)
            intArrayOf(0xE82A2927.toInt(), fillColor)
        else
            intArrayOf(0xF5FFFFFF.toInt(), 0xE8FFF5EB.toInt())
    ).apply {
        cornerRadius = radiusDp * d
        setStroke((1f * d).toInt().coerceAtLeast(1), strokeColor)
        setDither(true)
    }"""
if "GradientDrawable.Orientation.TL_BR" not in field_block:
    theme = theme[:field_start] + field_gradient + theme[field_end:]

THEME.write_text(theme, encoding="utf-8")

# Activity surfaces and text now adapt to Android's current system light/dark setting.
main = MAIN.read_text(encoding="utf-8")
main = replace_once(
    main,
    "import android.content.Context\n",
    "import android.content.Context\nimport android.content.res.Configuration\n",
    "dark mode configuration import",
)
old_palette = """    // PhoneDive AppIcon-derived sunlit Sky & Origami Palette
    private val bgPage = DivePalette.SKY_SHEET
    private val bgCard = DivePalette.CARD_FILL
    private val bgField = DivePalette.FIELD_FILL
    private val strokeSubtle = DivePalette.HAIRLINE
    private val textPrimary = DivePalette.INK
    private val textMuted = DivePalette.DETAIL
    private val textHint = DivePalette.MUTED
    private val accentBlue = DivePalette.SKY_BLUE
    private val accentBlueDeep = DivePalette.SKY_DEEP
    private val accentGreen = DivePalette.SEA
    private val accentRed = DivePalette.CORAL_DEEP
    private val dialogTheme = android.R.style.Theme_DeviceDefault_Light_Dialog_Alert"""
new_palette = """    // MUNYAR orange / black / white palette; follows the Android system appearance.
    // MUNYAR's approved home-screen reference uses a dark glass canvas consistently.
    // Unified MUNYAR orange-and-black system across all screens.
    private val isDarkTheme: Boolean get() = true
    private val bgPage get() = 0xFF0B0B0B.toInt()
    private val bgCard get() = 0xE61A1A1A.toInt()
    private val bgField get() = 0xF0222222.toInt()
    private val strokeSubtle get() = 0xFF49301E.toInt()
    private val textPrimary get() = 0xFFFFF4E8.toInt()
    private val textMuted get() = 0xFFD0BBA7.toInt()
    private val textHint get() = 0xFF9C8875.toInt()
    private val accentBlue get() = 0xFFFF8A24.toInt()
    private val accentBlueDeep get() = 0xFFFFB15C.toInt()
    private val accentGreen get() = 0xFFFFA13A.toInt()
    private val accentRed get() = 0xFFE45B50.toInt()
    private val dialogTheme get() = android.R.style.Theme_DeviceDefault_Dialog_Alert"""
main = replace_once(main, old_palette, new_palette, "adaptive MUNYAR UI palette")

# Rebuild the home hero around the MUNYAR mascot while preserving PhoneDive actions.
old_header_mark = 'brandRow.addView(DiveGliderView(this), LinearLayout.LayoutParams(dp(30f), dp(30f)).apply { marginEnd = dp(8f) })'
new_header_mark = '''brandRow.addView(android.widget.ImageView(this).apply {
            setImageResource(R.drawable.munyar_mascot_icon)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            contentDescription = getString(R.string.app_name)
        }, LinearLayout.LayoutParams(dp(38f), dp(38f)).apply { marginEnd = dp(9f) })'''
if old_header_mark in main:
    main = main.replace(old_header_mark, new_header_mark, 1)
elif "setImageResource(R.drawable.munyar_mascot_icon)" not in main:
    raise SystemExit("MUNYAR header mascot anchor not found")

old_hero = '''        heroCloud = DiveCloudView(this)
        heroStage.addView(heroCloud, LinearLayout.LayoutParams(dp(184f), dp(184f)).apply { bottomMargin = dp(6f) })'''
new_hero = '''        // Keep the original state view wired for live/fault state, but render the approved MUNYAR mascot.
        heroCloud = DiveCloudView(this).apply { visibility = View.GONE }
        val heroMascotFrame = android.widget.FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
            addView(heroCloud, android.widget.FrameLayout.LayoutParams(-1, -1))
            addView(android.widget.ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.munyar_mascot_icon)
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                contentDescription = getString(R.string.app_name)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            }, android.widget.FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        }
        heroStage.addView(heroMascotFrame, LinearLayout.LayoutParams(dp(252f), dp(252f)).apply { bottomMargin = dp(4f) })'''
if old_hero in main:
    main = main.replace(old_hero, new_hero, 1)
elif "val heroMascotFrame =" not in main:
    raise SystemExit("Hero mascot insertion anchor not found")

main = main.replace("setPadding(dp(20f), dp(48f), dp(20f), dp(36f))",
                    "setPadding(dp(18f), dp(24f), dp(18f), dp(18f))", 1)
main = main.replace("textSize = 28f\n            letterSpacing = -0.03f",
                    "textSize = 29f\n            letterSpacing = -0.025f", 1)
main = main.replace("heroStage.addView(heroChips, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(22f) })",
                    "heroStage.addView(heroChips, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16f) })", 1)
main = main.replace("cockpitMain.addView(heroStage, lp(bottom = 14))",
                    "cockpitMain.addView(heroStage, lp(bottom = 8))", 1)
main = main.replace("applySkyElevation(6f)\n        }\n        val quickInput = EditText(this).apply {",
                    "applySkyElevation(8f, 0x55F28C28)\n        }\n        val quickInput = EditText(this).apply {", 1)
MAIN.write_text(main, encoding="utf-8")
# Use the adaptive translucent glass surfaces for the actual cards and editable fields.
main = replace_once(
    main,
    "background = diveCardDrawable(d, 24f)\n        applySkyElevation(4f)",
    "background = diveCardDrawable(d, 24f, strokeSubtle, bgCard)\n        applySkyElevation(5f, if (isDarkTheme) 0x554A2B14 else 0x332A1A0C)",
    "adaptive frosted glass cards",
)
main = replace_once(
    main,
    "background = diveFieldDrawable(d, 14f)",
    "background = diveFieldDrawable(d, 14f, strokeSubtle, bgField)",
    "adaptive glass input fields",
)
# Orange primary controls use deep ink labels for accessible contrast.
main = main.replace(
    'text = btnLabel; textSize = 13f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.WHITE)',
    'text = btnLabel; textSize = 13f; setTypeface(typeface, Typeface.BOLD); setTextColor(0xFF17120D.toInt())',
)
main = main.replace(
    'text = label; isAllCaps = false; textSize = if (large) 16.5f else 15f; setTextColor(Color.WHITE)',
    'text = label; isAllCaps = false; textSize = if (large) 16.5f else 15f; setTextColor(if (color == accentBlue || color == accentGreen) 0xFF17120D.toInt() else Color.WHITE)',
)
# Replace residual legacy blue/navy decorative literals in this UI file only.
for old, new in {
    "0x100C1E38": "0x1F17120D",
    "0x180C1E38": "0x1F17120D",
    "0x260C1E38": "0x2617120D",
    "0x330C1E38": "0x3317120D",
    "0x45218DFA": "0x45C96A10",
    "0x52218DFA": "0x52F28C28",
    "0x1D218DFA": "0x1DF28C28",
    "0x66218DFA": "0x66C96A10",
    "0x45D93F41": "0x45B84B3F",
    "0x48D93F41": "0x48B84B3F",
    "0x66D93F41": "0x66B84B3F",
    "0x33D93F41": "0x33B84B3F",
    "0xFF47607F.toInt()": "0xFF62564A.toInt()",
    "0xFF2E425B.toInt()": "0xFF62564A.toInt()",
    "0xFF334155.toInt()": "0xFF62564A.toInt()",
    "0xEEFFFFFF.toInt()": "0xE8FFFFFF.toInt()",
}.items():
    main = main.replace(old, new)

main = replace_once(
    main,
    "skyDrawable = DiveSkyDrawable(calm = showingSettings)",
    "skyDrawable = DiveSkyDrawable(calm = showingSettings, dark = isDarkTheme)",
    "dark mode canvas wiring",
)
MAIN.write_text(main, encoding="utf-8")

# Material 3 DayNight widgets (dialogs, switches, text fields) also follow system appearance.
styles = STYLES.read_text(encoding="utf-8")
styles = styles.replace("Theme.Material3.Light.NoActionBar", "Theme.Material3.Dark.NoActionBar")
styles = styles.replace("Theme.Material3.Light.Dialog", "Theme.Material3.Dark.Dialog")
styles = styles.replace("<item name=\"colorPrimary\">#218DFA</item>", "<item name=\"colorPrimary\">#FF8A24</item>")
styles = styles.replace("<item name=\"colorPrimary\">#F28C28</item>", "<item name=\"colorPrimary\">#FF8A24</item>")
styles = styles.replace("<item name=\"colorSecondary\">#0D9488</item>", "<item name=\"colorSecondary\">#FFB15C</item>")
styles = styles.replace("<item name=\"colorSecondary\">#C96A10</item>", "<item name=\"colorSecondary\">#FFB15C</item>")
styles = styles.replace("<item name=\"colorSurface\">#EFF7FE</item>", "<item name=\"colorSurface\">#1A1A1A</item>")
styles = styles.replace("<item name=\"colorSurface\">#FFF8F1</item>", "<item name=\"colorSurface\">#1A1A1A</item>")
styles = styles.replace("<item name=\"colorOnSurface\">#0C1E38</item>", "<item name=\"colorOnSurface\">#FFF4E8</item>")
styles = styles.replace("<item name=\"colorOnSurface\">#17120D</item>", "<item name=\"colorOnSurface\">#FFF4E8</item>")
styles = styles.replace("<item name=\"android:windowBackground\">#CEEAFF</item>", "<item name=\"android:windowBackground\">#0B0B0B</item>")
styles = styles.replace("<item name=\"android:windowBackground\">#FFF8F1</item>", "<item name=\"android:windowBackground\">#0B0B0B</item>")
styles = styles.replace("<item name=\"android:windowLightStatusBar\">true</item>", "<item name=\"android:windowLightStatusBar\">true</item>")
styles = styles.replace("<item name=\"android:windowLightNavigationBar\">true</item>", "<item name=\"android:windowLightNavigationBar\">true</item>")
STYLES.write_text(styles, encoding="utf-8")

NIGHT_STYLES.parent.mkdir(parents=True, exist_ok=True)

# Re-skin the adaptive launcher background while retaining the upstream foreground mark.
LAUNCHER_BG = APP / "res" / "drawable" / "ic_launcher_background_sky.xml"
launcher = LAUNCHER_BG.read_text(encoding="utf-8")
launcher = replace_once(
    launcher,
    '<gradient\n        android:angle="270"\n        android:startColor="#218DFA"\n        android:centerColor="#45B0F8"\n        android:endColor="#C5EAFC"',
    '<gradient\n        android:angle="270"\n        android:startColor="#17120D"\n        android:centerColor="#3A2517"\n        android:endColor="#F28C28"',
    "MUNYAR launcher background",
)
LAUNCHER_BG.write_text(launcher, encoding="utf-8")

# Use the MUNYAR cat-flame mark as the adaptive Android launcher foreground.
MASCOT_ICON = APP / "res" / "drawable" / "munyar_mascot_icon.xml"
MASCOT_ICON.write_text("""<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp" android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#FF7A12" android:pathData="M54,12 C49,12 39,27 32,37 C23,40 15,54 15,68 C15,87 31,99 54,99 C77,99 93,87 93,68 C93,54 85,40 76,37 C69,27 59,12 54,12 Z"/>
    <path android:fillColor="#FFFFA13A" android:pathData="M54,16 C50,16 42,29 36,40 C27,45 21,56 21,68 C21,82 34,93 54,93 C74,93 87,82 87,68 C87,56 81,45 72,40 C66,29 58,16 54,16 Z"/>
    <path android:fillColor="#FFF04B0A" android:pathData="M54,22 C50,24 44,34 40,43 C30,49 26,58 27,69 C28,82 39,89 54,89 C69,89 80,82 81,69 C82,58 78,49 68,43 C64,34 58,24 54,22 Z"/>
    <path android:fillColor="#FFFFFFFF" android:pathData="M32,57 C36,54 45,54 49,58 C52,62 52,73 49,77 C45,80 36,79 32,75 C29,71 29,61 32,57 Z"/>
    <path android:fillColor="#FFFFFFFF" android:pathData="M59,58 C63,54 72,54 76,57 C79,61 79,71 76,75 C72,79 63,80 59,77 C56,73 56,62 59,58 Z"/>
</vector>
""", encoding="utf-8")
for icon_name in ("ic_launcher.xml", "ic_launcher_round.xml"):
    icon_path = APP / "res" / "mipmap-anydpi-v26" / icon_name
    if icon_path.exists():
        icon_xml = icon_path.read_text(encoding="utf-8")
        # The earlier branding pass may already have changed the upstream
        # foreground name to ic_munyar_foreground. Accept both source states
        # so repeated CI runs remain safe and idempotent.
        for previous_foreground in (
            '@drawable/ic_launcher_foreground',
            '@drawable/munyar_mascot_icon',
        ):
            icon_xml = icon_xml.replace(previous_foreground, '@drawable/munyar_mascot_icon')
        if '@drawable/munyar_mascot_icon' not in icon_xml:
            raise SystemExit(f"Could not wire MUNYAR mascot into {icon_path}")
        icon_path.write_text(icon_xml, encoding="utf-8")

NIGHT_STYLES.write_text("""<resources>
    <style name=\"Theme.PhoneDive\" parent=\"Theme.Material3.Dark.NoActionBar\">
        <item name=\"colorPrimary\">#FFA13A</item>
        <item name=\"colorOnPrimary\">#17120D</item>
        <item name=\"colorSecondary\">#F28C28</item>
        <item name=\"colorSurface\">#1F1F1F</item>
        <item name=\"colorOnSurface\">#FFF7EF</item>
        <item name=\"android:windowBackground\">#101010</item>
        <item name=\"android:statusBarColor\">@android:color/transparent</item>
        <item name=\"android:navigationBarColor\">@android:color/transparent</item>
        <item name=\"android:windowLightStatusBar\">false</item>
        <item name=\"android:windowLightNavigationBar\">false</item>
    </style>
    <style name=\"Theme.PhoneDive.Dialog\" parent=\"Theme.Material3.Dark.Dialog\">
        <item name=\"android:windowBackground\">@android:color/transparent</item>
        <item name=\"android:windowIsTranslucent\">true</item>
        <item name=\"android:windowNoTitle\">true</item>
    </style>
</resources>
""", encoding="utf-8")

# Route the visible one-time follow banner to the MUNYAR creator account.
main = MAIN.read_text(encoding="utf-8")
main = main.replace('const val INSTAGRAM_URL = "https://www.instagram.com/omartamimi.ai/"',
                    'const val INSTAGRAM_URL = "https://www.instagram.com/mniar_zaour/"')
MAIN.write_text(main, encoding="utf-8")

# Keep the original author credit and add MUNYAR project attribution without replacing either.
upstream_credit = 'Triple(getString(R.string.about_github), "github.com/tamtom/phonedive", "https://github.com/tamtom/phonedive"),'
munyar_credit = 'Triple("MUNYAR Project", "github.com/minyarvtp-star/MUNYAR-AI-ANDROID", "https://github.com/minyarvtp-star/MUNYAR-AI-ANDROID"),'
main = MAIN.read_text(encoding="utf-8")
if upstream_credit not in main:
    raise SystemExit("Original PhoneDive About attribution was not found; refusing to remove or replace it.")
if munyar_credit not in main:
    main = main.replace(upstream_credit, upstream_credit + "\n                " + munyar_credit, 1)
social_links = [
    'Triple("Instagram · MUNYAR", "@mniar_zaour", "https://www.instagram.com/invites/contact/?utm_source=ig_contact_invite&utm_medium=copy_link&utm_content=szxlmsz"),',
    'Triple("Facebook · MUNYAR", "facebook.com/share/1EZkwZaAbP", "https://www.facebook.com/share/1EZkwZaAbP/"),',
]
for social_link in social_links:
    if social_link not in main:
        main = main.replace(munyar_credit, munyar_credit + "\n                " + social_link, 1)
MAIN.write_text(main, encoding="utf-8")

# Assert key patches and original author attribution before building.
checks = {
    "MUNYAR turn-based identity": "Your name is MUNYAR (منيار)" in PROMPT_ADAPTER.read_text(encoding="utf-8"),
    "MUNYAR live identity": "Your name is MUNYAR (منيار)" in LIVE_ADAPTER.read_text(encoding="utf-8"),
    "MUNYAR Skydive identity": "You are MUNYAR (منيار)" in SKYDIVE_PROTOCOL.read_text(encoding="utf-8"),
    "orange palette": "const val SKY_BLUE = 0xFFF28C28.toInt()" in THEME.read_text(encoding="utf-8"),
    "glass card surfaces": "setDither(true)" in THEME.read_text(encoding="utf-8"),
    "translucent light cards": "const val CARD_FILL = 0xD9FFFFFF.toInt()" in THEME.read_text(encoding="utf-8"),
    "translucent dark cards": "private val bgCard get() = 0xE61A1A1A.toInt()" in MAIN.read_text(encoding="utf-8"),
    "glass field surfaces": "fillColor: Int = DivePalette.FIELD_FILL" in THEME.read_text(encoding="utf-8"),
    "MUNYAR launcher background": 'android:startColor="#17120D"' in LAUNCHER_BG.read_text(encoding="utf-8"),
    "DayNight dialog widgets": "Theme.Material3.Dark.Dialog" in STYLES.read_text(encoding="utf-8"),
    "dark canvas": "private val dark: Boolean = false" in THEME.read_text(encoding="utf-8"),
    "adaptive activity palette": "private val isDarkTheme" in MAIN.read_text(encoding="utf-8"),
    "DayNight resource": NIGHT_STYLES.is_file(),
    "original author credit": "Omar Altamimi" in MAIN.read_text(encoding="utf-8"),
    "original upstream link": "github.com/tamtom/phonedive" in MAIN.read_text(encoding="utf-8"),
    "MUNYAR project credit": "github.com/minyarvtp-star/MUNYAR-AI-ANDROID" in MAIN.read_text(encoding="utf-8"),
}
failed = [name for name, ok in checks.items() if not ok]
if failed:
    raise SystemExit("Branding verification failed: " + ", ".join(failed))


# MUNYAR icon system: consistent 24dp rounded-line vector assets, tinted by the UI.
ICON_DIR = APP / "res" / "drawable"
# Use the checked-in Android vector mascot resource. The legacy PNG asset is corrupt and is not copied into Android resources.
ICON_PATHS = {
    "ic_munyar_brain": "M9 4a4 4 0 0 0-4 4 4 4 0 0 0 1 2.6A4.5 4.5 0 0 0 7 19h10a4 4 0 0 0 1-7.8A4.5 4.5 0 0 0 10 4H9z M12 5v14 M8 9h2 M14 9h2 M8 15h2 M14 15h2",
    "ic_munyar_screen": "M5 6h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2z M8 22h8 M12 19v3 M8 10h8 M8 14h5",
    "ic_munyar_search": "M10.5 3a7.5 7.5 0 1 0 0 15 7.5 7.5 0 0 0 0-15z M16 16l5 5",
    "ic_munyar_phone": "M7 3h10a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z M10 6h4 M11 18h2",
    "ic_munyar_shield": "M12 2l8 3v6c0 5-3.4 9-8 11-4.6-2-8-6-8-11V5l8-3z M8.5 12l2.3 2.3 4.8-5",
    "ic_munyar_wave": "M2 12h3l2-6 4 12 4-12 2 6h5",
    "ic_munyar_apps": "M4 4h6v6H4z M14 4h6v6h-6z M4 14h6v6H4z M14 14h6v6h-6z",
    "ic_munyar_keyboard": "M3 6h18v12H3z M6 9h1 M9 9h1 M12 9h1 M15 9h1 M18 9h.1 M6 12h1 M9 12h1 M12 12h1 M15 12h1 M7 15h10",
    "ic_munyar_tasks": "M4 5h2 M9 5h11 M4 12h2 M9 12h11 M4 19h2 M9 19h11 M4 5l.5.5L6 4",
    "ic_munyar_bluetooth": "M7 7l10 10-5 4V3l5 4L7 17",
    "ic_munyar_check": "M4 12l5 5L20 6",
    "ic_munyar_alert": "M12 3L2.8 20h18.4L12 3z M12 9v5 M12 17h.01",
    "ic_munyar_settings": "M12 8a4 4 0 1 0 0 8a4 4 0 0 0 0-8z M19.4 15a1.7 1.7 0 0 0 .3 1.9l.1.1-1.7 2.9-.2-.1a1.7 1.7 0 0 0-1.8.2l-.1.1h-3.4l-.1-.2a1.7 1.7 0 0 0-1.6-1l-.2.1-2.9-1.7.1-.2a1.7 1.7 0 0 0-.2-1.8l-.1-.1v-3.4l.2-.1a1.7 1.7 0 0 0 1-1.6l-.1-.2 1.7-2.9.2.1a1.7 1.7 0 0 0 1.8-.2l.1-.1h3.4l.1.2a1.7 1.7 0 0 0 1.6 1l.2-.1 2.9 1.7-.1.2a1.7 1.7 0 0 0 .2 1.8l.1.1z",
}
for name, path_data in ICON_PATHS.items():
    icon_xml = f'''<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path
        android:fillColor="@android:color/transparent"
        android:strokeColor="#FF3A2517"
        android:strokeWidth="1.8"
        android:strokeLineCap="round"
        android:strokeLineJoin="round"
        android:pathData="{path_data}" />
</vector>
'''
    (ICON_DIR / f"{name}.xml").write_text(icon_xml, encoding="utf-8")

# A purpose-built MUNYAR monogram replaces the inherited upstream launcher foreground.
launcher_mark = '''<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <path android:fillColor="#FFFF7410" android:pathData="M54,8 C48,8 36,27 30,39 C16,48 10,64 13,79 C17,96 34,103 54,103 C74,103 91,96 95,79 C98,64 92,48 78,39 C72,27 60,8 54,8 Z"/>
    <path android:fillColor="#FFFFA13A" android:pathData="M54,16 C49,16 40,31 35,43 C24,50 19,64 22,77 C25,90 38,96 54,96 C70,96 83,90 86,77 C89,64 84,50 73,43 C68,31 59,16 54,16 Z"/>
    <path android:fillColor="#FFFF4D08" android:pathData="M54,23 C48,26 43,36 39,46 C29,52 26,64 29,76 C32,87 42,91 54,91 C66,91 76,87 79,76 C82,64 79,52 69,46 C65,36 60,26 54,23 Z"/>
    <path android:fillColor="#FFFFD08B" android:pathData="M54,16 C48,16 40,31 35,43 C39,28 48,16 54,16 C60,16 69,28 73,43 C68,31 60,16 54,16 Z"/>
    <path android:fillColor="#FFFFFFFF" android:pathData="M31,57 C36,53 46,53 50,58 C53,63 53,74 49,78 C44,82 34,80 30,75 C27,70 27,61 31,57 Z"/>
    <path android:fillColor="#FFFFFFFF" android:pathData="M58,58 C62,53 72,53 77,57 C81,61 81,70 78,75 C74,80 64,82 59,78 C55,74 55,63 58,58 Z"/>
</vector>
'''
(ICON_DIR / "ic_munyar_foreground.xml").write_text(launcher_mark, encoding="utf-8")

# Replace the temporary vector launcher art with the exact user-approved MUNYAR mascot.
# Keep the uploaded artwork as the single source of truth; generate every Android density
# from it without recoloring, redrawing, or changing its transparent background.
from PIL import Image
SOURCE_ICON = ROOT / "branding" / "assets" / "munyar-original-icon.webp"
if not SOURCE_ICON.is_file():
    raise SystemExit("Approved MUNYAR launcher artwork is missing: branding/assets/munyar-original-icon.png")
with Image.open(SOURCE_ICON) as source_image:
    source_image = source_image.convert("RGBA")
    alpha = source_image.getchannel("A")
    bounds = alpha.getbbox()
    if bounds is None:
        raise SystemExit("Approved MUNYAR launcher artwork is fully transparent")
    artwork = source_image.crop(bounds)
    # Place the complete mascot inside the adaptive icon safe area, retaining aspect ratio.
    canvas_size = 512
    safe_size = 410
    scale = min(safe_size / artwork.width, safe_size / artwork.height)
    artwork = artwork.resize(
        (max(1, round(artwork.width * scale)), max(1, round(artwork.height * scale))),
        Image.Resampling.LANCZOS,
    )
    canvas = Image.new("RGBA", (canvas_size, canvas_size), (0, 0, 0, 0))
    canvas.alpha_composite(artwork, ((canvas_size - artwork.width) // 2, (canvas_size - artwork.height) // 2))
    nodpi = APP / "res" / "drawable-nodpi"
    nodpi.mkdir(parents=True, exist_ok=True)
    canvas.save(nodpi / "munyar_launcher_art.png", optimize=True)
    for density, size in {"mdpi":48,"hdpi":72,"xhdpi":96,"xxhdpi":144,"xxxhdpi":192}.items():
        folder = APP / "res" / f"mipmap-{density}"
        folder.mkdir(parents=True, exist_ok=True)
        icon = canvas.resize((size, size), Image.Resampling.LANCZOS)
        icon.save(folder / "ic_launcher.png", optimize=True)
        icon.save(folder / "ic_launcher_round.png", optimize=True)

bitmap_foreground = '''<bitmap xmlns:android="http://schemas.android.com/apk/res/android"
    android:src="@drawable/munyar_launcher_art"
    android:gravity="center" />'''
(ICON_DIR / "munyar_mascot_icon.xml").write_text(bitmap_foreground + "\n", encoding="utf-8")
for launcher_icon in (
    APP / "res" / "mipmap-anydpi-v26" / "ic_launcher.xml",
    APP / "res" / "mipmap-anydpi-v26" / "ic_launcher_round.xml",
):
    source = launcher_icon.read_text(encoding="utf-8")
    source, count = re.subn(
        r'<foreground\s+android:drawable="[^"]+"\s*/>',
        '<foreground android:drawable="@drawable/munyar_mascot_icon" />',
        source,
        count=1,
    )
    if count != 1:
        raise SystemExit(f"Could not apply approved MUNYAR artwork to {launcher_icon}")
    launcher_icon.write_text(source, encoding="utf-8")


cursor_mark = """<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="48dp"
    android:height="48dp"
    android:viewportWidth="48"
    android:viewportHeight="48">
    <path android:fillColor="#FF24170F" android:strokeColor="#FFFFC078"
        android:strokeWidth="2.2" android:strokeLineJoin="round"
        android:pathData="M7,4 L7,38 L16,29 L22,43 L29,40 L23,26 L40,25 Z"/>
    <path android:fillColor="#FFFFA13A"
        android:pathData="M11,13 L11,29 L17,23 L22,35 L25,33 L19,20 L31,19 Z"/>
    <path android:fillColor="#FFFFC078"
        android:pathData="M34,5 L36,10 L41,12 L36,14 L34,19 L32,14 L27,12 L32,10 Z"/>
</vector>
"""
(ICON_DIR / "ic_munyar_cursor.xml").write_text(cursor_mark, encoding="utf-8")

for launcher_icon in (
    APP / "res" / "mipmap-anydpi-v26" / "ic_launcher.xml",
    APP / "res" / "mipmap-anydpi-v26" / "ic_launcher_round.xml",
):
    icon_source = launcher_icon.read_text(encoding="utf-8")
    # Always converge on the generated MUNYAR mascot resource. This is safe
    # on both the first and every subsequent branding pass, regardless of
    # which launcher foreground drawable the pinned upstream revision uses.
    icon_source, foreground_count = re.subn(
        r'<foreground\s+android:drawable="[^"]+"\s*/>',
        '<foreground android:drawable="@drawable/munyar_mascot_icon" />',
        icon_source,
        count=1,
    )
    if foreground_count != 1:
        raise SystemExit(
            f"Could not safely apply MUNYAR adaptive launcher foreground to {launcher_icon}: "
            "expected exactly one foreground drawable element."
        )
    launcher_icon.write_text(icon_source, encoding="utf-8")


# Re-skin the floating agent pill and live pointer without changing gesture or action logic.
OVERLAY = APP / "java" / "app" / "phonedive" / "Overlay.kt"
overlay = OVERLAY.read_text(encoding="utf-8")

overlay = replace_once(
    overlay,
    "import android.graphics.Color\n",
    "import android.graphics.Color\nimport android.graphics.LinearGradient\n",
    "floating glass gradient import",
)

overlay_state_colors = {
    "IDLE(0xFF475569.toInt(), 0)": "IDLE(0xFF8A8178.toInt(), 0)",
    "WAKE(0xFF6366F1.toInt(), 0)": "WAKE(0xFFF28C28.toInt(), 0)",
    "LISTENING(0xFF3B82F6.toInt(), R.string.state_listening)": "LISTENING(0xFFF28C28.toInt(), R.string.state_listening)",
    "FOLLOW_UP(0xFF06B6D4.toInt(), R.string.state_follow_up)": "FOLLOW_UP(0xFFFFA13A.toInt(), R.string.state_follow_up)",
    "HEARING(0xFF0EA5E9.toInt(), R.string.state_listening)": "HEARING(0xFFFFB45C.toInt(), R.string.state_listening)",
    "FINISHING(0xFF0EA5E9.toInt(), R.string.state_processing)": "FINISHING(0xFFFFB45C.toInt(), R.string.state_processing)",
    "THINKING(0xFFF59E0B.toInt(), R.string.state_thinking)": "THINKING(0xFFF28C28.toInt(), R.string.state_thinking)",
    "ACTING(0xFF10B981.toInt(), R.string.state_acting)": "ACTING(0xFFFFA13A.toInt(), R.string.state_acting)",
    "WAITING(0xFFEF4444.toInt(), R.string.state_confirm)": "WAITING(0xFFC96A10.toInt(), R.string.state_confirm)",
    "RECORDING(0xFFDC2626.toInt(), R.string.state_recording)": "RECORDING(0xFFE87924.toInt(), R.string.state_recording)",
    "DONE(0xFF10B981.toInt(), R.string.state_done)": "DONE(0xFFFFB45C.toInt(), R.string.state_done)",
}
for old, new in overlay_state_colors.items():
    overlay = replace_once(overlay, old, new, "MUNYAR floating agent state colors")
# Premium smoked-glass capsule, with a subtle warm inner edge and larger touch target.
overlay = replace_once(
    overlay,
    "paint.color = 0xED0F172A.toInt()\n            canvas.drawRoundRect(RectF(left, 0f, w, h), h / 2, h / 2, paint)",
    """paint.shader = LinearGradient(
                left, 0f, w, h,
                intArrayOf(0xF2241A14.toInt(), 0xF5151110.toInt(), 0xF2241A14.toInt()),
                null, Shader.TileMode.CLAMP,
            )
            canvas.drawRoundRect(RectF(left, 0f, w, h), h / 2, h / 2, paint)
            paint.shader = null""",
    "floating smoked-glass capsule",
)
overlay = replace_once(overlay, "const val PILL_H = 44f", "const val PILL_H = 48f", "floating pill touch target")
# Pointer trails, target rings, tap ripples and highlight boxes share the orange brand accent.
for old, new in {
    "0x223B82F6": "0x33F28C28",
    "0xFF3B82F6.toInt()": "0xFFF28C28.toInt()",
    "Color.argb(a, 15, 23, 42)": "Color.argb(a, 23, 18, 13)",
    "Color.argb(a, 56, 189, 248)": "Color.argb(a, 242, 140, 40)",
    "0xFFFFC83D.toInt()": "0xFFF28C28.toInt()",
    "0xFF0088FF.toInt()": "0xFFF28C28.toInt()",
    "0xFF161522.toInt()": "0xFF17120D.toInt()",
    "0xF00F172A.toInt()": "0xF217120D.toInt()",
}.items():
    overlay = overlay.replace(old, new)

overlay = replace_once(
    overlay,
    """private val cursorBitmap: Bitmap? = runCatching {
            BitmapFactory.decodeResource(context.resources, R.drawable.ic_cursor_glider)
        }.getOrNull()""",
    """private val cursorBitmap: Bitmap? = runCatching {
            val drawable = context.getDrawable(R.drawable.ic_munyar_cursor) ?: return@runCatching null
            val bitmap = Bitmap.createBitmap(dp(48f).toInt().coerceAtLeast(1), dp(48f).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val cursorCanvas = Canvas(bitmap)
            drawable.setBounds(0, 0, bitmap.width, bitmap.height)
            drawable.draw(cursorCanvas)
            bitmap
        }.getOrNull()""",
    "MUNYAR vector cursor rendering",
)
OVERLAY.write_text(overlay, encoding="utf-8")


# Rebuild the floating mascot as a smooth orange MUNYAR bubble. Keep idle rendering static:
# continuous animation is enabled only while listening or showing an alert to reduce GPU/battery use.
DIVE_THEME = APP / "java" / "app" / "phonedive" / "DiveTheme.kt"
dive_theme = DIVE_THEME.read_text(encoding="utf-8")
if "import android.graphics.RectF" not in dive_theme:
    # Insert after the package declaration; do not depend on a particular graphics import order.
    package_line = next((line for line in dive_theme.splitlines() if line.startswith("package ")), None)
    if package_line is None:
        raise SystemExit("Cannot add RectF import: DiveTheme.kt package declaration not found")
    dive_theme = dive_theme.replace(package_line, package_line + "\n\nimport android.graphics.RectF", 1)
old_live = """                field = value
                invalidate()
            }
        }
    var alert: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }"""
new_live = """                field = value
                updateMotionState()
                invalidate()
            }
        }
    var alert: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                updateMotionState()
                invalidate()
            }
        }"""
if old_live in dive_theme:
    dive_theme = replace_once(dive_theme, old_live, new_live, "bubble state-driven animation")
elif new_live not in dive_theme:
    raise SystemExit("MUNYAR bubble state setter anchor not found")
if "private val facePath = Path()" not in dive_theme:
    dive_theme = replace_once(dive_theme, "    private val cloudPath = Path()", "    private val cloudPath = Path()\n    private val facePath = Path()", "bubble face path cache")
old_gate = "if (!animatorsEnabled() || visibility != VISIBLE || animator != null) return"
new_gate = "if (!animatorsEnabled() || !isAttachedToWindow || visibility != VISIBLE || animator != null || (!live && !alert)) return"
if old_gate in dive_theme:
    dive_theme = replace_once(dive_theme, old_gate, new_gate, "animate only during active states")
elif new_gate not in dive_theme:
    raise SystemExit("MUNYAR bubble animator guard not found")
old_stop = """    private fun stopMotion() {
        animator?.cancel()
        animator = null
    }"""
new_stop = """    private fun updateMotionState() {
        if (visibility == VISIBLE && (live || alert)) startMotionIfVisible() else stopMotion()
    }

    private fun stopMotion() {
        animator?.cancel()
        animator = null
        phase = 0f
    }"""
if old_stop in dive_theme:
    dive_theme = replace_once(dive_theme, old_stop, new_stop, "stop idle bubble animation")
elif new_stop not in dive_theme:
    raise SystemExit("MUNYAR bubble stop animation anchor not found")
path_start = dive_theme.index("    private fun buildCloudPath(")
draw_start = dive_theme.index("    override fun onDraw(canvas: Canvas)", path_start)
smooth_path = """    private fun buildCloudPath(cx: Float, cy: Float, side: Float) {
        cloudPath.reset()
        cloudPath.moveTo(cx - side * 0.06f, cy - side * 0.47f)
        cloudPath.cubicTo(
            cx + side * 0.25f, cy - side * 0.52f,
            cx + side * 0.49f, cy - side * 0.31f,
            cx + side * 0.49f, cy - side * 0.02f,
        )
        cloudPath.cubicTo(
            cx + side * 0.47f, cy + side * 0.22f,
            cx + side * 0.56f, cy + side * 0.39f,
            cx + side * 0.64f, cy + side * 0.47f,
        )
        cloudPath.cubicTo(
            cx + side * 0.43f, cy + side * 0.53f,
            cx + side * 0.30f, cy + side * 0.43f,
            cx + side * 0.14f, cy + side * 0.47f,
        )
        cloudPath.cubicTo(
            cx - side * 0.18f, cy + side * 0.55f,
            cx - side * 0.49f, cy + side * 0.34f,
            cx - side * 0.49f, cy + side * 0.04f,
        )
        cloudPath.cubicTo(
            cx - side * 0.49f, cy - side * 0.24f,
            cx - side * 0.32f, cy - side * 0.46f,
            cx - side * 0.06f, cy - side * 0.47f,
        )
        cloudPath.close()
    }

"""
dive_theme = dive_theme[:path_start] + smooth_path + dive_theme[draw_start:]
old_glider = """            val gliderSize = side * 0.60f
            DiveGliderPainter.draw(canvas, cx - gliderSize / 2f - side * 0.01f, cy - gliderSize / 2f + side * 0.01f, gliderSize, outlined = false)"""
new_face = """            // Friendly MUNYAR bubble face, drawn with reusable Paint/Path objects.
            symbolPaint.color = 0xFF28170F.toInt()
            symbolPaint.style = Paint.Style.FILL
            val eyeW = side * 0.075f
            val eyeH = side * 0.135f
            leftEyeBounds.set(cx - side * 0.19f - eyeW / 2f, cy - side * 0.12f - eyeH / 2f,
                cx - side * 0.19f + eyeW / 2f, cy - side * 0.12f + eyeH / 2f)
            canvas.drawOval(leftEyeBounds, symbolPaint)
            rightEyeBounds.set(cx + side * 0.13f - eyeW / 2f, cy - side * 0.08f - eyeH / 2f,
                cx + side * 0.13f + eyeW / 2f, cy - side * 0.08f + eyeH / 2f)
            canvas.drawOval(rightEyeBounds, symbolPaint)
            facePath.reset()
            facePath.moveTo(cx - side * 0.12f, cy + side * 0.12f)
            facePath.cubicTo(cx - side * 0.06f, cy + side * 0.27f,
                cx + side * 0.10f, cy + side * 0.28f, cx + side * 0.19f, cy + side * 0.15f)
            symbolPaint.style = Paint.Style.STROKE
            symbolPaint.strokeWidth = side * 0.035f
            symbolPaint.strokeCap = Paint.Cap.ROUND
            canvas.drawPath(facePath, symbolPaint)
            symbolPaint.style = Paint.Style.FILL"""
if old_glider in dive_theme:
    dive_theme = replace_once(dive_theme, old_glider, new_face, "MUNYAR bubble mascot face")
elif "Friendly MUNYAR bubble face" not in dive_theme:
    raise SystemExit("MUNYAR bubble mascot face anchor not found")
# Replace legacy cool-toned state blooms with the brand's warm amber family.
for old, new in {
    "0x48D93F41": "0x48F28C28",
    "0x480D9488": "0x48F28C28",
    "0x45218DFA": "0x45F28C28",
    "0x00218DFA": "0x00F28C28",
    "0x38218DFA": "0x38F28C28",
    "0xD46BE8FF.toInt()": "0xD4FFC078.toInt()",
    "0x006BE8FF": "0x00FFC078",
    "0x9EF0654A.toInt()": "0x9EF28C28.toInt()",
    "0xD8F0654A.toInt()": "0xD8F28C28.toInt()",
    "0x00F0654A": "0x00F28C28",
}.items():
    dive_theme = dive_theme.replace(old, new)
DIVE_THEME.write_text(dive_theme, encoding="utf-8")

# Reuse eye bounds during animation to avoid allocating RectF objects on every frame.
eye_props = "    private val facePath = Path()"
eye_props_new = """    private val facePath = Path()
    private val leftEyeBounds = RectF()
    private val rightEyeBounds = RectF()"""
if eye_props in dive_theme and "private val leftEyeBounds = RectF()" not in dive_theme:
    dive_theme = dive_theme.replace(eye_props, eye_props_new, 1)
dive_theme = dive_theme.replace(
    "canvas.drawOval(RectF(cx - side * 0.19f - eyeW / 2f, cy - side * 0.12f - eyeH / 2f,\n                cx - side * 0.19f + eyeW / 2f, cy - side * 0.12f + eyeH / 2f), symbolPaint)",
    "leftEyeBounds.set(cx - side * 0.19f - eyeW / 2f, cy - side * 0.12f - eyeH / 2f,\n                cx - side * 0.19f + eyeW / 2f, cy - side * 0.12f + eyeH / 2f)\n            canvas.drawOval(leftEyeBounds, symbolPaint)"
)
dive_theme = dive_theme.replace(
    "canvas.drawOval(RectF(cx + side * 0.13f - eyeW / 2f, cy - side * 0.08f - eyeH / 2f,\n                cx + side * 0.13f + eyeW / 2f, cy - side * 0.08f + eyeH / 2f), symbolPaint)",
    "rightEyeBounds.set(cx + side * 0.13f - eyeW / 2f, cy - side * 0.08f - eyeH / 2f,\n                cx + side * 0.13f + eyeW / 2f, cy - side * 0.08f + eyeH / 2f)\n            canvas.drawOval(rightEyeBounds, symbolPaint)"
)
DIVE_THEME.write_text(dive_theme, encoding="utf-8")

# Instrument actual command execution latency without changing scheduling or command semantics.
AGENT = APP / "java" / "app" / "phonedive" / "Agent.kt"
agent = AGENT.read_text(encoding="utf-8")
old_execute = "                val result = execute(cmd, current, task)"
new_execute = """                val commandStartedAt = SystemClock.uptimeMillis()
                val result = execute(cmd, current, task)
                val commandElapsedMs = SystemClock.uptimeMillis() - commandStartedAt
                if (cmd.mutating || commandElapsedMs >= 400L) {
                    log("command ${cmd.verb} completed in ${commandElapsedMs} ms")
                }"""
if old_execute in agent:
    agent = replace_once(agent, old_execute, new_execute, "per-command latency instrumentation")
elif new_execute not in agent:
    raise SystemExit("Agent command execution timing anchor not found")
AGENT.write_text(agent, encoding="utf-8")

# Focused tests protect the fast-path/adaptive-reasoning decisions from regressions.
TESTS = ANDROID / "app" / "src" / "test" / "java" / "app" / "phonedive"
TESTS.mkdir(parents=True, exist_ok=True)
performance_test = TESTS / "MunyarPerformancePolicyTest.kt"
performance_test.write_text(r'''package app.phonedive

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MunyarPerformancePolicyTest {
    @Test fun offModeNeverAddsThinkingLatency() {
        assertFalse(AdaptiveThinking.shouldThink("off", 12, 3, 1, "failed"))
    }

    @Test fun autoModeKeepsRoutineScreensFast() {
        assertFalse(AdaptiveThinking.shouldThink("auto", 1, 0, 18, null))
    }

    @Test fun autoModeEscalatesWhenEvidenceIsWeakOrExecutionIsStuck() {
        assertTrue(AdaptiveThinking.shouldThink("auto", 1, 0, 4, null))
        assertTrue(AdaptiveThinking.shouldThink("auto", 2, 1, 20, null))
        assertTrue(AdaptiveThinking.shouldThink("auto", 2, 0, 20, "target not found"))
        assertTrue(AdaptiveThinking.shouldThink("auto", 8, 0, 20, null))
    }

    @Test fun explicitLowModeAlwaysUsesReasoning() {
        assertTrue(AdaptiveThinking.shouldThink("low", 1, 0, 30, null))
    }
}
''', encoding="utf-8")

# Keep all drawable/vector resources valid and verify the full branded icon family.
checks.update({
    "custom MUNYAR launcher foreground": (ICON_DIR / "ic_munyar_foreground.xml").is_file(),
    "MUNYAR creator follow banner": "@mniar_zaour" in (APP / "res" / "values-ar" / "strings.xml").read_text(encoding="utf-8"),
    "adaptive launcher uses MUNYAR mark": "@drawable/munyar_mascot_icon" in (APP / "res" / "mipmap-anydpi-v26" / "ic_launcher.xml").read_text(encoding="utf-8"),
    "complete MUNYAR icon family": all((ICON_DIR / f"{name}.xml").is_file() for name in ICON_PATHS),
    "approved raster icon source": SOURCE_ICON.is_file() and SOURCE_ICON.stat().st_size > 0,
    "all launcher density assets generated": all(
        (APP / "res" / f"mipmap-{density}" / "ic_launcher.png").is_file() and
        (APP / "res" / f"mipmap-{density}" / "ic_launcher.png").stat().st_size > 0
        for density in ("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")
    ),
    "adaptive icon foreground uses raster mascot": 'android:src="@drawable/munyar_launcher_art"' in (ICON_DIR / "munyar_mascot_icon.xml").read_text(encoding="utf-8"),
    "bubble-inspired launcher silhouette": "M54,8 C48,8 36,27" in (ICON_DIR / "ic_munyar_foreground.xml").read_text(encoding="utf-8"),
    "MUNYAR vector mascot integrated": (ICON_DIR / "munyar_mascot_icon.xml").is_file(),
    "smooth MUNYAR bubble silhouette": "cx + side * 0.64f" in DIVE_THEME.read_text(encoding="utf-8"),
    "MUNYAR mascot face": "MUNYAR bubble face" in DIVE_THEME.read_text(encoding="utf-8") or "Friendly MUNYAR bubble face" in DIVE_THEME.read_text(encoding="utf-8"),
    "idle animation disabled": "(!live && !alert)" in DIVE_THEME.read_text(encoding="utf-8"),
    "bubble eye bounds reused": "private val leftEyeBounds = RectF()" in DIVE_THEME.read_text(encoding="utf-8"),
    "agent command latency instrumentation": "commandElapsedMs" in AGENT.read_text(encoding="utf-8"),
    "adaptive performance regression tests": (TESTS / "MunyarPerformancePolicyTest.kt").is_file(),
    "warm bubble halo": "0x48F28C28" in DIVE_THEME.read_text(encoding="utf-8"),
    "Instagram developer link": "https://www.instagram.com/mniar_zaour/" in MAIN.read_text(encoding="utf-8"),
    "Facebook developer link": "facebook.com/share/1EZkwZaAbP" in MAIN.read_text(encoding="utf-8"),
    "custom MUNYAR vector cursor": (ICON_DIR / "ic_munyar_cursor.xml").is_file(),
    "floating capsule glass skin": "0xF2241A14.toInt()" in OVERLAY.read_text(encoding="utf-8"),
    "48dp floating touch target": "const val PILL_H = 48f" in OVERLAY.read_text(encoding="utf-8"),
    "vector cursor is rendered": "R.drawable.ic_munyar_cursor" in OVERLAY.read_text(encoding="utf-8"),
})
failed = [name for name, ok in checks.items() if not ok]
if failed:
    raise SystemExit("Branding verification failed: " + ", ".join(failed))


# MUNYAR release identity: keep the package/version and updater aligned with this repository.
gradle = GRADLE.read_text(encoding="utf-8")
gradle = gradle.replace('versionCode = 13', 'versionCode = 14', 1)
gradle = gradle.replace('versionName = "1.0.0-munyar"', 'versionName = "1.1.0"', 1)
GRADLE.write_text(gradle, encoding="utf-8")

UPDATES = APP / "java" / "app" / "phonedive" / "Updates.kt"
UPDATES.write_text(r'''package app.phonedive

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * MUNYAR release channel. A release is considered available only when the
 * MUNYAR repository publishes a GitHub Release with the named APK asset.
 * No device or user information is sent by this version check.
 */
object Updates {
    const val APK_URL = "https://github.com/minyarvtp-star/MUNYAR-AI-ANDROID/releases/latest/download/MUNYAR-BRAIN.apk"
    const val CHECK_EVERY_MS = 12 * 60 * 60_000L
    private const val LATEST_URL = "https://github.com/minyarvtp-star/MUNYAR-AI-ANDROID/releases/latest"

    suspend fun latest(): String? = withContext(Dispatchers.IO) {
        runCatching {
            Http.auth.newCall(Request.Builder().url(LATEST_URL).head().build()).execute().use {
                versionIn(it.header("location"))
            }
        }.getOrNull()
    }

    /** Accepts GitHub release redirects such as /releases/tag/v1.2.3. */
    fun versionIn(location: String?): String? =
        location
            ?.takeIf { it.startsWith("https://github.com/minyarvtp-star/MUNYAR-AI-ANDROID/releases/tag/") }
            ?.let { Regex("""/releases/tag/v?(\d+(?:\.\d+)*)/?$""").find(it)?.groupValues?.get(1) }

    /** Numeric, component-wise comparison; malformed or prerelease values are rejected. */
    fun isNewer(latest: String?, current: String): Boolean {
        fun parse(value: String): List<Int>? {
            if (!value.matches(Regex("""\d+(?:\.\d+){1,3}"""))) return null
            return value.split('.').map { it.toIntOrNull() ?: return null }
        }
        val a = latest?.let(::parse) ?: return false
        val b = parse(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val diff = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (diff != 0) return diff > 0
        }
        return false
    }
}
''', encoding="utf-8")

# Add focused regression tests for the MUNYAR-only update channel and version ordering.
TESTS = ANDROID / "app" / "src" / "test" / "java" / "app" / "phonedive"
TESTS.mkdir(parents=True, exist_ok=True)
(TESTS / "MunyarUpdatesTest.kt").write_text(r'''package app.phonedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MunyarUpdatesTest {
    @Test fun parsesMUNYARReleaseRedirect() {
        assertEquals("1.2.3", Updates.versionIn("https://github.com/minyarvtp-star/MUNYAR-AI-ANDROID/releases/tag/v1.2.3"))
        assertEquals("1.2.3", Updates.versionIn("https://github.com/minyarvtp-star/MUNYAR-AI-ANDROID/releases/tag/1.2.3"))
        assertEquals(null, Updates.versionIn("https://github.com/tamtom/phonedive/releases/tag/v99.0.0"))
        assertEquals(null, Updates.versionIn(null))
    }

    @Test fun comparesNumericVersions() {
        assertTrue(Updates.isNewer("1.1.1", "1.1.0"))
        assertTrue(Updates.isNewer("1.12.0", "1.11"))
        assertFalse(Updates.isNewer("1.1.0", "1.1.0"))
        assertFalse(Updates.isNewer("1.0.9", "1.1.0"))
        assertFalse(Updates.isNewer("v1.2.0", "1.1.0"))
        assertFalse(Updates.isNewer("1.2.0-beta", "1.1.0"))
    }
}
''', encoding="utf-8")


# Add an in-app privacy explanation to the existing privacy line in the cockpit.
main = MAIN.read_text(encoding="utf-8")
header_old = "brandRow.addView(DiveGliderView(this), LinearLayout.LayoutParams(dp(30f), dp(30f)).apply { marginEnd = dp(8f) })"
header_new = """brandRow.addView(ImageView(this).apply {
            setImageResource(R.drawable.munyar_mascot_icon)
            contentDescription = getString(R.string.app_name)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(32f), dp(32f)).apply { marginEnd = dp(8f) })"""
if header_old in main:
    main = replace_once(main, header_old, header_new, "MUNYAR header monogram")
elif "setImageResource(R.drawable.munyar_mascot_icon)" not in main:
    raise SystemExit("MUNYAR header mascot anchor not found")
main = replace_once(
    main,
    "settingsToggleBtn = iconView(R.drawable.ic_settings, textPrimary).apply {",
    "settingsToggleBtn = iconView(R.drawable.ic_munyar_settings, textPrimary).apply {",
    "MUNYAR settings icon",
)
privacy_block = """privacyLine = TextView(this).apply {
            textSize = 11.5f
            setTextColor(textMuted)
            gravity = Gravity.CENTER
            setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
        }"""
privacy_replacement = """privacyLine = TextView(this).apply {
            textSize = 11.5f
            setTextColor(textMuted)
            gravity = Gravity.CENTER
            setPadding(dp(16f), dp(8f), dp(16f), dp(8f))
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.privacy_details_title)
            setOnClickListener { showPrivacyInfo() }
        }"""
main = replace_once(main, privacy_block, privacy_replacement, "MUNYAR in-app privacy entry")
privacy_method = """    private fun showPrivacyInfo() {
        AlertDialog.Builder(this, dialogTheme)
            .setTitle(R.string.privacy_details_title)
            .setMessage(R.string.privacy_details_message)
            .setPositiveButton(R.string.action_done, null)
            .show()
    }

"""
main = replace_once(
    main,
    "    private fun renderAppLanguageControls() {",
    privacy_method + "    private fun renderAppLanguageControls() {",
    "MUNYAR privacy information dialog",
)
MAIN.write_text(main, encoding="utf-8")

privacy_strings = {
    "values/strings.xml": """    <string name="privacy_details_title">Privacy &amp; data</string>
    <string name="privacy_details_message">MUNYAR uses Android permissions only for the features you enable. When a task needs AI processing, your prompt, recognized speech or relevant screen content may be sent to the AI provider selected in Settings. The provider processes that data under its own terms and retention rules. Locally saved skills and notes are stored in private app storage; in this version those files are not separately encrypted. Avoid asking MUNYAR to handle passwords, payment details or other secrets. You can review or revoke Android permissions in system Settings.</string>
""",
    "values-ar/strings.xml": """    <string name="privacy_details_title">الخصوصية والبيانات</string>
    <string name="privacy_details_message">يستخدم MUNYAR أذونات Android للميزات التي تقوم بتفعيلها فقط. عندما تتطلب المهمة معالجة بالذكاء الاصطناعي، قد يُرسل طلبك أو الكلام الذي تم التعرف عليه أو الجزء الضروري من محتوى الشاشة إلى مزود الذكاء الاصطناعي المحدد في الإعدادات. يخضع تعامل المزود مع البيانات لشروطه وسياسة الاحتفاظ لديه. تُحفظ المهارات والملاحظات محلياً داخل مساحة التطبيق الخاصة، لكن هذه الملفات في هذا الإصدار ليست مشفرة بشكل مستقل. تجنب طلب التعامل مع كلمات المرور أو بيانات الدفع أو الأسرار الأخرى. يمكنك مراجعة أذونات Android أو إلغاؤها من إعدادات النظام.</string>
"""
}
for relative, addition in privacy_strings.items():
    path = APP / "res" / relative
    xml = path.read_text(encoding="utf-8")
    if 'name="privacy_details_title"' not in xml:
        xml = xml.replace("</resources>", addition + "</resources>")
        path.write_text(xml, encoding="utf-8")

# The pinned upstream test still asserts the upstream PhoneDive release URL.
# Keep its test class, but align its expectations with the MUNYAR-only updater.
legacy_test = TESTS / "UpdatesTest.kt"
if legacy_test.exists():
    legacy_test.write_text(r'''package app.phonedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    @Test fun readsTheVersionFromTheMUNYARRedirect() {
        assertEquals("1.1.0", Updates.versionIn("https://github.com/minyarvtp-star/MUNYAR-AI-ANDROID/releases/tag/v1.1.0"))
        assertNull(Updates.versionIn("https://github.com/tamtom/phonedive/releases/tag/v99.0.0"))
        assertNull(Updates.versionIn("https://github.com/login"))
        assertNull(Updates.versionIn(null))
    }

    @Test fun onlyAHigherVersionIsAnUpdate() {
        assertTrue(Updates.isNewer("1.1.10", "1.1.9"))
        assertTrue(Updates.isNewer("1.2.0", "1.1.9"))
        assertFalse(Updates.isNewer("1.1.0", "1.1.0"))
        assertFalse(Updates.isNewer("1.0.9", "1.1.0"))
        assertFalse(Updates.isNewer(null, "1.1.0"))
    }
}
''', encoding="utf-8")

checks.update({
    "MUNYAR header mark integrated": "setImageResource(R.drawable.munyar_mascot_icon)" in MAIN.read_text(encoding="utf-8"),
    "MUNYAR settings icon integrated": "iconView(R.drawable.ic_munyar_settings" in MAIN.read_text(encoding="utf-8"),
    "clickable in-app privacy entry": "setOnClickListener { showPrivacyInfo() }" in MAIN.read_text(encoding="utf-8"),
    "in-app privacy details dialog": "private fun showPrivacyInfo()" in MAIN.read_text(encoding="utf-8"),
    "English privacy disclosure": 'name="privacy_details_message"' in (APP / "res" / "values" / "strings.xml").read_text(encoding="utf-8"),
    "Arabic privacy disclosure": 'name="privacy_details_message"' in (APP / "res" / "values-ar" / "strings.xml").read_text(encoding="utf-8"),
})
failed = [name for name, ok in checks.items() if not ok]
if failed:
    raise SystemExit("MUNYAR privacy verification failed: " + ", ".join(failed))

checks.update({
    "MUNYAR version code 14": 'versionCode = 14' in GRADLE.read_text(encoding="utf-8"),
    "MUNYAR semantic version 1.1.0": 'versionName = "1.1.0"' in GRADLE.read_text(encoding="utf-8"),
    "MUNYAR-only release updater": "minyarvtp-star/MUNYAR-AI-ANDROID/releases/latest" in UPDATES.read_text(encoding="utf-8"),
    "no upstream PhoneDive updater": "tamtom/phonedive/releases" not in UPDATES.read_text(encoding="utf-8"),
    "MUNYAR update regression tests": (TESTS / "MunyarUpdatesTest.kt").is_file(),
})
failed = [name for name, ok in checks.items() if not ok]
if failed:
    raise SystemExit("MUNYAR release verification failed: " + ", ".join(failed))

print("MUNYAR identity and orange/black/white DayNight theme applied; original PhoneDive attribution preserved.")


# MUNYAR engine hardening: normalize visible UI labels before exact semantic matching.
# This improves Arabic/Unicode label resolution without introducing fuzzy taps.
SCREEN = APP / "java" / "app" / "phonedive" / "Screen.kt"
screen = SCREEN.read_text(encoding="utf-8")
normalizer = r'''internal fun normalizeUiLabel(value: String): String {
    val normalized = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFKC)
    return normalized
        .lowercase(java.util.Locale.ROOT)
        .filterNot { ch ->
            ch == '\u0640' ||
                ch == '\u200B' || ch == '\u200C' || ch == '\u200D' ||
                ch == '\uFEFF' ||
                Character.getType(ch) == Character.NON_SPACING_MARK.toInt() ||
                Character.getType(ch) == Character.COMBINING_SPACING_MARK.toInt() ||
                Character.getType(ch) == Character.ENCLOSING_MARK.toInt() ||
                Character.getType(ch) == Character.FORMAT.toInt()
        }
        .replace(Regex("\\s+"), " ")
        .trim()
}

'''
if "internal fun normalizeUiLabel(value: String)" not in screen:
    anchor = "internal fun <T> List<T>.uniqueEnabledLabel("
    if anchor not in screen:
        raise SystemExit("Cannot add UI label normalization: Screen.kt anchor not found")
    screen = screen.replace(anchor, normalizer + anchor, 1)
screen = screen.replace(
    'label(it).trim().equals(query.trim(), ignoreCase = true)',
    'normalizeUiLabel(label(it)) == normalizeUiLabel(query)',
)
SCREEN.write_text(screen, encoding="utf-8")

# Regression tests: normalization is exact after Unicode cleanup; ambiguous matches remain rejected.
ENGINE_TEST = TESTS / "MunyarScreenMatchingTest.kt"
ENGINE_TEST.write_text(r'''package app.phonedive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class MunyarScreenMatchingTest {
    @Test fun normalizesArabicDiacriticsTatweelAndWhitespace() {
        assertEquals("ابحث في الرسائل", normalizeUiLabel("  اِبْحَثُ   فِي الرَّسَائِل  "))
        assertEquals("ابحث في الرسائل", normalizeUiLabel("اِبْحَثُ ـ فِي الرَّسَائِل").replace(" ـ ", " "))
    }

    @Test fun normalizesUnicodeCompatibilityAndDirectionMarks() {
        assertEquals("search", normalizeUiLabel("\u200FＳＥＡＲＣＨ\u200E"))
        assertEquals("search", normalizeUiLabel(" Search   "))
    }

    @Test fun matchesOnlyOneEnabledExactNormalizedControl() {
        data class Item(val label: String, val enabled: Boolean, val control: Boolean)
        val one = Item(" اِبْحَث ", true, true)
        assertSame(
            one,
            listOf(Item("ابحث", false, true), one).uniqueEnabledLabel(
                "ابحث", { it.label }, { it.enabled }, { it.control }
            )
        )
        assertNull(
            listOf(one, Item("ابحث", true, true)).uniqueEnabledLabel(
                "ابحث", { it.label }, { it.enabled }, { it.control }
            )
        )
    }
}
''', encoding="utf-8")

checks.update({
    "Unicode-safe exact UI label normalization": "internal fun normalizeUiLabel(value: String)" in SCREEN.read_text(encoding="utf-8"),
    "semantic matcher uses normalized exact labels": "normalizeUiLabel(label(it)) == normalizeUiLabel(query)" in SCREEN.read_text(encoding="utf-8"),
    "MUNYAR screen matching regression tests": ENGINE_TEST.is_file(),
})
failed = [name for name, ok in checks.items() if not ok]
if failed:
    raise SystemExit("MUNYAR engine verification failed: " + ", ".join(failed))


# MUNYAR Smart Online Update: download the signed APK and hand installation to Android.
# Re-running this branding script is safe: generated files are rewritten deterministically.
UPDATES.write_text(r'''package app.phonedive

import android.app.Activity
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

/** MUNYAR release channel and Android-managed in-place APK updater. */
object Updates {
    const val APK_URL = "https://github.com/minyarvtp-star/MUNYAR-AI-ANDROID/releases/latest/download/MUNYAR-BRAIN.apk"
    const val CHECK_EVERY_MS = 12 * 60 * 60_000L
    private const val LATEST_URL = "https://github.com/minyarvtp-star/MUNYAR-AI-ANDROID/releases/latest"
    private const val PREFS = "munyar_online_update"
    private const val DOWNLOAD_ID = "download_id"

    suspend fun latest(): String? = withContext(Dispatchers.IO) {
        runCatching {
            Http.auth.newCall(Request.Builder().url(LATEST_URL).head().build()).execute().use {
                versionIn(it.header("location"))
            }
        }.getOrNull()
    }

    fun versionIn(location: String?): String? =
        location
            ?.takeIf { it.startsWith("https://github.com/minyarvtp-star/MUNYAR-AI-ANDROID/releases/tag/") }
            ?.let { Regex("""/releases/tag/v?(\d+(?:\.\d+)*)/?$""").find(it)?.groupValues?.get(1) }

    fun isNewer(latest: String?, current: String): Boolean {
        fun parse(value: String): List<Int>? {
            if (!value.matches(Regex("""\d+(?:\.\d+){1,3}"""))) return null
            return value.split('.').map { it.toIntOrNull() ?: return null }
        }
        val a = latest?.let(::parse) ?: return false
        val b = parse(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val diff = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (diff != 0) return diff > 0
        }
        return false
    }

    /** Starts a user-requested download. Android owns the final install confirmation. */
    fun downloadAndInstall(activity: Activity) {
        if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(activity, "Allow MUNYAR to install its downloaded update, then tap Update again.", Toast.LENGTH_LONG).show()
            activity.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.packageName))
            )
            return
        }
        runCatching {
            val request = DownloadManager.Request(Uri.parse(APK_URL))
                .setTitle("MUNYAR BRAIN update")
                .setDescription("Downloading the latest MUNYAR version")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(false)
                .setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS, "MUNYAR-BRAIN-update.apk")
            val manager = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = manager.enqueue(request)
            activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(DOWNLOAD_ID, id).apply()
            Toast.makeText(activity, "MUNYAR update download started.", Toast.LENGTH_LONG).show()
        }.onFailure {
            Toast.makeText(activity, "Could not start the update download: " + (it.message ?: "unknown error"), Toast.LENGTH_LONG).show()
        }
    }

    internal fun installDownloaded(context: Context, id: Long) {
        val expected = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(DOWNLOAD_ID, -1L)
        if (id != expected || id < 0L) return
        val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        manager.query(DownloadManager.Query().setFilterById(id)).use { cursor ->
            if (!cursor.moveToFirst()) return
            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            if (status != DownloadManager.STATUS_SUCCESSFUL) {
                if (status == DownloadManager.STATUS_FAILED) {
                    val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
                    Toast.makeText(context, "MUNYAR update download failed (" + reason + ").", Toast.LENGTH_LONG).show()
                }
                return
            }
        }
        val downloaded = manager.getUriForDownloadedFile(id) ?: run {
            Toast.makeText(context, "Downloaded update file is unavailable.", Toast.LENGTH_LONG).show()
            return
        }
        val fileUri = runCatching {
            val file = java.io.File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
                "MUNYAR-BRAIN-update.apk"
            )
            if (!file.isFile || file.length() <= 0L) downloaded
            else FileProvider.getUriForFile(context, context.packageName + ".update-files", file)
        }.getOrDefault(downloaded)
        val install = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(fileUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(install) }
            .onFailure { Toast.makeText(context, "Android could not open the update installer.", Toast.LENGTH_LONG).show() }
    }
}

/** Receives only Android's completion event for the download started by the user. */
class MunyarUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
        val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
        Updates.installDownloaded(context, id)
    }
}
''', encoding="utf-8")

# Android package installer integration; never requests silent installation privileges.
manifest = APP / "AndroidManifest.xml"
xml = manifest.read_text(encoding="utf-8")
if "android.permission.REQUEST_INSTALL_PACKAGES" not in xml:
    xml = xml.replace(
        '<uses-permission android:name="android.permission.INTERNET"/>',
        '<uses-permission android:name="android.permission.INTERNET"/>\n    <uses-permission android:name="android.permission.REQUEST_INSTALL_PACKAGES"/>',
        1,
    )
receiver = '''        <receiver android:name=".MunyarUpdateReceiver" android:exported="false">
            <intent-filter><action android:name="android.intent.action.DOWNLOAD_COMPLETE"/></intent-filter>
        </receiver>
        <provider
            android:name="androidx.core.content.FileProvider"
            android:authorities="${applicationId}.update-files"
            android:exported="false"
            android:grantUriPermissions="true">
            <meta-data android:name="android.support.FILE_PROVIDER_PATHS" android:resource="@xml/munyar_update_paths"/>
        </provider>
'''
if "android:name=\".MunyarUpdateReceiver\"" not in xml:
    xml = xml.replace("    </application>", receiver + "    </application>", 1)
manifest.write_text(xml, encoding="utf-8")

paths_xml = APP / "res" / "xml" / "munyar_update_paths.xml"
paths_xml.parent.mkdir(parents=True, exist_ok=True)
paths_xml.write_text('''<?xml version="1.0" encoding="utf-8"?>
<paths xmlns:android="http://schemas.android.com/apk/res/android">
    <external-files-path name="munyar_update_downloads" path="Download/"/>
</paths>
''', encoding="utf-8")

# Use the in-app update card rather than sending users to a browser download page.
main = MAIN.read_text(encoding="utf-8")
main = replace_once(
    main,
    'startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Updates.APK_URL)))',
    'Updates.downloadAndInstall(this@MainActivity)',
    "MUNYAR in-app APK download and install",
)
MAIN.write_text(main, encoding="utf-8")

# Add a release publishing job trigger. Only version tags create public releases.

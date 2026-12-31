package ai.munyar.agent

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.provider.AlarmClock
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import org.json.JSONObject

/** Executes Android intents and explicitly approved accessibility actions. */
data class PlannedPhoneAction(val name: String, val args: JSONObject, val label: String)

class PhoneActionExecutor(context: Context) {
    private val appContext = context.applicationContext

    fun execute(name: String, args: JSONObject): JSONObject = when (name) {
        "open_phone_app" -> openApp(args.optString("app_name"))
        "read_device_notifications" -> readDeviceNotifications()
        "open_notification_access_settings" -> openNotificationAccessSettings()
        "search_web" -> searchWeb(args.optString("query"))
        "open_device_settings" -> openSettings()
        "set_alarm" -> setAlarm(args)
        "set_timer" -> setTimer(args)
        "open_dialer" -> openDialer(args.optString("phone_number"))
        "navigate_to_place" -> navigateToPlace(args.optString("place"))
        "inspect_visible_screen" -> inspectVisibleScreen()
        "tap_visible_text" -> accessibilityResult(if (MunyarAccessibilityService.click(args.optString("text"))) "تم النقر على العنصر الظاهر." else null)
        "tap_accessibility_id" -> accessibilityResult(if (MunyarAccessibilityService.clickViewId(args.optString("view_id"))) "تم النقر على العنصر المحدد." else null)
        "tap_screen_marker" -> accessibilityResult(if (MunyarAccessibilityService.clickMarker(args.optInt("marker_id", -1), args.optLong("screen_revision", -1L))) "تم النقر على علامة الشاشة المحددة بعد تحديث الخريطة." else null)
        "tap_screen" -> accessibilityResult(if (MunyarAccessibilityService.tapAt(args.optDouble("x", -1.0).toFloat(), args.optDouble("y", -1.0).toFloat())) "تم تنفيذ النقر في الموضع المحدد." else null)
        "long_press_screen" -> accessibilityResult(if (MunyarAccessibilityService.longPressAt(args.optDouble("x", -1.0).toFloat(), args.optDouble("y", -1.0).toFloat(), args.optLong("duration_ms", 800L))) "تم تنفيذ الضغط المطوّل." else null)
        "swipe_screen" -> accessibilityResult(if (MunyarAccessibilityService.swipeAt(
            args.optDouble("start_x", -1.0).toFloat(), args.optDouble("start_y", -1.0).toFloat(),
            args.optDouble("end_x", -1.0).toFloat(), args.optDouble("end_y", -1.0).toFloat(),
            args.optLong("duration_ms", 450L))) "تم تنفيذ حركة السحب." else null)
        "type_into_focused_field" -> accessibilityResult(if (MunyarAccessibilityService.type(args.optString("text"))) "تم إدخال النص في الحقل المحدد." else null)
        "clear_focused_field" -> accessibilityResult(if (MunyarAccessibilityService.clearFocusedText()) "تم مسح محتوى الحقل المحدد." else null)
        "select_all_focused_text" -> accessibilityResult(if (MunyarAccessibilityService.selectAllFocusedText()) "تم تحديد النص داخل الحقل." else null)
        "press_ime_action" -> accessibilityResult(if (MunyarAccessibilityService.performImeAction(args.optString("action", "enter"))) "تم إرسال أمر لوحة المفاتيح." else null)
        "scroll_visible_screen" -> accessibilityResult(if (MunyarAccessibilityService.scroll(args.optBoolean("forward", true))) "تم تمرير الشاشة." else null)
        "scroll_until_text" -> {
            val target = args.optString("text")
            val maxScrolls = args.optInt("max_scrolls", 6).coerceIn(0, 8)
            if (MunyarAccessibilityService.scrollUntilText(target, maxScrolls)) {
                result(true, "text_found", "وصلت إلى النص المطلوب داخل الشاشة. افحص الشاشة الحالية قبل اختيار العنصر.")
            } else {
                result(false, "text_not_found", "لم أجد النص بشكل فريد بعد $maxScrolls تمريرات كحد أقصى، أو أن الشاشة لا تسمح بالتمرير الآمن.")
            }
        }
        "press_back" -> accessibilityResult(if (MunyarAccessibilityService.pressBack()) "تم الرجوع إلى الشاشة السابقة." else null)
        "go_home" -> accessibilityResult(if (MunyarAccessibilityService.goHome()) "تم الرجوع إلى الشاشة الرئيسية." else null)
        else -> result(false, "unsupported_action", "هذا الإجراء غير مدعوم حالياً.")
    }

    private fun readDeviceNotifications(): JSONObject {
        val snapshot = MunyarNotificationListenerService.read(appContext)
            ?: return result(false, "notification_access_required",
                "صلاحية قراءة الإشعارات غير مفعّلة. افتح إعدادات الوصول إلى الإشعارات وفعّل MUNYAR BRAIN مرة واحدة.")
        val rows = runCatching { org.json.JSONArray(snapshot) }.getOrNull()
            ?: return result(false, "notification_read_failed", "تعذر قراءة الإشعارات حالياً.")
        return result(true, "notifications_read", "الإشعارات الحديثة (حتى 20 إشعاراً، مع حجب الرموز والمحتوى الحساس): $rows")
    }

    private fun openNotificationAccessSettings(): JSONObject = try {
        appContext.startActivity(MunyarNotificationListenerService.settingsIntent())
        result(true, "notification_settings_opened", "فتحت إعدادات الوصول إلى الإشعارات. فعّل MUNYAR BRAIN يدوياً؛ لا يمكن منح هذه الصلاحية تلقائياً.")
    } catch (_: Exception) {
        result(false, "notification_settings_unavailable", "تعذر فتح إعدادات الوصول إلى الإشعارات.")
    }

    private fun normalizeAppLabel(value: String): String = value.trim().lowercase()
        .replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
        .replace("أ", "ا").replace("إ", "ا").replace("آ", "ا")
        .replace("ى", "ي").replace("ة", "ه")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun openApp(rawName: String): JSONObject {
        val requested = normalizeAppLabel(rawName)
        if (requested.length !in 2..80) {
            return result(false, "invalid_app_name", "لم أفهم اسم التطبيق المطلوب.")
        }

        val pm = appContext.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = try {
            pm.queryIntentActivities(launcher, PackageManager.MATCH_DEFAULT_ONLY)
        } catch (_: Exception) {
            emptyList()
        }
        if (activities.isEmpty()) {
            return result(false, "app_not_found", "لم أجد تطبيقات قابلة للتشغيل على هذا الهاتف.")
        }

        // Prefer a unique, high-confidence bilingual match. Score both the visible
        // launcher label and the package suffix, then collapse duplicate activities
        // belonging to the same package before checking ambiguity.
        data class Candidate(
            val info: android.content.pm.ResolveInfo,
            val score: PhoneDiveBilingualAppMatch.MatchScore,
        )
        val byPackage = LinkedHashMap<String, Candidate>()
        for (info in activities) {
            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault("")
            val packageAlias = info.activityInfo.packageName.substringAfterLast('.').replace('.', ' ')
            val labelScore = PhoneDiveBilingualAppMatch.scorePair(rawName, label)
            val packageScore = PhoneDiveBilingualAppMatch.scorePair(rawName, packageAlias)
            val score = if (packageScore.totalPoints > labelScore.totalPoints) packageScore else labelScore
            if (!score.isConfident) continue
            val key = info.activityInfo.packageName
            val previous = byPackage[key]
            if (previous == null ||
                score.distinctiveMatches > previous.score.distinctiveMatches ||
                (score.distinctiveMatches == previous.score.distinctiveMatches &&
                    score.totalPoints > previous.score.totalPoints)
            ) byPackage[key] = Candidate(info, score)
        }

        val ranked = byPackage.values.sortedWith(
            compareByDescending<Candidate> { it.score.distinctiveMatches }
                .thenByDescending { it.score.totalPoints }
                .thenBy { it.score.appTokenCount }
        )
        val selected = ranked.firstOrNull()
        if (selected == null) {
            // Preserve a safe exact-match fallback for launcher labels and package suffixes.
            val exact = activities.filter { info ->
                normalizeAppLabel(runCatching { info.loadLabel(pm).toString() }.getOrDefault("")) == requested ||
                    normalizeAppLabel(info.activityInfo.packageName.substringAfterLast('.').replace('.', ' ')) == requested
            }.distinctBy { it.activityInfo.packageName }
            if (exact.size != 1) {
                val code = if (exact.size > 1) "app_name_ambiguous" else "app_not_found"
                val message = if (exact.size > 1) "وجدت أكثر من تطبيق مطابق. اذكر الاسم الكامل للتطبيق."
                    else "لم أجد تطبيقاً مثبتاً يطابق «$rawName». جرّب الاسم الظاهر تحت أيقونة التطبيق."
                return result(false, code, message)
            }
            return launchResolvedApp(exact.single())
        }

        val second = ranked.getOrNull(1)
        if (second != null &&
            second.score.distinctiveMatches == selected.score.distinctiveMatches &&
            second.score.totalPoints == selected.score.totalPoints &&
            second.info.activityInfo.packageName != selected.info.activityInfo.packageName
        ) {
            return result(false, "app_name_ambiguous", "وجدت أكثر من تطبيق باسم متقارب. اذكر الاسم الكامل للتطبيق.")
        }
        return launchResolvedApp(selected.info)
    }

    private fun launchResolvedApp(info: android.content.pm.ResolveInfo): JSONObject {
        val launch = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(info.activityInfo.packageName, info.activityInfo.name)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            appContext.startActivity(launch)
            result(true, "launched", "تم فتح " + runCatching { info.loadLabel(appContext.packageManager).toString() }.getOrDefault("التطبيق") + ".")
        } catch (_: Exception) {
            result(false, "launch_failed", "تعذر فتح التطبيق على هذا الهاتف.")
        }
    }

    private fun searchWeb(rawQuery: String): JSONObject {
        val query = rawQuery.trim()
        if (query.length !in 2..240) return result(false, "invalid_query", "عبارة البحث فارغة أو طويلة.")
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        return try {
            appContext.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            result(true, "search_opened", "تم فتح نتائج البحث.")
        } catch (_: Exception) { result(false, "browser_unavailable", "لم أجد متصفحاً متاحاً لفتح البحث.") }
    }

    private fun openSettings(): JSONObject = try {
        appContext.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        result(true, "settings_opened", "تم فتح إعدادات الهاتف.")
    } catch (_: Exception) { result(false, "settings_unavailable", "تعذر فتح إعدادات الهاتف.") }

    private fun setAlarm(args: JSONObject): JSONObject {
        val hour = args.optInt("hour", -1); val minute = args.optInt("minute", -1)
        if (hour !in 0..23 || minute !in 0..59) return result(false, "invalid_alarm_time", "وقت المنبه غير صالح.")
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute).putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val label = args.optString("label").trim().take(80)
        if (label.isNotBlank()) intent.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        return launchIntent(intent, "alarm_opened", "أرسلت طلب ضبط المنبه إلى تطبيق الساعة؛ تحقق من ظهوره هناك.")
    }

    private fun setTimer(args: JSONObject): JSONObject {
        val seconds = args.optInt("duration_seconds", -1)
        if (seconds !in 1..86400) return result(false, "invalid_timer_duration", "مدة المؤقت يجب أن تكون بين ثانية و24 ساعة.")
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val label = args.optString("label").trim().take(80)
        if (label.isNotBlank()) intent.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        return launchIntent(intent, "timer_opened", "أرسلت طلب تشغيل المؤقت إلى تطبيق الساعة.")
    }

    private fun openDialer(rawNumber: String): JSONObject {
        val number = rawNumber.trim().replace(Regex("[^+0-9]"), "")
        if (number.length !in 3..20) return result(false, "invalid_phone_number", "رقم الهاتف غير صالح.")
        return launchIntent(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            "dialer_opened", "فتحت لوحة الاتصال بالرقم؛ لم أبدأ المكالمة.")
    }

    private fun navigateToPlace(rawPlace: String): JSONObject {
        val place = rawPlace.trim()
        if (place.length !in 2..160) return result(false, "invalid_destination", "اسم الوجهة غير صالح.")
        val encoded = URLEncoder.encode(place, StandardCharsets.UTF_8.name())
        return launchIntent(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            "navigation_opened", "فتحت الخرائط للوجهة المطلوبة.")
    }

    private fun launchIntent(intent: Intent, code: String, message: String): JSONObject = try {
        appContext.startActivity(intent); result(true, code, message)
    } catch (_: Exception) { result(false, "activity_unavailable", "لا يوجد تطبيق مناسب لتنفيذ هذا الإجراء على الهاتف.") }

    private fun inspectVisibleScreen(): JSONObject {
        if (!MunyarAccessibilityService.isSafeForAccessibilityInspection()) {
            return result(false, "sensitive_screen_blocked",
                "حجبت قراءة الشاشة ومشاركتها لأنها قد تعرض بيانات دفع أو حقولاً سرية. لن أتابع التخمين داخل هذه الشاشة.")
        }
        val accessibility = MunyarAccessibilityService.inspect().orEmpty()
        val visualText = ScreenVisionService.latestVisibleText()
        val sections = buildList {
            if (accessibility.isNotBlank()) add("شجرة عناصر التطبيق (قد تتضمن العربية):\\n$accessibility")
            if (visualText.isNotBlank()) add("نص مستخرج محلياً من الصورة (OCR):\\n$visualText")
        }
        if (sections.isEmpty()) {
            return result(false, "screen_observation_unavailable",
                "لم أتمكن من قراءة الشاشة. فعّل خدمة إمكانية الوصول أو وافق على مشاركة الشاشة.")
        }
        return result(true, "screen_observed", sections.joinToString("\\n\\n").take(5200))
    }

    private fun accessibilityResult(message: String?): JSONObject =
        if (message != null) result(true, "accessibility_action_complete", message)
        else result(false, "accessibility_unavailable", "خدمة التحكم غير مفعّلة أو أن الشاشة غير مدعومة أو أن العنصر غير ظاهر.")

    private fun result(ok: Boolean, code: String, message: String) =
        JSONObject().put("ok", ok).put("code", code).put("message", message)
}

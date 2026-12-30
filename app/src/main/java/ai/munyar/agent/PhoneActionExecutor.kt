package ai.munyar.agent

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.provider.AlarmClock
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import org.json.JSONObject

/**
 * Executes a deliberately small, auditable set of phone actions.
 * UI inspection and interaction are opt-in, allowlisted, and require an approved task plan.
 * It never sends messages, publishes content, or changes account data.
 */
data class PlannedPhoneAction(val name: String, val args: JSONObject, val label: String)

class PhoneActionExecutor(context: Context) {
    private val appContext = context.applicationContext

    private val appPackages = mapOf(
        "facebook" to listOf("com.facebook.katana", "com.facebook.lite"),
        "فيسبوك" to listOf("com.facebook.katana", "com.facebook.lite"),
        "instagram" to listOf("com.instagram.android"),
        "انستغرام" to listOf("com.instagram.android"),
        "انستجرام" to listOf("com.instagram.android"),
        "whatsapp" to listOf("com.whatsapp"),
        "واتساب" to listOf("com.whatsapp"),
        "youtube" to listOf("com.google.android.youtube"),
        "يوتيوب" to listOf("com.google.android.youtube"),
        "chrome" to listOf("com.android.chrome"),
        "كروم" to listOf("com.android.chrome"),
        "telegram" to listOf("org.telegram.messenger"),
        "تيليجرام" to listOf("org.telegram.messenger"),
        "maps" to listOf("com.google.android.apps.maps"),
        "خرائط" to listOf("com.google.android.apps.maps")
    )

    fun execute(name: String, args: JSONObject): JSONObject {
        return when (name) {
            "open_phone_app" -> openApp(args.optString("app_name"))
            "search_web" -> searchWeb(args.optString("query"))
            "open_device_settings" -> openSettings()
            "set_alarm" -> setAlarm(args)
            "set_timer" -> setTimer(args)
            "open_dialer" -> openDialer(args.optString("phone_number"))
            "navigate_to_place" -> navigateToPlace(args.optString("place"))
            "inspect_visible_screen" -> accessibilityResult(MunyarAccessibilityService.inspect())
            "tap_visible_text" -> accessibilityResult(if (MunyarAccessibilityService.click(args.optString("text"))) "تم النقر على العنصر الظاهر." else null)
            "type_into_focused_field" -> accessibilityResult(if (MunyarAccessibilityService.type(args.optString("text"))) "تم إدخال النص في الحقل المحدد." else null)
            "scroll_visible_screen" -> accessibilityResult(if (MunyarAccessibilityService.scroll(args.optBoolean("forward", true))) "تم تمرير الشاشة." else null)
            else -> result(false, "unsupported_action", "هذا الإجراء غير مدعوم حالياً.")
        }
    }

    private fun openApp(rawName: String): JSONObject {
        val appName = rawName.trim().lowercase()
        if (appName.isBlank() || appName.length > 60) {
            return result(false, "invalid_app_name", "لم أفهم اسم التطبيق المطلوب.")
        }
        val packages = appPackages[appName]
            ?: return result(false, "app_not_allowlisted", "لا أستطيع فتح هذا التطبيق بهذه الصيغة حالياً.")
        for (packageName in packages) {
            val launch = runCatching { appContext.packageManager.getLaunchIntentForPackage(packageName) }.getOrNull()
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return try {
                    appContext.startActivity(launch)
                    result(true, "launched", "تم فتح التطبيق.")
                } catch (_: Exception) {
                    result(false, "launch_failed", "تعذر فتح التطبيق على هذا الهاتف.")
                }
            }
        }
        return result(false, "app_not_installed", "التطبيق غير مثبت أو لا يتيح فتحه مباشرة.")
    }

    private fun searchWeb(rawQuery: String): JSONObject {
        val query = rawQuery.trim()
        if (query.length !in 2..240) return result(false, "invalid_query", "عبارة البحث فارغة أو طويلة.")
        val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            appContext.startActivity(intent)
            result(true, "search_opened", "تم فتح نتائج البحث.")
        } catch (_: Exception) {
            result(false, "browser_unavailable", "لم أجد متصفحاً متاحاً لفتح البحث.")
        }
    }

    private fun openSettings(): JSONObject {
        return try {
            appContext.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            result(true, "settings_opened", "تم فتح إعدادات الهاتف.")
        } catch (_: Exception) {
            result(false, "settings_unavailable", "تعذر فتح إعدادات الهاتف.")
        }
    }

    private fun setAlarm(args: JSONObject): JSONObject {
        val hour = args.optInt("hour", -1)
        val minute = args.optInt("minute", -1)
        if (hour !in 0..23 || minute !in 0..59) {
            return result(false, "invalid_alarm_time", "وقت المنبه غير صالح.")
        }
        val label = args.optString("label").trim().take(80)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (label.isNotBlank()) intent.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        return launchIntent(intent, "alarm_opened", "أرسلت طلب ضبط المنبه إلى تطبيق الساعة؛ تحقق من ظهوره هناك.")
    }

    private fun setTimer(args: JSONObject): JSONObject {
        val seconds = args.optInt("duration_seconds", -1)
        if (seconds !in 1..86_400) {
            return result(false, "invalid_timer_duration", "مدة المؤقت يجب أن تكون بين ثانية و24 ساعة.")
        }
        val label = args.optString("label").trim().take(80)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (label.isNotBlank()) intent.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        return launchIntent(intent, "timer_opened", "أرسلت طلب تشغيل المؤقت إلى تطبيق الساعة.")
    }

    private fun openDialer(rawNumber: String): JSONObject {
        val number = rawNumber.trim().replace(Regex("[^+0-9]"), "")
        if (number.length !in 3..20) return result(false, "invalid_phone_number", "رقم الهاتف غير صالح.")
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntent(intent, "dialer_opened", "فتحت لوحة الاتصال بالرقم؛ لم أبدأ المكالمة.")
    }

    private fun navigateToPlace(rawPlace: String): JSONObject {
        val place = rawPlace.trim()
        if (place.length !in 2..160) return result(false, "invalid_destination", "اسم الوجهة غير صالح.")
        val encoded = URLEncoder.encode(place, StandardCharsets.UTF_8.name())
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return launchIntent(intent, "navigation_opened", "فتحت الخرائط للوجهة المطلوبة.")
    }

    private fun launchIntent(intent: Intent, code: String, message: String): JSONObject {
        return try {
            appContext.startActivity(intent)
            result(true, code, message)
        } catch (_: Exception) {
            result(false, "activity_unavailable", "لا يوجد تطبيق مناسب لتنفيذ هذا الإجراء على الهاتف.")
        }
    }

    private fun accessibilityResult(message: String?): JSONObject = if (message != null) result(true, "accessibility_action_complete", message) else result(false, "accessibility_unavailable", "خدمة التحكم غير مفعّلة أو أن الشاشة غير مدعومة أو أن العنصر غير ظاهر.")

    private fun result(ok: Boolean, code: String, message: String) = JSONObject()
        .put("ok", ok)
        .put("code", code)
        .put("message", message)
}

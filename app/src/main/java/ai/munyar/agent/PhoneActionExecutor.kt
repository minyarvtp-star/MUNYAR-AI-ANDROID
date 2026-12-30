package ai.munyar.agent

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import org.json.JSONObject

/**
 * Executes a deliberately small, auditable set of phone actions.
 * It never clicks arbitrary UI, reads screen contents, sends messages, or changes account data.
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

    private fun result(ok: Boolean, code: String, message: String) = JSONObject()
        .put("ok", ok)
        .put("code", code)
        .put("message", message)
}

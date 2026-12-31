package ai.munyar.agent

import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject

/** On-demand notification reader. No notification content is persisted to disk. */
class MunyarNotificationListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun snapshot(): String {
        val rows = runCatching { activeNotifications?.toList().orEmpty() }.getOrDefault(emptyList())
        val out = JSONArray()
        rows.sortedByDescending { it.postTime }.take(20).forEach { item ->
            val extras = item.notification?.extras ?: return@forEach
            val title = extras.getCharSequence("android.title")?.toString().orEmpty().take(120)
            val body = extras.getCharSequence("android.bigText")?.toString()
                ?: extras.getCharSequence("android.text")?.toString().orEmpty()
            val safeBody = redactSecrets(body).take(500)
            if (title.isBlank() && safeBody.isBlank()) return@forEach
            out.put(JSONObject()
                .put("app", item.packageName.take(100))
                .put("title", redactSecrets(title).take(120))
                .put("text", safeBody)
                .put("time", item.postTime))
        }
        return out.toString().take(10000)
    }

    private fun redactSecrets(value: String): String {
        val text = value.replace(Regex("\\b\\d{4,8}\\b"), "[رمز محجوب]")
        return if (Regex("(?i)(otp|verification code|رمز التحقق|كلمة المرور|password)").containsMatchIn(text))
            "[محتوى إشعار حساس محجوب]" else text
    }

    companion object {
        @Volatile private var instance: MunyarNotificationListenerService? = null

        fun hasAccess(context: android.content.Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
            val expected = ComponentName(context, MunyarNotificationListenerService::class.java).flattenToString()
            return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
        }

        fun read(context: android.content.Context): String? {
            if (!hasAccess(context)) return null
            return runCatching { instance?.snapshot() }.getOrNull()
        }

        fun settingsIntent(): Intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

package ai.munyar.agent

import android.content.Context
import android.graphics.Rect
import org.json.JSONArray
import org.json.JSONObject

/**
 * Ephemeral spatial index for the active screen. It stores safe labels and normalized
 * geometry only. Password contents and editable field values are never included.
 */
object ScreenMapStore {
    private const val PREFS = "munyar_screen_map_v1"
    private const val KEY_MAP = "latest_map"
    private const val PROFILE_PREFIX = "screen_profile_"
    private const val MAX_ELEMENTS = 260

    @Synchronized
    fun save(context: Context, packageName: String, width: Int, height: Int,
             accessibility: JSONArray, visual: JSONArray = JSONArray(), screenClass: String = "") {
        if (packageName.isBlank() || width <= 0 || height <= 0) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val latest = runCatching { JSONObject(prefs.getString(KEY_MAP, "{}") ?: "{}") }.getOrNull()
        val safeAccessibility = trimArray(accessibility)
        val safeVisual = trimArray(visual)
        val fingerprint = (packageName + "|" + screenClass + "|" + width + "x" + height + "|" +
            safeAccessibility.toString()).hashCode().toUInt().toString(16)
        val unchanged = latest != null &&
            latest.optString("package") == packageName &&
            latest.optString("screen_class") == screenClass &&
            latest.optInt("width") == width && latest.optInt("height") == height &&
            latest.optString("fingerprint") == fingerprint
        if (unchanged) {
            latest!!.put("updated_at", System.currentTimeMillis())
            prefs.edit().putString(KEY_MAP, latest.toString()).apply()
            return
        }
        val revision = (latest?.optLong("revision", 0L) ?: 0L) + 1L
        val root = JSONObject()
            .put("package", packageName)
            .put("width", width)
            .put("height", height)
            .put("screen_class", screenClass.take(180))
            .put("updated_at", System.currentTimeMillis())
            .put("revision", revision)
            .put("fingerprint", fingerprint)
            .put("accessibility", safeAccessibility)
            .put("visual", safeVisual)
        val profileId = (packageName + "|" + screenClass + "|" + width + "x" + height).hashCode().toUInt().toString(16)
        prefs.edit()
            .putString(KEY_MAP, root.toString())
            .putString(PROFILE_PREFIX + profileId, root.toString())
            .apply()
    }

    @Synchronized
    fun updateVisual(context: Context, visual: JSONArray) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = runCatching { JSONObject(prefs.getString(KEY_MAP, "{}") ?: "{}") }.getOrNull() ?: JSONObject()
        if (current.optString("package").isBlank()) return
        current.put("visual", trimArray(visual))
            .put("updated_at", System.currentTimeMillis())
        val packageName = current.optString("package")
        val screenClass = current.optString("screen_class")
        val width = current.optInt("width")
        val height = current.optInt("height")
        val profileId = (packageName + "|" + screenClass + "|" + width + "x" + height).hashCode().toUInt().toString(16)
        prefs.edit()
            .putString(KEY_MAP, current.toString())
            .putString(PROFILE_PREFIX + profileId, current.toString())
            .apply()
    }

    fun read(context: Context): String {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_MAP, null) ?: return ""
        val map = runCatching { JSONObject(raw) }.getOrNull() ?: return ""
        val age = System.currentTimeMillis() - map.optLong("updated_at", 0L)
        if (age !in 0..300_000L) return ""
        return map.toString().take(28_000)
    }

    fun readProfile(context: Context, packageName: String, screenClass: String, width: Int, height: Int): String {
        val id = (packageName + "|" + screenClass + "|" + width + "x" + height).hashCode().toUInt().toString(16)
        return context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(PROFILE_PREFIX + id, "") ?: ""
    }

    fun clear(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_MAP).apply()
    }

    private fun trimArray(source: JSONArray): JSONArray {
        val result = JSONArray()
        for (i in 0 until minOf(source.length(), MAX_ELEMENTS)) {
            val item = source.optJSONObject(i) ?: continue
            result.put(item)
        }
        return result
    }

    fun element(label: String, role: String, id: String, bounds: Rect,
                screenWidth: Int, screenHeight: Int, clickable: Boolean,
                editable: Boolean, enabled: Boolean = true, focused: Boolean = false,
                selected: Boolean = false, scrollable: Boolean = false,
                className: String = ""): JSONObject {
        val safeLabel = if (label.length > 180) label.take(180) else label
        return JSONObject()
            .put("element_id", (id + "|" + role + "|" + safeLabel + "|" + bounds.toShortString()).hashCode().toUInt().toString(16))
            .put("label", safeLabel)
            .put("role", role)
            .put("view_id", id)
            .put("class_name", className.take(160))
            .put("x", bounds.left.toFloat() / screenWidth.coerceAtLeast(1))
            .put("y", bounds.top.toFloat() / screenHeight.coerceAtLeast(1))
            .put("width", bounds.width().toFloat() / screenWidth.coerceAtLeast(1))
            .put("height", bounds.height().toFloat() / screenHeight.coerceAtLeast(1))
            .put("clickable", clickable)
            .put("editable", editable)
            .put("enabled", enabled)
            .put("focused", focused)
            .put("selected", selected)
            .put("scrollable", scrollable)
    }
}

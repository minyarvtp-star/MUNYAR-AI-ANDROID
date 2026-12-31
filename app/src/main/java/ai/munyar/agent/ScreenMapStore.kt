package ai.munyar.agent

import android.content.Context
import android.graphics.Rect
import org.json.JSONArray
import org.json.JSONObject

/**
 * On-device spatial index for the active screen. Stores labels and normalized bounds,
 * never password/OTP contents. Coordinates are hints only and must be revalidated
 * against the current accessibility tree before a gesture is dispatched.
 */
object ScreenMapStore {
    private const val PREFS = "munyar_screen_map_v1"
    private const val KEY_MAP = "latest_map"
    private const val MAX_ELEMENTS = 260

    @Synchronized
    fun save(context: Context, packageName: String, width: Int, height: Int,
             accessibility: JSONArray, visual: JSONArray = JSONArray()) {
        if (packageName.isBlank() || width <= 0 || height <= 0) return
        val root = JSONObject()
            .put("package", packageName)
            .put("width", width)
            .put("height", height)
            .put("updated_at", System.currentTimeMillis())
            .put("accessibility", trimArray(accessibility))
            .put("visual", trimArray(visual))
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_MAP, root.toString()).apply()
    }

    @Synchronized
    fun updateVisual(context: Context, visual: JSONArray) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val current = runCatching { JSONObject(prefs.getString(KEY_MAP, "{}") ?: "{}") }.getOrNull() ?: JSONObject()
        if (current.optString("package").isBlank()) return
        current.put("visual", trimArray(visual))
            .put("updated_at", System.currentTimeMillis())
        prefs.edit().putString(KEY_MAP, current.toString()).apply()
    }

    fun read(context: Context): String {
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_MAP, null) ?: return ""
        val map = runCatching { JSONObject(raw) }.getOrNull() ?: return ""
        val age = System.currentTimeMillis() - map.optLong("updated_at", 0L)
        if (age !in 0..300_000L) return ""
        return map.toString().take(28_000)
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
                editable: Boolean): JSONObject {
        val safeLabel = if (label.length > 180) label.take(180) else label
        return JSONObject()
            .put("label", safeLabel)
            .put("role", role)
            .put("view_id", id)
            .put("x", bounds.left.toFloat() / screenWidth.coerceAtLeast(1))
            .put("y", bounds.top.toFloat() / screenHeight.coerceAtLeast(1))
            .put("width", bounds.width().toFloat() / screenWidth.coerceAtLeast(1))
            .put("height", bounds.height().toFloat() / screenHeight.coerceAtLeast(1))
            .put("clickable", clickable)
            .put("editable", editable)
    }
}

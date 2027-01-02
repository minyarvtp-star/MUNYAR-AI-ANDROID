package ai.munyar.agent

import org.json.JSONObject

/**
 * Provider-neutral validation for phone actions.
 *
 * This runs locally before an action reaches Android. It never invents missing
 * arguments and never executes an action. Callers must ask the user for the
 * returned details, then build and validate a new action request.
 */
data class ActionInputValidation(
    val ready: Boolean,
    val questions: List<String> = emptyList(),
    val unsupported: Boolean = false
)

object ActionInputValidator {
    fun validate(name: String, args: JSONObject): ActionInputValidation {
        val missing = when (name) {
            "open_phone_app" -> requiredText(args, "app_name", "أي تطبيق تريد فتحه؟")
            "search_web" -> requiredText(args, "query", "ما العبارة التي تريد البحث عنها؟")
            "set_alarm" -> buildList {
                if (!args.has("hour") || args.isNull("hour") || args.optInt("hour", -1) !in 0..23) add("لأي ساعة تريد ضبط المنبه؟")
                if (!args.has("minute") || args.isNull("minute") || args.optInt("minute", -1) !in 0..59) add("ما الدقائق المطلوبة للمنبه؟")
            }
            "set_timer" -> if (args.optInt("duration_seconds", -1) !in 1..86400)
                listOf("كم مدة المؤقت؟ اذكرها بالثواني أو بصيغة واضحة.") else emptyList()
            "open_dialer" -> requiredText(args, "phone_number", "ما رقم الهاتف الذي تريد فتحه في لوحة الاتصال؟")
            "navigate_to_place" -> requiredText(args, "place", "إلى أي مكان تريد فتح الاتجاهات؟")
            "tap_visible_text" -> requiredText(args, "text", "ما النص الظاهر الذي تريد الضغط عليه؟")
            "tap_accessibility_id" -> requiredText(args, "view_id", "ما معرّف العنصر الذي تريد تحديده؟")
            "type_into_focused_field" -> requiredText(args, "text", "ما النص الذي تريد إدخاله؟")
            "tap_screen" -> if (validCoordinate(args, "x") && validCoordinate(args, "y")) emptyList()
                else listOf("أحتاج إحداثيي العنصر الظاهر على الشاشة قبل الضغط.")
            "long_press_screen" -> buildList {
                if (!validCoordinate(args, "x") || !validCoordinate(args, "y")) add("أحتاج إحداثيي العنصر الظاهر على الشاشة قبل الضغط المطوّل.")
                if (!validDuration(args)) add("مدة الضغط المطوّل يجب أن تكون بين 100 و10000 مللي ثانية.")
            }
            "swipe_screen" -> buildList {
                if (!listOf("start_x", "start_y", "end_x", "end_y").all { validCoordinate(args, it) }) add("حدد نقطة بداية السحب ونقطة نهايته على الشاشة.")
                if (!validDuration(args)) add("مدة السحب يجب أن تكون بين 100 و10000 مللي ثانية.")
            }
            "inspect_visible_screen", "open_device_settings", "press_back", "go_home", "scroll_visible_screen" -> emptyList()
            else -> return ActionInputValidation(false, listOf("هذا الإجراء غير مدعوم حالياً."), unsupported = true)
        }
        return ActionInputValidation(missing.isEmpty(), missing)
    }

    private fun requiredText(args: JSONObject, key: String, question: String): List<String> {
        val value = args.optString(key, "").trim()
        return if (value.isNotEmpty() && value.length <= 500) emptyList() else listOf(question)
    }

    private fun validDuration(args: JSONObject): Boolean {
        if (!args.has("duration_ms") || args.isNull("duration_ms")) return true
        return args.optLong("duration_ms", -1L) in 100L..10_000L
    }

    private fun validCoordinate(args: JSONObject, key: String): Boolean {
        if (!args.has(key) || args.isNull(key)) return false
        val value = args.optDouble(key, Double.NaN)
        return value.isFinite() && value >= 0.0
    }
}

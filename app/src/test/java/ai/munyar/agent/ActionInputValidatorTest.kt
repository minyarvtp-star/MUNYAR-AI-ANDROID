package ai.munyar.agent

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ActionInputValidatorTest {
    @Test fun asksForMissingAppName() {
        val result = ActionInputValidator.validate("open_phone_app", JSONObject())
        assertFalse(result.ready)
        assertEquals("أي تطبيق تريد فتحه؟", result.questions.single())
    }

    @Test fun acceptsCompleteAlarmAndTimer() {
        assertTrue(ActionInputValidator.validate("set_alarm", JSONObject().put("hour", 7).put("minute", 30)).ready)
        assertTrue(ActionInputValidator.validate("set_timer", JSONObject().put("duration_seconds", 90)).ready)
    }

    @Test fun rejectsInvalidAlarmAndTimerValues() {
        assertFalse(ActionInputValidator.validate("set_alarm", JSONObject().put("hour", 25).put("minute", 0)).ready)
        assertFalse(ActionInputValidator.validate("set_timer", JSONObject().put("duration_seconds", 0)).ready)
    }

    @Test fun neverTreatsUnknownActionAsReady() {
        val result = ActionInputValidator.validate("send_money", JSONObject())
        assertFalse(result.ready)
        assertTrue(result.unsupported)
    }

    @Test fun acceptsActionsWithoutArguments() {
        assertTrue(ActionInputValidator.validate("go_home", JSONObject()).ready)
        assertTrue(ActionInputValidator.validate("inspect_visible_screen", JSONObject()).ready)
    }

    @Test fun rejectsBlankAndOversizedText() {
        assertFalse(ActionInputValidator.validate("search_web", JSONObject().put("query", "  ")).ready)
        assertFalse(ActionInputValidator.validate("type_into_focused_field", JSONObject().put("text", "x".repeat(501))).ready)
    }

    @Test fun rejectsOutOfRangeGestureDurations() {
        assertFalse(ActionInputValidator.validate(
            "long_press_screen",
            JSONObject().put("x", 10).put("y", 20).put("duration_ms", 50)
        ).ready)
        assertFalse(ActionInputValidator.validate(
            "swipe_screen",
            JSONObject().put("start_x", 1).put("start_y", 2).put("end_x", 3).put("end_y", 4).put("duration_ms", 20_000)
        ).ready)
    }
}

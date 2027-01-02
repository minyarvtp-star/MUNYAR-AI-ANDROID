package ai.munyar.agent

import org.junit.Assert.*
import org.junit.Test

class PhoneActionRiskPolicyTest {
    @Test fun screenMutationsRequireExplicitConfirmation() {
        listOf(
            "tap_visible_text", "tap_accessibility_id", "type_into_focused_field",
            "tap_screen", "long_press_screen", "swipe_screen"
        ).forEach { assertTrue("$it must require confirmation", PhoneActionRiskPolicy.requiresConfirmation(it)) }
    }

    @Test fun passiveAndReversibleActionsCanRemainLowRisk() {
        listOf(
            "open_phone_app", "search_web", "open_device_settings", "set_alarm",
            "set_timer", "open_dialer", "navigate_to_place", "inspect_visible_screen",
            "scroll_visible_screen", "press_back", "go_home"
        ).forEach { assertFalse("$it should not require an extra confirmation", PhoneActionRiskPolicy.requiresConfirmation(it)) }
    }

    @Test fun unknownActionsAreNeverAutoExecuted() {
        assertFalse(PhoneActionRiskPolicy.autoExecuteActions.contains("delete_account"))
        assertFalse(PhoneActionRiskPolicy.autoExecuteActions.contains("send_message"))
    }
}

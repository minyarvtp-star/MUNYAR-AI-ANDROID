package ai.munyar.agent

/**
 * Conservative local policy for deciding which phone actions may run directly.
 * UI mutations and text entry always require an explicit user-approved plan.
 */
object PhoneActionRiskPolicy {
    val autoExecuteActions: Set<String> = setOf(
        "open_phone_app",
        "search_web",
        "open_device_settings",
        "set_alarm",
        "set_timer",
        "open_dialer",
        "navigate_to_place",
        "inspect_visible_screen",
        "scroll_visible_screen",
        "press_back",
        "go_home"
    )

    fun requiresConfirmation(actionName: String): Boolean =
        actionName in CONFIRMATION_REQUIRED_ACTIONS

    private val CONFIRMATION_REQUIRED_ACTIONS = setOf(
        "tap_visible_text",
        "tap_accessibility_id",
        "type_into_focused_field",
        "tap_screen",
        "long_press_screen",
        "swipe_screen"
    )
}

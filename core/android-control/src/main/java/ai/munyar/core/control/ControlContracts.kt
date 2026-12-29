package ai.munyar.core.control

/**
 * Actions are intentionally abstract until explicit Android permissions and
 * foreground-session lifecycle are implemented and tested.
 */
sealed interface DeviceAction {
    data class LaunchApp(val packageName: String) : DeviceAction
    data class Tap(val x: Int, val y: Int) : DeviceAction
    data class TypeText(val text: String) : DeviceAction
    data class Scroll(val direction: Direction) : DeviceAction
}

enum class Direction { UP, DOWN, LEFT, RIGHT }

data class UserAuthorization(
    val accessibilityEnabled: Boolean,
    val screenCaptureGrantedForCurrentSession: Boolean
)

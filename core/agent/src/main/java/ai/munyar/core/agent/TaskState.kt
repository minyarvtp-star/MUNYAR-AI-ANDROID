package ai.munyar.core.agent

enum class TaskState {
    QUEUED, PLANNING, RUNNING, WAITING_FOR_USER, VERIFYING, COMPLETED, FAILED, CANCELLED
}

data class AgentTask(
    val id: String,
    val instruction: String,
    val state: TaskState = TaskState.QUEUED,
    val completedSteps: Int = 0,
    val totalSteps: Int = 0,
    val failureReason: String? = null
) {
    init {
        require(id.isNotBlank()) { "Task id must not be blank." }
        require(instruction.isNotBlank()) { "Task instruction must not be blank." }
        require(completedSteps >= 0 && totalSteps >= 0)
        require(completedSteps <= totalSteps || totalSteps == 0)
        require(state != TaskState.FAILED || !failureReason.isNullOrBlank()) {
            "Failed tasks must include a reason."
        }
        require(state == TaskState.FAILED || failureReason == null) {
            "Only failed tasks may include a failure reason."
        }
    }

    fun transitionTo(next: TaskState, reason: String? = null): AgentTask {
        val allowed = when (state) {
            TaskState.QUEUED -> setOf(TaskState.PLANNING, TaskState.CANCELLED)
            TaskState.PLANNING -> setOf(TaskState.RUNNING, TaskState.WAITING_FOR_USER, TaskState.FAILED, TaskState.CANCELLED)
            TaskState.RUNNING -> setOf(TaskState.WAITING_FOR_USER, TaskState.VERIFYING, TaskState.FAILED, TaskState.CANCELLED)
            TaskState.WAITING_FOR_USER -> setOf(TaskState.RUNNING, TaskState.FAILED, TaskState.CANCELLED)
            TaskState.VERIFYING -> setOf(TaskState.RUNNING, TaskState.COMPLETED, TaskState.FAILED, TaskState.CANCELLED)
            TaskState.COMPLETED, TaskState.FAILED, TaskState.CANCELLED -> emptySet()
        }
        require(next in allowed) { "Invalid task transition: $state -> $next" }
        if (next == TaskState.FAILED) require(!reason.isNullOrBlank()) { "Failure reason is required." }
        return copy(state = next, failureReason = if (next == TaskState.FAILED) reason!!.trim() else null)
    }

    fun updateProgress(completed: Int, total: Int): AgentTask {
        require(state == TaskState.RUNNING || state == TaskState.VERIFYING) {
            "Progress can only change while a task is running or verifying."
        }
        require(total >= 0 && completed >= 0 && completed <= total)
        return copy(completedSteps = completed, totalSteps = total)
    }
}

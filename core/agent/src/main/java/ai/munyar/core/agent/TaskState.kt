package ai.munyar.core.agent

enum class TaskState { QUEUED, PLANNING, RUNNING, WAITING_FOR_USER, VERIFYING, COMPLETED, FAILED, CANCELLED }

data class AgentTask(
    val id: String,
    val instruction: String,
    val state: TaskState = TaskState.QUEUED,
    val completedSteps: Int = 0,
    val totalSteps: Int = 0
) {
    init {
        require(id.isNotBlank())
        require(instruction.isNotBlank())
        require(completedSteps >= 0)
        require(totalSteps >= 0)
        require(completedSteps <= totalSteps || totalSteps == 0)
    }
}

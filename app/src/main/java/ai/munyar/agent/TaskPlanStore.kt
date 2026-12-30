package ai.munyar.agent

import java.util.UUID

enum class PlanStepState { PENDING, RUNNING, WAITING_FOR_CONFIRMATION, DONE, FAILED, CANCELLED }

data class PlanStep(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val actionName: String,
    val requiresConfirmation: Boolean = false,
    val state: PlanStepState = PlanStepState.PENDING,
    val result: String? = null
)

data class TaskPlan(
    val id: String = UUID.randomUUID().toString(),
    val goal: String,
    val steps: List<PlanStep>,
    val cancelled: Boolean = false
) {
    val completedCount: Int get() = steps.count { it.state == PlanStepState.DONE }
    val progress: Float get() = if (steps.isEmpty()) 0f else completedCount.toFloat() / steps.size
}

/** Deterministic local task-plan state; no model-generated plan is executed without tool validation. */
class TaskPlanStore {
    private var current: TaskPlan? = null
    @Synchronized fun create(goal: String, steps: List<PlanStep>): TaskPlan {
        require(goal.isNotBlank() && goal.length <= 500)
        require(steps.isNotEmpty() && steps.size <= 12)
        return TaskPlan(goal = goal, steps = steps).also { current = it }
    }
    @Synchronized fun update(stepId: String, state: PlanStepState, result: String? = null): TaskPlan? {
        val plan = current ?: return null
        if (plan.cancelled) return plan
        val updated = plan.steps.map { if (it.id == stepId) it.copy(state = state, result = result?.take(240)) else it }
        return plan.copy(steps = updated).also { current = it }
    }
    @Synchronized fun cancel(): TaskPlan? {
        val plan = current ?: return null
        return plan.copy(cancelled = true, steps = plan.steps.map {
            if (it.state == PlanStepState.PENDING || it.state == PlanStepState.RUNNING) it.copy(state = PlanStepState.CANCELLED) else it
        }).also { current = it }
    }
    @Synchronized fun snapshot(): TaskPlan? = current
}

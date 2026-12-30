package ai.munyar.agent

import org.junit.Assert.*
import org.junit.Test

class TaskPlanStoreTest {
    @Test fun createsPlanAndTracksProgress() {
        val store = TaskPlanStore()
        val plan = store.create("Open Instagram then search", listOf(
            PlanStep(title = "Open Instagram", actionName = "open_phone_app"),
            PlanStep(title = "Search the web", actionName = "search_web")
        ))
        assertEquals(0f, plan.progress)
        val updated = store.update(plan.steps.first().id, PlanStepState.DONE, "launched")!!
        assertEquals(0.5f, updated.progress)
        assertEquals("launched", updated.steps.first().result)
    }

    @Test fun cancellationPreventsFurtherProgress() {
        val store = TaskPlanStore()
        val plan = store.create("Two steps", listOf(
            PlanStep(title = "One", actionName = "open_phone_app"),
            PlanStep(title = "Two", actionName = "search_web")
        ))
        val cancelled = store.cancel()!!
        assertTrue(cancelled.cancelled)
        assertTrue(cancelled.steps.all { it.state == PlanStepState.CANCELLED })
        assertEquals(cancelled, store.update(plan.steps.first().id, PlanStepState.DONE))
    }

    @Test fun rejectsOversizedPlans() {
        val store = TaskPlanStore()
        try {
            store.create("Too many", (1..13).map { PlanStep(title = "Step $it", actionName = "noop") })
            fail("Expected plan size validation")
        } catch (_: IllegalArgumentException) { }
    }
}

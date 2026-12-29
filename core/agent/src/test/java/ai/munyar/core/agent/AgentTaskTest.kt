package ai.munyar.core.agent

import org.junit.Assert.*
import org.junit.Test

class AgentTaskTest {
    @Test fun newTaskStartsQueued() {
        val task = AgentTask("t-1", "Open settings")
        assertEquals(TaskState.QUEUED, task.state)
    }

    @Test fun rejectsBlankInstruction() {
        try {
            AgentTask("t-2", " ")
            fail("Expected blank instruction to be rejected")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun rejectsProgressBeyondTotal() {
        try {
            AgentTask("t-3", "Open app", completedSteps = 3, totalSteps = 2)
            fail("Expected invalid progress to be rejected")
        } catch (_: IllegalArgumentException) { }
    }
}

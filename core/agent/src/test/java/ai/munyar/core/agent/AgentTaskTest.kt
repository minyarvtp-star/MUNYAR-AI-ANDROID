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

    @Test fun followsAuthorizedLifecycle() {
        val completed = AgentTask("t-4", "Open settings")
            .transitionTo(TaskState.PLANNING)
            .transitionTo(TaskState.RUNNING)
            .updateProgress(1, 2)
            .transitionTo(TaskState.VERIFYING)
            .transitionTo(TaskState.COMPLETED)
        assertEquals(TaskState.COMPLETED, completed.state)
        assertEquals(1, completed.completedSteps)
    }

    @Test fun failedTaskRequiresReasonAndIsTerminal() {
        val failed = AgentTask("t-5", "Open app")
            .transitionTo(TaskState.PLANNING)
            .transitionTo(TaskState.FAILED, "Permission denied")
        assertEquals("Permission denied", failed.failureReason)
        try {
            failed.transitionTo(TaskState.RUNNING)
            fail("Terminal task must not transition")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun userApprovalCanResumeWaitingTask() {
        val resumed = AgentTask("t-6", "Send message")
            .transitionTo(TaskState.PLANNING)
            .transitionTo(TaskState.WAITING_FOR_USER)
            .transitionTo(TaskState.RUNNING)
        assertEquals(TaskState.RUNNING, resumed.state)
    }
}

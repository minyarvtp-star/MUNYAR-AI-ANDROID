package ai.munyar.core.ai

import org.junit.Assert.*
import org.junit.Test

class ModelRouterTest {
    @Test fun selectsHealthyCandidateWithRequiredVisionCapability() {
        val router = ModelRouter()
        val candidates = listOf(
            ModelCandidate("fast", "text-only", setOf(Capability.TEXT), 100, true),
            ModelCandidate("vision", "vision-model", setOf(Capability.TEXT, Capability.VISION), 12, true),
            ModelCandidate("offline", "vision-offline", setOf(Capability.VISION), 99, false)
        )
        assertEquals("vision", router.choose(ModelRequest(setOf(Capability.VISION)), candidates)?.provider)
    }

    @Test fun returnsNullWhenNoQuotaOrCapability() {
        val router = ModelRouter()
        val candidates = listOf(
            ModelCandidate("a", "m", setOf(Capability.TEXT), 0, true)
        )
        assertNull(router.choose(ModelRequest(setOf(Capability.TEXT)), candidates))
    }
}

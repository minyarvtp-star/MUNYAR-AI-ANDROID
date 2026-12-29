package ai.munyar.core.ai

enum class Capability { TEXT, VISION, TOOL_CALLING, AUDIO }

data class ModelCandidate(
    val provider: String,
    val model: String,
    val capabilities: Set<Capability>,
    val remainingRequests: Int?,
    val healthy: Boolean,
    val userEnabled: Boolean = true
)

data class ModelRequest(
    val required: Set<Capability>,
    val preferLowQuotaUsage: Boolean = true
)

class ModelRouter {
    fun choose(request: ModelRequest, candidates: List<ModelCandidate>): ModelCandidate? =
        candidates.asSequence()
            .filter { it.healthy && it.userEnabled }
            .filter { it.capabilities.containsAll(request.required) }
            .filter { it.remainingRequests == null || it.remainingRequests > 0 }
            .sortedWith(
                compareBy<ModelCandidate> { if (it.remainingRequests == null) 1 else 0 }
                    .thenByDescending { it.remainingRequests ?: Int.MAX_VALUE }
                    .thenBy { it.provider }
            )
            .firstOrNull()
}

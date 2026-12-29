package ai.munyar.core.ai

/** Minimal text-generation contract. The caller owns and clears the supplied key. */
interface AiProvider {
    val id: String
    fun generate(prompt: String, apiKey: CharArray): String
}

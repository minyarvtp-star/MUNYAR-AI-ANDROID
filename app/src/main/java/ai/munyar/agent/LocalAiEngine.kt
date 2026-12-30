package ai.munyar.agent

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.flow.collect

/**
 * In-process on-device inference. This class never sends prompts over the network.
 */
class LocalAiEngine {
    private var engine: Engine? = null
    private var conversation: Conversation? = null

    suspend fun initialize(modelPath: String) {
        close()
        val createdEngine = Engine(
            EngineConfig(
                modelPath = modelPath,
                backend = Backend.CPU()
            )
        )
        try {
            createdEngine.initialize()
            val createdConversation = createdEngine.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(
                        "أنت MUNYAR AI، مساعد ذكي مفيد ودقيق. أجب باللغة التي يستخدمها المستخدم، وكن واضحاً ومنظماً."
                    )
                )
            )
            engine = createdEngine
            conversation = createdConversation
        } catch (error: Throwable) {
            createdEngine.close()
            throw error
        }
    }

    suspend fun respond(prompt: String, onPartial: (String) -> Unit = {}): String {
        val activeConversation = checkNotNull(conversation) { "لم يتم تحميل نموذج الذكاء الاصطناعي بعد." }
        val answer = StringBuilder()
        activeConversation.sendMessageAsync(prompt).collect { chunk ->
            val text = chunk.toString()
            answer.append(text)
            onPartial(answer.toString())
        }
        return answer.toString().trim().ifBlank {
            throw IllegalStateException("لم ينتج النموذج إجابة. حاول صياغة السؤال بطريقة أخرى.")
        }
    }

    fun close() {
        runCatching { conversation?.close() }
        conversation = null
        runCatching { engine?.close() }
        engine = null
    }
}

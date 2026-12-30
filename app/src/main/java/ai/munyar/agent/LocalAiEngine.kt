package ai.munyar.agent

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.flow.collect

/** In-process on-device inference. Prompts are never sent over the network. */
class LocalAiEngine {
    private var engine: Engine? = null
    private var conversation: Conversation? = null

    private fun conversationConfig() = ConversationConfig(
        systemInstruction = Contents.of(
            "أنت MUNYAR AI، مساعد ذكي مفيد ودقيق. أجب باللغة التي يستخدمها المستخدم، وكن واضحاً ومنظماً."
        )
    )

    suspend fun initialize(modelPath: String) {
        close()
        val createdEngine = Engine(EngineConfig(modelPath = modelPath, backend = Backend.CPU()))
        try {
            createdEngine.initialize()
            val createdConversation = createdEngine.createConversation(conversationConfig())
            engine = createdEngine
            conversation = createdConversation
        } catch (error: Throwable) {
            runCatching { if (createdEngine.isInitialized()) createdEngine.close() }
            throw error
        }
    }

    fun resetConversation() {
        val activeEngine = checkNotNull(engine) { "لم يتم تحميل النموذج بعد." }
        val nextConversation = activeEngine.createConversation(conversationConfig())
        conversation?.close()
        conversation = nextConversation
    }

    suspend fun respond(prompt: String, onPartial: (String) -> Unit = {}): String {
        val activeConversation = checkNotNull(conversation) { "لم يتم تحميل نموذج الذكاء الاصطناعي بعد." }
        val answer = StringBuilder()
        activeConversation.sendMessageStream(prompt).collect { message ->
            // LiteRT-LM Message exposes its generated content through toString();
            // the stream's terminal message may contain no content.
            val chunk = message.toString()
            if (chunk.isNotEmpty()) {
                answer.append(chunk)
                onPartial(answer.toString())
            }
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

package ai.munyar.agent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatMessage(
    val id: Long,
    val text: String,
    val fromAssistant: Boolean
)

data class MunyarAiUiState(
    val draft: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val status: String = "مساعدك الذكي جاهز. اكتب طلبك للبدء.",
    val isSending: Boolean = false
)

class MunyarAiViewModel : ViewModel() {
    private val gateway = GatewayClient(BuildConfig.MUNYAR_API_BASE_URL)
    private val mutableState = MutableStateFlow(MunyarAiUiState())
    val uiState: StateFlow<MunyarAiUiState> = mutableState.asStateFlow()

    fun updateDraft(value: String) {
        mutableState.update { it.copy(draft = value) }
    }

    fun newChat() {
        if (mutableState.value.isSending) return
        mutableState.value = MunyarAiUiState(status = "بدأت محادثة جديدة.")
    }

    fun sendMessage() {
        val current = mutableState.value
        val prompt = current.draft.trim()
        if (prompt.isBlank() || current.isSending) return

        val recentMessages = current.messages.takeLast(29).let { recent ->
            if (recent.firstOrNull()?.fromAssistant == true) recent.drop(1) else recent
        }
        val conversation = recentMessages.map {
            GatewayTurn(if (it.fromAssistant) "assistant" else "user", it.text)
        } + GatewayTurn("user", prompt)
        val userMessage = ChatMessage(System.nanoTime(), prompt, false)
        mutableState.update {
            it.copy(
                draft = "",
                messages = it.messages + userMessage,
                status = "جارٍ إرسال المحادثة إلى Gemini 4 Hydrogen...",
                isSending = true
            )
        }

        viewModelScope.launch {
            try {
                val reply = withContext(Dispatchers.IO) { gateway.sendConversation(conversation) }
                mutableState.update {
                    it.copy(
                        messages = it.messages + ChatMessage(System.nanoTime(), reply, true),
                        status = "اكتملت الاستجابة من Gemini.",
                        isSending = false
                    )
                }
            } catch (error: Exception) {
                mutableState.update {
                    it.copy(
                        status = error.message ?: "تعذر إكمال الطلب. حاول مرة أخرى.",
                        isSending = false
                    )
                }
            }
        }
    }
}

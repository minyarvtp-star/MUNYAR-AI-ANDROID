package ai.munyar.agent

import android.app.Application
import android.app.DownloadManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatMessage(val id: Long, val text: String, val fromAssistant: Boolean)

data class MunyarAiUiState(
    val draft: String = "",
    val messages: List<ChatMessage> = emptyList(),
    val status: String = "ذكاء اصطناعي محلي — لا يحتاج إلى مفتاح API.",
    val isSending: Boolean = false,
    val modelInstalled: Boolean = false,
    val isLoadingModel: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Int = 0,
    val modelStatus: String = "يجب تنزيل النموذج أولاً (حوالي 1.6 جيجابايت)."
)

class MunyarAiViewModel(application: Application) : AndroidViewModel(application) {
    private val modelStore = LocalModelStore(application)
    private var localEngine: LocalAiEngine? = null
    private val mutableState = MutableStateFlow(MunyarAiUiState())
    val uiState: StateFlow<MunyarAiUiState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            val path = withContext(Dispatchers.IO) { modelStore.modelPath() }
            if (path != null) {
                loadModel(path)
            } else {
                val savedId = modelStore.savedDownloadId()
                if (savedId > 0L) observeDownload(savedId)
            }
        }
    }

    fun updateDraft(value: String) = mutableState.update { it.copy(draft = value) }

    fun downloadModel() {
        val current = mutableState.value
        if (current.modelInstalled || current.isDownloading || current.isLoadingModel) return
        mutableState.update { it.copy(isDownloading = true, modelStatus = "جارٍ فحص الذاكرة والمساحة المتاحة...") }
        viewModelScope.launch {
            try {
                val issue = withContext(Dispatchers.IO) { modelStore.prerequisiteIssue() }
                if (issue != null) {
                    mutableState.update { it.copy(isDownloading = false, modelStatus = issue) }
                    return@launch
                }
                val id = withContext(Dispatchers.IO) { modelStore.startDownload() }
                if (id == -1L) {
                    val path = withContext(Dispatchers.IO) { modelStore.modelPath() }
                    if (path != null) loadModel(path)
                    else mutableState.update { it.copy(isDownloading = false, modelStatus = "تعذر التحقق من ملف النموذج. أعد التنزيل.") }
                } else {
                    mutableState.update { it.copy(modelStatus = "بدأ التنزيل عبر Wi-Fi. الحجم 1.6 جيجابايت.") }
                    observeDownload(id)
                }
            } catch (error: Exception) {
                mutableState.update { it.copy(isDownloading = false, modelStatus = error.message ?: "تعذر بدء التنزيل.") }
            }
        }
    }

    private fun observeDownload(id: Long) {
        viewModelScope.launch {
            while (true) {
                val snapshot = withContext(Dispatchers.IO) { modelStore.snapshot(id) }
                when (snapshot.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        val path = withContext(Dispatchers.IO) { modelStore.modelPath() }
                        if (path == null) {
                            mutableState.update {
                                it.copy(
                                    isDownloading = false,
                                    modelStatus = "فشل التحقق من سلامة النموذج (الحجم أو SHA-256 غير مطابق). احذف التنزيل وأعد المحاولة."
                                )
                            }
                        } else {
                            mutableState.update { it.copy(isDownloading = false, downloadProgress = 100, modelStatus = "تم التحقق من النموذج. جارٍ تشغيله...") }
                            loadModel(path)
                        }
                        return@launch
                    }
                    DownloadManager.STATUS_FAILED -> {
                        mutableState.update { it.copy(isDownloading = false, modelStatus = "فشل التنزيل. تحقق من اتصال Wi-Fi والمساحة ثم أعد المحاولة.") }
                        return@launch
                    }
                    DownloadManager.STATUS_PENDING, DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PAUSED -> {
                        mutableState.update {
                            it.copy(
                                isDownloading = true,
                                downloadProgress = snapshot.progress,
                                modelStatus = if (snapshot.totalBytes > 0L) "جارٍ تنزيل النموذج: ${snapshot.progress}%" else "جارٍ الاتصال بمصدر النموذج..."
                            )
                        }
                    }
                    else -> {
                        mutableState.update { it.copy(isDownloading = false, modelStatus = "حالة التنزيل غير معروفة.") }
                        return@launch
                    }
                }
                delay(1_000)
            }
        }
    }

    private fun loadModel(path: String) {
        if (mutableState.value.isLoadingModel || mutableState.value.modelInstalled) return
        viewModelScope.launch {
            mutableState.update { it.copy(modelInstalled = false, isLoadingModel = true, isDownloading = false, modelStatus = "جارٍ تحميل النموذج على الهاتف...") }
            try {
                val loaded = withContext(Dispatchers.IO) { LocalAiEngine().also { it.initialize(path) } }
                localEngine?.close()
                localEngine = loaded
                mutableState.update {
                    it.copy(
                        modelInstalled = true,
                        isLoadingModel = false,
                        isDownloading = false,
                        status = "الذكاء الاصطناعي المحلي جاهز — المحادثة تعمل على جهازك.",
                        modelStatus = "النموذج جاهز، ويمكنك استخدامه دون إنترنت."
                    )
                }
            } catch (error: Exception) {
                mutableState.update {
                    it.copy(modelInstalled = false, isLoadingModel = false, status = "تعذر تشغيل النموذج على هذا الجهاز.", modelStatus = error.message ?: "قد لا تتوفر ذاكرة كافية أو دعم مناسب.")
                }
            }
        }
    }

    fun newChat() {
        if (mutableState.value.isSending) return
        val engine = localEngine
        if (engine == null) {
            mutableState.update { it.copy(messages = emptyList(), draft = "") }
            return
        }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { engine.resetConversation() }
                mutableState.update { it.copy(messages = emptyList(), draft = "", status = "بدأت محادثة جديدة على الجهاز.") }
            } catch (error: Exception) {
                mutableState.update { it.copy(status = error.message ?: "تعذر بدء محادثة جديدة.") }
            }
        }
    }

    fun sendMessage() {
        val current = mutableState.value
        val prompt = current.draft.trim()
        if (prompt.isBlank() || current.isSending) return
        val engine = localEngine
        if (engine == null) {
            mutableState.update { it.copy(status = "نزّل النموذج أولاً حتى يعمل الذكاء الاصطناعي محلياً.") }
            return
        }
        mutableState.update {
            it.copy(draft = "", messages = it.messages + ChatMessage(System.nanoTime(), prompt, false), status = "يفكر MUNYAR AI على جهازك...", isSending = true)
        }
        viewModelScope.launch {
            try {
                val reply = withContext(Dispatchers.IO) {
                    engine.respond(prompt) { partial ->
                        mutableState.update { state ->
                            val last = state.messages.lastOrNull()
                            if (last?.fromAssistant == true) state.copy(messages = state.messages.dropLast(1) + last.copy(text = partial))
                            else state.copy(messages = state.messages + ChatMessage(System.nanoTime(), partial, true))
                        }
                    }
                }
                mutableState.update { state ->
                    val last = state.messages.lastOrNull()
                    if (last?.fromAssistant == true) state.copy(messages = state.messages.dropLast(1) + last.copy(text = reply), status = "اكتملت الإجابة محلياً.", isSending = false)
                    else state.copy(messages = state.messages + ChatMessage(System.nanoTime(), reply, true), status = "اكتملت الإجابة محلياً.", isSending = false)
                }
            } catch (error: Exception) {
                mutableState.update { it.copy(status = error.message ?: "تعذر إكمال الإجابة. حاول مجدداً.", isSending = false) }
            }
        }
    }

    override fun onCleared() {
        localEngine?.close()
        localEngine = null
        super.onCleared()
    }
}

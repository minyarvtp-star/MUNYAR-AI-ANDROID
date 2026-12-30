package ai.munyar.agent

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.result.contract.ActivityResultContracts
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    private var textToSpeech: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        textToSpeech = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                textToSpeech?.language = Locale("ar")
            }
        }
        setContent {
            val vm: MunyarAiViewModel = viewModel()
            val state by vm.uiState.collectAsStateWithLifecycle()
            MunyarAiScreen(
                state = state,
                onDraftChange = vm::updateDraft,
                onSend = vm::sendMessage,
                onNewChat = vm::newChat,
                onSpeak = { text -> textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "munyar-ai-response") }
            )
        }
    }

    override fun onDestroy() {
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        textToSpeech = null
        super.onDestroy()
    }
}

@Composable
private fun MunyarAiScreen(
    state: MunyarAiUiState,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onNewChat: () -> Unit,
    onSpeak: (String) -> Unit
) {
    val speechLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spokenText = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
            if (!spokenText.isNullOrEmpty()) onDraftChange(spokenText)
        }
    }
    val colors = darkColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFF7C9CFF),
        secondary = androidx.compose.ui.graphics.Color(0xFF53D6C8),
        background = androidx.compose.ui.graphics.Color(0xFF080D18),
        surface = androidx.compose.ui.graphics.Color(0xFF111A2A),
        surfaceVariant = androidx.compose.ui.graphics.Color(0xFF19263B)
    )
    var showUseNotice by remember { mutableStateOf(true) }
    var confirmedAdultProfessionalUse by remember { mutableStateOf(false) }
    MaterialTheme(colorScheme = colors) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 6.dp) {
                    Column(
                        Modifier.fillMaxWidth().navigationBarsPadding()
                            .imePadding().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = state.draft,
                            onValueChange = onDraftChange,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !state.isSending,
                            placeholder = { Text("اكتب ما تريد من MUNYAR AI...") },
                            minLines = 1,
                            maxLines = 5,
                            shape = RoundedCornerShape(20.dp)
                        )
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar")
                                        putExtra(RecognizerIntent.EXTRA_PROMPT, "تحدث الآن إلى MUNYAR AI")
                                    }
                                    runCatching { speechLauncher.launch(intent) }
                                },
                                enabled = !state.isSending,
                                modifier = Modifier.weight(1f).height(50.dp),
                                shape = RoundedCornerShape(16.dp)
                            ) { Text("🎙 تحدث") }
                            Button(
                            onClick = onSend,
                            enabled = !state.isSending && state.draft.isNotBlank(),
                            modifier = Modifier.weight(1.5f).height(50.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            if (state.isSending) {
                                CircularProgressIndicator(
                                    Modifier.size(19.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("جارٍ التفكير...")
                            } else {
                                Text("إرسال إلى MUNYAR AI", fontWeight = FontWeight.Bold)
                            }
                            }
                        }
                    }
                }
            }
        ) { insets ->
            Column(
                Modifier.fillMaxSize().padding(insets),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(48.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("M", color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("MUNYAR AI", style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold)
                        Text("مساعدك الذكي على أندرويد",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                            Text("HYDROGEN", Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = onNewChat, enabled = !state.isSending) {
                            Text("محادثة جديدة", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                Card(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(22.dp)
                ) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("ذكاء واحد. إمكانيات أوسع.", style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold)
                        Text(
                            "لا مفاتيح API ولا اختيار مزوّد. يتولى الخادم الآمن الاتصال بـ Gemini وإدارة الطلبات.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(7.dp).background(
                        if (state.isSending) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                        CircleShape
                    ))
                    Spacer(Modifier.width(8.dp))
                    Text(state.status, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                if (state.messages.isEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                            .padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("مرحباً بك في MUNYAR AI",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        Text("اكتب سؤالك أو المهمة التي تريد المساعدة فيها، وسيجيبك Gemini 4 Hydrogen.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center)
                    }
                } else {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(state.messages, key = { it.id }) { message ->
                            MessageBubble(message, onSpeak)
                        }
                    }
                }
            }
        }
        if (showUseNotice) {
            AlertDialog(
                onDismissRequest = {},
                title = { Text("تنبيه قبل استخدام MUNYAR AI") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("يرسل التطبيق رسائلك إلى Google Gemini لمعالجتها. عند استخدام الحصة المجانية، قد تستخدم Google المدخلات والردود لتحسين خدماتها، وقد يراجعها مختصون.")
                        Text("لا ترسل كلمات مرور أو معلومات شخصية أو سرية. اختيار store=false يمنع حفظ سجل التفاعل لدى واجهة Gemini، لكنه لا يلغي شروط معالجة بيانات الحصة المجانية.")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = confirmedAdultProfessionalUse,
                                onCheckedChange = { confirmedAdultProfessionalUse = it }
                            )
                            Text("أؤكد أن عمري 18 عاماً أو أكثر، وأن استخدامي مهني أو تجاري.")
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { showUseNotice = false },
                        enabled = confirmedAdultProfessionalUse
                    ) { Text("أوافق وأتابع") }
                }
            )
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage, onSpeak: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromAssistant) Arrangement.Start else Arrangement.End
    ) {
        Card(
            Modifier.fillMaxWidth(0.92f),
            shape = RoundedCornerShape(
                topStart = 20.dp, topEnd = 20.dp,
                bottomEnd = if (message.fromAssistant) 20.dp else 5.dp,
                bottomStart = if (message.fromAssistant) 5.dp else 20.dp
            ),
            colors = CardDefaults.cardColors(
                containerColor = if (message.fromAssistant)
                    MaterialTheme.colorScheme.surfaceVariant
                else MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            )
        ) {
            Column(Modifier.padding(15.dp)) {
                Text(
                    if (message.fromAssistant) "MUNYAR AI" else "أنت",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (message.fromAssistant) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(message.text, style = MaterialTheme.typography.bodyLarge)
                if (message.fromAssistant) {
                    TextButton(onClick = { onSpeak(message.text) }) {
                        Text("استمع إلى الرد")
                    }
                }
            }
        }
    }
}

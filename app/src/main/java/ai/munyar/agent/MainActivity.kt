package ai.munyar.agent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: MunyarAiViewModel = viewModel()
            val state by vm.uiState.collectAsStateWithLifecycle()
            MunyarAiScreen(
                state = state,
                onDraftChange = vm::updateDraft,
                onSend = vm::sendMessage,
                onNewChat = vm::newChat,
                onDownloadModel = vm::downloadModel
            )
        }
    }
}

@Composable
private fun MunyarAiScreen(
    state: MunyarAiUiState,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onNewChat: () -> Unit,
    onDownloadModel: () -> Unit
) {
    val colors = darkColorScheme(
        primary = Color(0xFF7C9CFF),
        secondary = Color(0xFF53D6C8),
        background = Color(0xFF080D18),
        surface = Color(0xFF111A2A),
        surfaceVariant = Color(0xFF19263B)
    )
    MaterialTheme(colorScheme = colors) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 6.dp) {
                    Column(
                        Modifier.fillMaxWidth().navigationBarsPadding().imePadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = state.draft,
                            onValueChange = onDraftChange,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = state.modelInstalled && !state.isSending,
                            placeholder = { Text("اكتب رسالتك إلى MUNYAR AI...") },
                            minLines = 1,
                            maxLines = 5,
                            shape = RoundedCornerShape(20.dp)
                        )
                        Button(
                            onClick = onSend,
                            enabled = state.modelInstalled && !state.isSending && state.draft.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            if (state.isSending) {
                                CircularProgressIndicator(Modifier.size(19.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                Spacer(Modifier.width(10.dp))
                                Text("يفكر محلياً...")
                            } else Text("إرسال", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        ) { insets ->
            Column(
                Modifier.fillMaxSize()
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(Color(0xFF08111F), Color(0xFF0D1930), Color(0xFF08111F))
                        )
                    )
                    .padding(insets),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_munyar_logo),
                        contentDescription = "شعار MUNYAR AI",
                        modifier = Modifier.size(54.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("MUNYAR AI", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = Color(0xFFF4F7FF))
                        Text("ذكاءك الاصطناعي، على جهازك", style = MaterialTheme.typography.bodySmall, color = Color(0xFF9EACC4))
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant) {
                            Text("ON-DEVICE", Modifier.padding(horizontal = 10.dp, vertical = 7.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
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
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("ذكاء محلي بخصوصية أعلى", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(if (state.modelInstalled) "جاهز" else "إعداد أولي", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelMedium)
                        }
                        Text(
                            "تُعالَج محادثاتك داخل الهاتف بعد تنزيل النموذج. لا نرسل نصوصك إلى خادم ذكاء اصطناعي، ولا تحتاج إلى مفتاح API.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(state.modelStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                        if (state.isLoadingModel) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text("جارٍ تهيئة النموذج محلياً...", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (state.isDownloading) {
                            LinearProgressIndicator(
                                progress = state.downloadProgress / 100f,
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (!state.modelInstalled && !state.isDownloading && !state.isLoadingModel) {
                            Button(onClick = onDownloadModel, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                                Text("تنزيل النموذج لأول مرة")
                            }
                            Text(
                                "الحجم 1.6 جيجابايت تقريباً. استخدم Wi-Fi واترك التطبيق مفتوحاً حتى يكتمل التحقق؛ بعد ذلك يعمل دون إنترنت.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(if (state.isSending) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(state.status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                if (state.messages.isEmpty()) {
                    Column(
                        Modifier.fillMaxWidth().weight(1f).padding(horizontal = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            if (state.modelInstalled) "مرحباً بك في MUNYAR AI" else "جهّز ذكاءك الاصطناعي الخاص",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (state.modelInstalled) "اسأل، تعلّم، اكتب، حلّل، واطلب المساعدة — حتى دون اتصال بالإنترنت."
                            else "نزّل النموذج مرة واحدة. لن تحتاج بعدها إلى حساب مزوّد ذكاء اصطناعي أو مفتاح API.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(state.messages, key = { it.id }) { message -> MessageBubble(message) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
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
                containerColor = if (message.fromAssistant) MaterialTheme.colorScheme.surfaceVariant
                else MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
            )
        ) {
            Column(Modifier.padding(15.dp)) {
                Text(
                    if (message.fromAssistant) "MUNYAR AI" else "أنت",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (message.fromAssistant) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(message.text, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

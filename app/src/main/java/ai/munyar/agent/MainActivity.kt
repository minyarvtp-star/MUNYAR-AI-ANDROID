package ai.munyar.agent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

private val httpClient = OkHttpClient.Builder()
    .callTimeout(90, TimeUnit.SECONDS)
    .build()

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MunyarAiApp() }
    }
}

@Composable
private fun MunyarAiApp() {
    var prompt by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("مساعدك الذكي جاهز. اكتب ما تريد وسأتولى الباقي.") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    MaterialTheme(colorScheme = darkColorScheme()) {
        Scaffold { insets ->
            Column(
                Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Column(Modifier.widthIn(max = 680.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(18.dp)) {
                    Text("MUNYAR AI", style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.ExtraBold)
                    Text("وكيلك الذكي على أندرويد",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Card(colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("كل شيء من مكان واحد", style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(6.dp))
                            Text("لا تحتاج إلى مفاتيح API أو اختيار مزوّد. يتولى MUNYAR AI اختيار خدمة الذكاء الاصطناعي المناسبة تلقائياً.")
                        }
                    }
                    OutlinedTextField(
                        value = prompt, onValueChange = { prompt = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("كيف أستطيع مساعدتك؟") },
                        placeholder = { Text("اكتب طلبك باللغة العربية أو أي لغة...") },
                        minLines = 4, maxLines = 10
                    )
                    Button(
                        onClick = {
                            if (prompt.isBlank() || busy) return@Button
                            busy = true
                            answer = ""
                            status = "جارٍ إرسال المهمة إلى MUNYAR AI..."
                            val requestPrompt = prompt.trim()
                            scope.launch {
                                try {
                                    answer = withContext(Dispatchers.IO) {
                                        requestAssistant(requestPrompt)
                                    }
                                    status = "اكتملت الاستجابة."
                                } catch (e: Exception) {
                                    status = e.message ?: "تعذر إكمال الطلب حالياً."
                                } finally { busy = false }
                            }
                        },
                        enabled = !busy && prompt.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp),
                            strokeWidth = 2.dp)
                        else Text("ابدأ التنفيذ")
                    }
                    Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                    if (answer.isNotBlank()) {
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp)) {
                                Text("MUNYAR AI", fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                Text(answer, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                    Text("عند تفعيل ميزات الصوت ومشاركة الشاشة والتحكم، سيطلب التطبيق أذونات أندرويد اللازمة وقت الحاجة فقط.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

private fun requestAssistant(prompt: String): String {
    val baseUrl = BuildConfig.MUNYAR_API_BASE_URL.trimEnd('/')
    require(baseUrl.startsWith("https://")) { "عنوان خدمة MUNYAR AI غير مضبوط." }
    val payload = JSONObject().put("message", prompt)
    val request = Request.Builder()
        .url("$baseUrl/v1/chat")
        .header("Accept", "application/json")
        .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        .build()
    httpClient.newCall(request).execute().use { response ->
        val body = response.body?.string().orEmpty()
        if (!response.isSuccessful) {
            val message = runCatching { JSONObject(body).optString("error") }.getOrNull()
            throw IllegalStateException(message?.takeIf { it.isNotBlank() }
                ?: "خدمة MUNYAR AI غير متاحة حالياً (HTTP ${response.code}).")
        }
        return JSONObject(body).optString("reply")
            .takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("وصل رد فارغ من الخادم.")
    }
}

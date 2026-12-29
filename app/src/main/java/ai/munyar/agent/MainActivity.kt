package ai.munyar.agent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ai.munyar.core.ai.GeminiProvider
import ai.munyar.core.ai.OpenAiCompatibleProvider
import ai.munyar.core.security.AndroidSecretStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ProviderChoice(val title: String, val id: String, val model: String) {
    GEMINI("Gemini", "gemini", "gemini-2.0-flash"),
    GROQ("Groq", "groq", "llama-3.3-70b-versatile"),
    OPENROUTER("OpenRouter", "openrouter", "openai/gpt-4o-mini")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MunyarHome(AndroidSecretStore(applicationContext)) }
    }
}

@Composable
private fun MunyarHome(secretStore: AndroidSecretStore) {
    val scope = rememberCoroutineScope()
    var provider by remember { mutableStateOf(ProviderChoice.GEMINI) }
    var apiKey by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("أضف مفتاح API الخاص بك للبدء.") }
    var busy by remember { mutableStateOf(false) }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Scaffold { innerPadding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(innerPadding)
                    .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            modifier = Modifier.size(46.dp), shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("M", style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold)
                            }
                        }
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("MUNYAR AI", style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold)
                            Text("مساعدك الذكي على أندرويد",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Card(colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )) {
                        Column(Modifier.padding(16.dp)) {
                            Text("ابدأ محادثة", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(6.dp))
                            Text("اختر مزوّد الذكاء الاصطناعي وأدخل مفتاحك الشخصي. يُحفظ المفتاح مشفّراً على جهازك.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text("مزود الخدمة", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProviderChoice.entries.forEach { choice ->
                            if (provider == choice) {
                                Button(onClick = { provider = choice; answer = "" }) { Text(choice.title) }
                            } else {
                                OutlinedButton(onClick = { provider = choice; answer = "" }) { Text(choice.title) }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = apiKey, onValueChange = { apiKey = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("مفتاح API — ${provider.title}") },
                        placeholder = { Text("أدخل المفتاح هنا") },
                        visualTransformation = PasswordVisualTransformation(), singleLine = true
                    )
                    OutlinedButton(
                        onClick = {
                            if (apiKey.isBlank()) status = "أدخل مفتاح API أولاً."
                            else try {
                                secretStore.put(provider.id, apiKey.toCharArray())
                                apiKey = ""
                                status = "تم حفظ المفتاح مشفّراً على هذا الجهاز."
                            } catch (error: Exception) {
                                status = "تعذّر حفظ المفتاح: ${error.message ?: "خطأ غير معروف"}"
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("حفظ المفتاح بأمان") }
                    OutlinedTextField(
                        value = prompt, onValueChange = { prompt = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("بماذا أساعدك؟") },
                        placeholder = { Text("اكتب طلبك باللغة العربية أو أي لغة...") },
                        minLines = 4, maxLines = 8
                    )
                    Button(
                        onClick = {
                            if (prompt.isBlank()) status = "اكتب طلباً أولاً."
                            else if (!busy) {
                                busy = true
                                answer = ""
                                status = "جارٍ الاتصال بمزوّد الذكاء الاصطناعي..."
                                scope.launch {
                                    try {
                                        val selected = provider
                                        val userPrompt = prompt.trim()
                                        val result = withContext(Dispatchers.IO) {
                                            val key = secretStore.get(selected.id)
                                                ?: throw IllegalStateException("لم يتم حفظ مفتاح لهذا المزوّد.")
                                            try {
                                                val client = when (selected) {
                                                    ProviderChoice.GEMINI -> GeminiProvider(selected.model)
                                                    ProviderChoice.GROQ -> OpenAiCompatibleProvider(
                                                        selected.id, "https://api.groq.com/openai/v1", selected.model)
                                                    ProviderChoice.OPENROUTER -> OpenAiCompatibleProvider(
                                                        selected.id, "https://openrouter.ai/api/v1", selected.model)
                                                }
                                                client.generate(userPrompt, key)
                                            } finally { key.fill('\u0000') }
                                        }
                                        answer = result
                                        status = "اكتملت الاستجابة."
                                    } catch (error: Exception) {
                                        status = error.message ?: "حدث خطأ أثناء الاتصال."
                                    } finally { busy = false }
                                }
                            }
                        },
                        enabled = !busy, modifier = Modifier.fillMaxWidth()
                    ) {
                        if (busy) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.size(10.dp))
                            Text("جارٍ التفكير...")
                        } else Text("إرسال الطلب")
                    }
                    Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                    if (answer.isNotBlank()) {
                        Card {
                            Column(Modifier.padding(16.dp)) {
                                Text("إجابة MUNYAR AI", style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                Text(answer, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                    Text(
                        "هذه النسخة تدعم المحادثة النصية عبر مفاتيحك الشخصية. التحكم بالهاتف والصوت ومشاركة الشاشة ستُضاف كتدفقات مستقلة تتطلب موافقات أندرويد.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

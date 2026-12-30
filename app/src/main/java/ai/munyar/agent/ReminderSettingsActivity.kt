package ai.munyar.agent

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class ReminderSettingsActivity : ComponentActivity() {
    private var refreshPermission by mutableIntStateOf(0)
    private val requestPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) MunyarReminders.setEnabled(this, true)
        refreshPermission++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MunyarReminders.createChannel(this)
        setContent {
            val night = Color(0xFF0A101C)
            val panel = Color(0xFF151F30)
            val teal = Color(0xFF5CE0CB)
            var enabled by remember { mutableStateOf(MunyarReminders.isEnabled(this)) }
            MaterialTheme(colorScheme = darkColorScheme(primary = teal, background = night, surface = panel)) {
                Column(
                    Modifier.fillMaxSize().systemBarsPadding().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { finish() }) { Icon(Icons.Default.ArrowBack, "رجوع") }
                        Text("التذكيرات والإشعارات", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = panel), shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Default.NotificationsActive, null, tint = teal)
                            Text("ابقَ على تواصل مع MUNYAR", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("يمكنك تفعيل تذكير يومي اختياري في الساعة 8:00 مساءً حسب توقيت جهازك. يعمل التذكير محلياً ولا يحتاج إلى اتصال بالإنترنت.", color = Color(0xFFB8C5D8))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("التذكير اليومي", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                                Switch(checked = enabled, onCheckedChange = { turnOn ->
                                    if (!turnOn) {
                                        enabled = false
                                        MunyarReminders.setEnabled(this@ReminderSettingsActivity, false)
                                    } else if (Build.VERSION.SDK_INT >= 33 &&
                                        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                        requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        enabled = true
                                        MunyarReminders.setEnabled(this@ReminderSettingsActivity, true)
                                    }
                                })
                            }
                            Text(if (enabled) "التذكير مفعّل." else "التذكير متوقف. لن يصلك شيء حتى تفعّله.", color = teal)
                        }
                    }
                    Text("يمكنك إيقاف التذكيرات في أي وقت من هذه الصفحة أو من إعدادات إشعارات Android.", color = Color(0xFF9AA9BF))
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (MunyarReminders.isEnabled(this) &&
            Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            MunyarReminders.setEnabled(this, false)
        }
    }
}

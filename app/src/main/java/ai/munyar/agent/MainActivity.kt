package ai.munyar.agent

import android.Manifest
import android.media.projection.MediaProjectionManager
import android.content.pm.PackageManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.net.Uri
import android.os.Bundle
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.SpeakerPhone
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat

private val Void = Color(0xFF070B14)
private val ElectricBlue = Color(0xFF78A6FF)
private val Ice = Color(0xFFB8D7FF)
private val Aqua = Color(0xFF5DE4D0)
private val SoftText = Color(0xFF9AAAC2)
private val CardDark = Color(0xFF111D31)

class MainActivity : ComponentActivity() {
    companion object { const val EXTRA_START_VOICE = "start_voice_from_bubble" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MunyarVoiceApp() }
    }
}

@Composable
private fun MunyarVoiceApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var voiceActive by remember { mutableStateOf(false) }
    var voiceStatus by remember { mutableStateOf("جاهز للمحادثة") }
    var inputLevel by remember { mutableFloatStateOf(0f) }
    var speakerEnabled by remember { mutableStateOf(true) }
    var bluetoothEnabled by remember { mutableStateOf(false) }
    var microphoneMuted by remember { mutableStateOf(false) }
    var assistantVolume by remember { mutableFloatStateOf(0.55f) }
    var interruptionMode by remember { mutableStateOf("balanced") }
    var overlayEnabled by remember { mutableStateOf(false) }
    var screenVisionActive by remember { mutableStateOf(false) }
    var planGoal by remember { mutableStateOf("") }
    var planSteps by remember { mutableStateOf(emptyList<String>()) }
    var planProgress by remember { mutableStateOf("") }
    var showAbout by remember { mutableStateOf(false) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val value = intent?.getStringExtra(VoiceForegroundService.EXTRA_VALUE).orEmpty()
                when (intent?.action) {
                    VoiceForegroundService.EVENT_STATUS -> {
                        voiceStatus = value
                        voiceActive = true
                    }
                    VoiceForegroundService.EVENT_ERROR -> {
                        voiceStatus = value
                        voiceActive = false
                        inputLevel = 0f
                    }
                    VoiceForegroundService.EVENT_LEVEL -> inputLevel = value.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0f
                    VoiceForegroundService.EVENT_ROUTE -> {
                        when {
                            value.contains("Bluetooth", ignoreCase = true) -> {
                                bluetoothEnabled = true
                                speakerEnabled = false
                            }
                            value.contains("مكبر الهاتف") -> {
                                speakerEnabled = true
                                bluetoothEnabled = false
                            }
                            value.contains("سماعة الأذن") -> {
                                speakerEnabled = false
                                bluetoothEnabled = false
                            }
                        }
                    }
                    VoiceForegroundService.EVENT_MIC_MUTE -> {
                        microphoneMuted = value.equals("true", ignoreCase = true)
                    }
                    VoiceForegroundService.EVENT_STOPPED -> {
                        microphoneMuted = false
                        voiceStatus = value
                        voiceActive = false
                        screenVisionActive = false
                        inputLevel = 0f
                    }
                    VoiceForegroundService.EVENT_PLAN -> {
                        if (value.isBlank()) {
                            planGoal = ""
                            planSteps = emptyList()
                            planProgress = ""
                        } else {
                            val json = runCatching { org.json.JSONObject(value) }.getOrNull()
                            planGoal = json?.optString("goal").orEmpty()
                            val steps = json?.optJSONArray("steps")
                            planSteps = if (steps == null) emptyList() else (0 until steps.length()).mapNotNull {
                                steps.optJSONObject(it)?.optString("label")?.takeIf(String::isNotBlank)
                            }
                            planProgress = "الخطة جاهزة وتنتظر موافقتك."
                        }
                    }
                    ScreenVisionService.EVENT_STATUS -> {
                        voiceStatus = value
                        if (value.contains("تم إيقاف") || value.contains("لم تتم الموافقة") || value.contains("تعذر بدء") || value.contains("رفض Android")) screenVisionActive = false
                    }
                    VoiceForegroundService.EVENT_PLAN_PROGRESS -> {
                        val json = runCatching { org.json.JSONObject(value) }.getOrNull()
                        if (json != null) planProgress = "الخطوة ${json.optInt("index")} من ${json.optInt("total")}: ${json.optString("message")}"
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(VoiceForegroundService.EVENT_STATUS)
            addAction(VoiceForegroundService.EVENT_ERROR)
            addAction(VoiceForegroundService.EVENT_LEVEL)
            addAction(VoiceForegroundService.EVENT_ROUTE)
            addAction(VoiceForegroundService.EVENT_MIC_MUTE)
            addAction(VoiceForegroundService.EVENT_STOPPED)
            addAction(VoiceForegroundService.EVENT_PLAN)
            addAction(VoiceForegroundService.EVENT_PLAN_PROGRESS)
            addAction(ScreenVisionService.EVENT_STATUS)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        context.startService(Intent(context, VoiceForegroundService::class.java).setAction(VoiceForegroundService.ACTION_QUERY))
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }

    fun beginVoice() {
        if (voiceActive) return
        val intent = Intent(context, VoiceForegroundService::class.java)
            .setAction(VoiceForegroundService.ACTION_START)
            .putExtra(VoiceForegroundService.EXTRA_MODE, interruptionMode)
            .putExtra(VoiceForegroundService.EXTRA_VOLUME, assistantVolume)
            .putExtra(VoiceForegroundService.EXTRA_SPEAKER, speakerEnabled)
            .putExtra(VoiceForegroundService.EXTRA_BLUETOOTH, bluetoothEnabled)
        ContextCompat.startForegroundService(context, intent)
        voiceActive = true
        voiceStatus = "جارٍ تشغيل المساعد الصوتي في خدمة آمنة..."
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            grants[Manifest.permission.BLUETOOTH_CONNECT] != true
        ) bluetoothEnabled = false
        if (grants[Manifest.permission.RECORD_AUDIO] == true) beginVoice()
        else voiceStatus = "الميكروفون مطلوب للمحادثة الصوتية. يمكنك تفعيله من إعدادات التطبيق."
    }

    val screenCaptureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == android.app.Activity.RESULT_OK && data != null) {
            val captureIntent = Intent(context, ScreenVisionService::class.java)
                .setAction(ScreenVisionService.ACTION_START)
                .putExtra(ScreenVisionService.EXTRA_RESULT_CODE, result.resultCode)
                .putExtra(ScreenVisionService.EXTRA_RESULT_DATA, data)
            ContextCompat.startForegroundService(context, captureIntent)
            screenVisionActive = true
            voiceStatus = "رؤية الشاشة مفعّلة؛ تتم معالجة اللقطات محلياً."
        } else {
            screenVisionActive = false
            voiceStatus = "لم تتم الموافقة على مشاركة الشاشة."
        }
    }

    val overlayLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Settings.canDrawOverlays(context)) {
            context.startService(Intent(context, FloatingAssistantService::class.java))
            overlayEnabled = true
            voiceStatus = "تم تفعيل زر MUNYAR العائم. اضغطه للعودة إلى المساعد."
        } else {
            overlayEnabled = false
            voiceStatus = "لم تمنح إذن الظهور فوق التطبيقات؛ يمكنك تفعيله لاحقاً."
        }
    }

    val bluetoothPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            bluetoothEnabled = true
            context.startService(Intent(context, VoiceForegroundService::class.java).setAction(VoiceForegroundService.ACTION_BLUETOOTH))
        } else voiceStatus = "لم يتم منح إذن Bluetooth."
    }

    fun toggleVoice() {
        if (voiceActive) {
            context.startService(Intent(context, VoiceForegroundService::class.java).setAction(VoiceForegroundService.ACTION_STOP))
            voiceActive = false
            voiceStatus = "جارٍ إيقاف الجلسة..."
        } else {
            val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) permissions += Manifest.permission.POST_NOTIFICATIONS
            // Request Bluetooth visibility once with the first voice-session permissions.
            // This enables automatic headset detection without asking the user to tap a route button.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                permissions += Manifest.permission.BLUETOOTH_CONNECT
            }
            val missing = permissions.filter {
                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
            }
            if (missing.isEmpty()) beginVoice() else permissionLauncher.launch(missing.toTypedArray())
        }
    }

    LaunchedEffect(Unit) {
        val activity = context as? MainActivity
        if (activity?.intent?.getBooleanExtra(MainActivity.EXTRA_START_VOICE, false) == true) {
            activity.intent.removeExtra(MainActivity.EXTRA_START_VOICE)
            toggleVoice()
        }
    }

    fun chooseBluetooth() {
        if (!voiceActive) {
            voiceStatus = "ابدأ الجلسة الصوتية أولاً ثم اختر سماعة Bluetooth."
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            bluetoothPermission.launch(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            bluetoothEnabled = true
            context.startService(Intent(context, VoiceForegroundService::class.java).setAction(VoiceForegroundService.ACTION_BLUETOOTH))
        }
    }

    fun toggleScreenVision() {
        if (screenVisionActive) {
            context.startService(Intent(context, ScreenVisionService::class.java).setAction(ScreenVisionService.ACTION_STOP))
            screenVisionActive = false
            voiceStatus = "جارٍ إيقاف رؤية الشاشة."
        } else {
            val manager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
        }
    }

    fun toggleOverlay() {
        if (overlayEnabled) {
            context.stopService(Intent(context, FloatingAssistantService::class.java))
            overlayEnabled = false
            voiceStatus = "تم إخفاء الزر العائم."
        } else if (Settings.canDrawOverlays(context)) {
            context.startService(Intent(context, FloatingAssistantService::class.java))
            overlayEnabled = true
        } else {
            overlayLauncher.launch(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
            )
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = ElectricBlue,
            secondary = Aqua,
            background = Void,
            surface = CardDark,
            onBackground = Color.White,
            onSurface = Color.White
        )
    ) {
        VoiceOnlyHome(
            active = voiceActive,
            status = voiceStatus,
            inputLevel = inputLevel,
            planGoal = planGoal,
            planSteps = planSteps,
            planProgress = planProgress,
            onExecutePlan = {
                context.startService(Intent(context, VoiceForegroundService::class.java).setAction(VoiceForegroundService.ACTION_EXECUTE_PLAN))
                planProgress = "جارٍ تنفيذ الخطة التي وافقت عليها..."
            },
            onCancelPlan = {
                context.startService(Intent(context, VoiceForegroundService::class.java).setAction(VoiceForegroundService.ACTION_CANCEL_PLAN))
                planGoal = ""
                planSteps = emptyList()
                planProgress = ""
            },
            onToggle = { toggleVoice() },
            speakerEnabled = speakerEnabled,
            bluetoothEnabled = bluetoothEnabled,
            onSpeakerToggle = { enabled ->
                speakerEnabled = enabled
                bluetoothEnabled = false
                context.startService(Intent(context, VoiceForegroundService::class.java)
                    .setAction(VoiceForegroundService.ACTION_ROUTE)
                    .putExtra(VoiceForegroundService.EXTRA_SPEAKER, enabled))
            },
            onBluetoothClick = { chooseBluetooth() },
            microphoneMuted = microphoneMuted,
            onMicMuteToggle = { muted ->
                microphoneMuted = muted
                context.startService(Intent(context, VoiceForegroundService::class.java)
                    .setAction(VoiceForegroundService.ACTION_MIC_MUTE)
                    .putExtra(VoiceForegroundService.EXTRA_MUTED, muted))
            },
            screenVisionActive = screenVisionActive,
            onToggleScreenVision = { toggleScreenVision() },
            overlayEnabled = overlayEnabled,
            onToggleOverlay = { toggleOverlay() },
            onAbout = { showAbout = true },
            onEnableAccessibility = {
                voiceStatus = "فعّل خدمة MUNYAR من خدمات إمكانية الوصول في إعدادات الهاتف. يمكنك إيقافها في أي وقت."
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        )
        if (showAbout) {
            AlertDialog(
                onDismissRequest = { showAbout = false },
                title = { Text("حول MUNYAR BRAIN") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("MUNYAR BRAIN مشروع مستقل مبني على Android وKotlin.")
                        Text("يتضمن محرك مطابقة أسماء التطبيقات المقتبس والمعدّل من PhoneDive.")
                        Text("PhoneDive — Copyright © 2026 Omar Altamimi (عمر التميمي)")
                        Text("موقع المطوّر: https://omartamimi.com")
                        Text("المصدر الأصلي: https://github.com/tamtom/phonedive")
                        Text("هذا الإصدار المشتق مرخّص وفق GNU GPLv3. راجع ملف LICENSE وNOTICE للمعلومات الكاملة.")
                    }
                },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/tamtom/phonedive")))
                        }) { Text("مشروع PhoneDive") }
                        TextButton(onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://omartamimi.com")))
                        }) { Text("موقع المطوّر") }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showAbout = false }) { Text("إغلاق") }
                }
            )
        }
    }
}

@Composable
private fun VoiceOnlyHome(
    active: Boolean,
    status: String,
    inputLevel: Float,
    planGoal: String,
    planSteps: List<String>,
    planProgress: String,
    onExecutePlan: () -> Unit,
    onCancelPlan: () -> Unit,
    onToggle: () -> Unit,
    speakerEnabled: Boolean,
    bluetoothEnabled: Boolean,
    onSpeakerToggle: (Boolean) -> Unit,
    onBluetoothClick: () -> Unit,
    microphoneMuted: Boolean,
    onMicMuteToggle: (Boolean) -> Unit,
    screenVisionActive: Boolean,
    onToggleScreenVision: () -> Unit,
    overlayEnabled: Boolean,
    onToggleOverlay: () -> Unit,
    onEnableAccessibility: () -> Unit,
    onAbout: () -> Unit
) {
    val isSpeaking = status.contains("تشغيل الصوت") || status.contains("تشغيله") ||
        status.contains("وصل رد MUNYAR") || status.contains("MUNYAR يتحدث الآن")
    val isThinking = status.contains("أجهّز") || status.contains("جارٍ") || status.contains("تجهيز")
    val headline = when {
        !active -> "مساحتك الذكية"
        isSpeaking -> "MUNYAR يتحدث"
        isThinking -> "أفكر وأجهّز الرد"
        else -> "أستمع إليك"
    }
    val subline = when {
        !active -> "تحدث بطبيعتك، ودع الباقي عليّ."
        isSpeaking -> "يمكنك مقاطعتي متى أردت."
        isThinking -> "لحظات وأعود إليك بالصوت."
        else -> "أنا معك… أكمل فكرتك براحتك."
    }

    Box(
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(
                listOf(Color(0xFF101B32), Color(0xFF080F1D), Color(0xFF050912))
            )
        )
    ) {
        Box(
            Modifier.align(Alignment.TopCenter).size(300.dp)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0x333E7BDA), Color.Transparent)
                    )
                )
        )
        Column(
            Modifier.fillMaxSize().navigationBarsPadding().statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BrandHeader(active)
            Spacer(Modifier.height(22.dp))
            Surface(
                color = if (active) Color(0xFF12352F) else Color(0xFF17243A),
                shape = RoundedCornerShape(50.dp),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp, if (active) Aqua.copy(alpha = 0.35f) else ElectricBlue.copy(alpha = 0.25f)
                )
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(7.dp).clip(CircleShape)
                            .background(if (active) Aqua else ElectricBlue)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (active) "جلسة صوتية مباشرة" else "جاهز للانطلاق",
                        color = if (active) Aqua else Ice,
                        fontSize = 11.sp, fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            VoiceOrb(active, inputLevel)
            Spacer(Modifier.height(22.dp))
            Text(
                headline, color = Color.White, fontSize = 27.sp,
                fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(7.dp))
            Text(
                subline, color = if (active) Aqua else SoftText,
                fontSize = 13.sp, lineHeight = 21.sp, textAlign = TextAlign.Center
            )
            if (active && status.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Surface(
                    color = Color(0x66152236),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        status, Modifier.padding(horizontal = 13.dp, vertical = 9.dp)
                            .widthIn(max = 300.dp),
                        color = Ice, fontSize = 11.sp, lineHeight = 17.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onToggle,
                modifier = Modifier.fillMaxWidth().height(62.dp)
                    .shadow(16.dp, RoundedCornerShape(20.dp)),
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (active) Color(0xFFB94F62) else ElectricBlue,
                    contentColor = if (active) Color.White else Color(0xFF07101E)
                )
            ) {
                Icon(
                    if (active) Icons.Default.CallEnd else Icons.Default.Mic,
                    null, modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(11.dp))
                Text(
                    if (active) "إنهاء المحادثة" else "ابدأ المحادثة الصوتية",
                    fontSize = 16.sp, fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(17.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color(0x99111D31),
                shape = RoundedCornerShape(19.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x223D5B82))
            ) {
                Column(Modifier.padding(14.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.GraphicEq, null, tint = Aqua, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("مخرج الصوت", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.weight(1f))
                        Text("اختيار الجهاز", color = SoftText, fontSize = 10.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RouteChoice(
                            label = "السبيكر", icon = Icons.Default.SpeakerPhone, selected = speakerEnabled,
                            modifier = Modifier.weight(1f), onClick = { onSpeakerToggle(true) }
                        )
                        RouteChoice(
                            label = "السماعة", icon = Icons.Default.Headset, selected = !speakerEnabled && !bluetoothEnabled,
                            modifier = Modifier.weight(1f), onClick = { onSpeakerToggle(false) }
                        )
                        RouteChoice(
                            label = "Bluetooth", icon = Icons.Default.Bluetooth, selected = bluetoothEnabled,
                            modifier = Modifier.weight(1f), onClick = onBluetoothClick
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { onMicMuteToggle(!microphoneMuted) },
                        enabled = active,
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (microphoneMuted) Color(0xFFFF9AA8) else Aqua
                        ),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp, if (microphoneMuted) Color(0x88FF7187) else Aqua.copy(alpha = 0.35f)
                        )
                    ) {
                        Icon(
                            if (microphoneMuted) Icons.Default.MicOff else Icons.Default.Mic,
                            contentDescription = null, modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(if (microphoneMuted) "فتح كتم الميكروفون" else "كتم الميكروفون", fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            FeatureStrip()
            Spacer(Modifier.height(12.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = Color(0x99111D31),
                shape = RoundedCornerShape(19.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x334D6FE8))
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, null, tint = Aqua, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("قدرات التحكم بالهاتف", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onEnableAccessibility,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(13.dp)
                    ) {
                        Text("إعداد التحكم بالتطبيقات", color = Ice, fontSize = 12.sp)
                    }
                    Button(
                        onClick = onToggleScreenVision,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (screenVisionActive) Color(0xFF17443F) else Color(0xFF243B58),
                            contentColor = if (screenVisionActive) Aqua else Ice
                        )
                    ) {
                        Text(if (screenVisionActive) "إيقاف رؤية الشاشة" else "تفعيل رؤية الشاشة بموافقة Android", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onToggleOverlay,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(13.dp)
                    ) {
                        Text(if (overlayEnabled) "إخفاء مساعد MUNYAR العائم" else "إظهار مساعد MUNYAR العائم", color = Ice, fontSize = 12.sp)
                    }
                    Text(
                        "التحكم بالتطبيقات ورؤية الشاشة ميزتان اختياريتان. تتطلبان أذونات منفصلة. عند المشاركة قد تُرسل لقطات مصغّرة مؤقتاً إلى Gemini بعد فحص محلي احترازي. لا تفعّلها في التطبيقات البنكية أو صفحات كلمات المرور ورموز التحقق.",
                        color = SoftText, fontSize = 10.sp, lineHeight = 16.sp
                    )
                }
            }
            if (planSteps.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF14263D),
                    shape = RoundedCornerShape(20.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Aqua.copy(alpha = 0.42f))
                ) {
                    Column(
                        Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Lock, null, tint = Aqua, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(7.dp))
                            Text("مراجعة المهمة قبل التنفيذ", color = Aqua, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(planGoal, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        planSteps.forEachIndexed { index, step ->
                            Row(verticalAlignment = Alignment.Top) {
                                Text("${index + 1}", color = Aqua, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(9.dp))
                                Text(step, color = Ice, fontSize = 12.sp, lineHeight = 18.sp)
                            }
                        }
                        Text(planProgress, color = SoftText, fontSize = 11.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onExecutePlan, modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = Aqua, contentColor = Void),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("موافقة وتنفيذ", fontWeight = FontWeight.Bold) }
                            OutlinedButton(
                                onClick = onCancelPlan, modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("إلغاء", color = Ice) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Lock, null, tint = Color(0xFF687B98), modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "خصوصيتك أولاً • محادثة صوتية مباشرة",
                    color = Color(0xFF75849B), fontSize = 10.sp
                )
            }
            Text(
                "حول MUNYAR BRAIN • PhoneDive attribution",
                Modifier.clickable(onClick = onAbout).padding(vertical = 8.dp),
                color = Color(0xFF8EA7C8), fontSize = 10.sp
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun RouteChoice(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.height(42.dp),
        onClick = onClick,
        color = if (selected) Color(0xFF17443F) else Color(0xFF1A2A41),
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp, if (selected) Aqua.copy(alpha = 0.65f) else Color(0x223D5B82)
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = label, tint = if (selected) Aqua else Ice, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                label, color = if (selected) Aqua else Ice,
                fontSize = 9.sp, fontWeight = FontWeight.SemiBold, maxLines = 1
            )
        }
    }
}

@Composable
private fun BrandHeader(active: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(15.dp))
                .background(Brush.linearGradient(listOf(ElectricBlue, Color(0xFF4D6FE8)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Hub, null, tint = Color(0xFF07101E), modifier = Modifier.size(25.dp))
        }
        Spacer(Modifier.width(11.dp))
        Column {
            Text("MUNYAR", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Black, letterSpacing = 2.1.sp)
            Text("B R A I N", color = Aqua, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.2.sp)
        }
        Spacer(Modifier.weight(1f))
        Column(horizontalAlignment = Alignment.End) {
            Text("VOICE FIRST", color = Ice, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp)
            Text(if (active) "متصل الآن" else "جاهز لك", color = SoftText, fontSize = 10.sp)
        }
    }
}

@Composable
private fun VoiceOrb(active: Boolean, inputLevel: Float) {
    val transition = rememberInfiniteTransition(label = "munyar-orb")
    val pulse by transition.animateFloat(
        initialValue = 0.96f, targetValue = if (active) 1.08f + inputLevel * 0.07f else 1.025f,
        animationSpec = infiniteRepeatable(tween(if (active) 850 else 1900), RepeatMode.Reverse),
        label = "orb-pulse"
    )
    val ringAlpha by transition.animateFloat(
        initialValue = 0.24f, targetValue = if (active) (0.48f + inputLevel * 0.38f).coerceAtMost(0.9f) else 0.38f,
        animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse), label = "ring-alpha"
    )

    Box(Modifier.size(236.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.size(226.dp).graphicsLayer(scaleX = pulse, scaleY = pulse)
            .border(1.dp, Aqua.copy(alpha = ringAlpha), CircleShape))
        Box(Modifier.size(184.dp).graphicsLayer(scaleX = 1.02f / pulse, scaleY = 1.02f / pulse)
            .border(1.dp, ElectricBlue.copy(alpha = ringAlpha * 0.8f), CircleShape))
        Box(
            Modifier.size(148.dp).shadow(28.dp, CircleShape).clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFFB6D7FF), Color(0xFF6898F2), Color(0xFF284D9A)))),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (active) Icons.Default.GraphicEq else Icons.Default.Hub, null,
                tint = Color(0xFF07101E), modifier = Modifier.size(64.dp)
            )
        }
        if (active) {
            Surface(
                Modifier.align(Alignment.BottomCenter), color = Color(0xFF102A35), shape = RoundedCornerShape(20.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x665DE4D0))
            ) {
                Text("●  LIVE", Modifier.padding(horizontal = 13.dp, vertical = 5.dp), color = Aqua,
                    fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            }
        }
    }
}

@Composable
private fun FeatureStrip() {
    Row(
        Modifier.fillMaxWidth().widthIn(max = 340.dp).clip(RoundedCornerShape(18.dp))
            .background(Color(0x99111D31)).border(1.dp, Color(0x222D496C), RoundedCornerShape(18.dp))
            .padding(horizontal = 8.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically
    ) {
        FeatureLabel("حوار طبيعي", "صوت ↔ صوت")
        Box(Modifier.width(1.dp).height(28.dp).background(Color(0x334D6484)))
        FeatureLabel("ذاكرة مشتركة", "تعلّم بالصوت")
        Box(Modifier.width(1.dp).height(28.dp).background(Color(0x334D6484)))
        FeatureLabel("مقاطعة فورية", "تفاعل مباشر")
    }
}

@Composable
private fun FeatureLabel(title: String, subtitle: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(3.dp))
        Text(subtitle, color = SoftText, fontSize = 9.sp)
    }
}

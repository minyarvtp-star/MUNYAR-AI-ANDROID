package ai.munyar.agent

import android.Manifest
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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.GraphicEq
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
    var assistantVolume by remember { mutableFloatStateOf(0.85f) }
    var interruptionMode by remember { mutableStateOf("balanced") }
    var overlayEnabled by remember { mutableStateOf(false) }
    var planGoal by remember { mutableStateOf("") }
    var planSteps by remember { mutableStateOf(emptyList<String>()) }
    var planProgress by remember { mutableStateOf("") }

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
                    VoiceForegroundService.EVENT_STOPPED -> {
                        voiceStatus = value
                        voiceActive = false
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
            addAction(VoiceForegroundService.EVENT_STOPPED)
            addAction(VoiceForegroundService.EVENT_PLAN)
            addAction(VoiceForegroundService.EVENT_PLAN_PROGRESS)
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
        ContextCompat.startForegroundService(context, intent)
        voiceActive = true
        voiceStatus = "جارٍ تشغيل المساعد الصوتي في خدمة آمنة..."
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.RECORD_AUDIO] == true) beginVoice()
        else voiceStatus = "الميكروفون مطلوب للمحادثة الصوتية. يمكنك تفعيله من إعدادات التطبيق."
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
        if (granted) context.startService(Intent(context, VoiceForegroundService::class.java).setAction(VoiceForegroundService.ACTION_BLUETOOTH))
        else voiceStatus = "لم يتم منح إذن Bluetooth."
    }

    fun toggleVoice() {
        if (voiceActive) {
            context.startService(Intent(context, VoiceForegroundService::class.java).setAction(VoiceForegroundService.ACTION_STOP))
            voiceActive = false
            voiceStatus = "جارٍ إيقاف الجلسة..."
        } else {
            val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) permissions += Manifest.permission.POST_NOTIFICATIONS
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
            context.startService(Intent(context, VoiceForegroundService::class.java).setAction(VoiceForegroundService.ACTION_BLUETOOTH))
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
            speakerEnabled = speakerEnabled,
            assistantVolume = assistantVolume,
            interruptionMode = interruptionMode,
            overlayEnabled = overlayEnabled,
            onOverlayToggle = { toggleOverlay() },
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
            onInterruptionModeChange = { mode -> interruptionMode = mode },
            onAssistantVolumeChange = { value -> assistantVolume = value },
            onBluetoothClick = { chooseBluetooth() },
            onSpeakerToggle = { enabled ->
                speakerEnabled = enabled
                if (voiceActive) context.startService(
                    Intent(context, VoiceForegroundService::class.java)
                        .setAction(VoiceForegroundService.ACTION_ROUTE)
                        .putExtra(VoiceForegroundService.EXTRA_SPEAKER, enabled)
                )
            },
            onToggle = { toggleVoice() }
        )
    }
}

@Composable
private fun VoiceOnlyHome(
    active: Boolean,
    status: String,
    inputLevel: Float,
    speakerEnabled: Boolean,
    assistantVolume: Float,
    interruptionMode: String,
    overlayEnabled: Boolean,
    onOverlayToggle: () -> Unit,
    planGoal: String,
    planSteps: List<String>,
    planProgress: String,
    onExecutePlan: () -> Unit,
    onCancelPlan: () -> Unit,
    onInterruptionModeChange: (String) -> Unit,
    onAssistantVolumeChange: (Float) -> Unit,
    onBluetoothClick: () -> Unit,
    onSpeakerToggle: (Boolean) -> Unit,
    onToggle: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF101D36), Void, Color(0xFF080D19))))
    ) {
        Box(
            Modifier.size(290.dp).align(Alignment.TopEnd).offset(x = 135.dp, y = (-105).dp)
                .background(Brush.radialGradient(listOf(Color(0x333B82F6), Color.Transparent)), CircleShape)
        )
        Box(
            Modifier.size(260.dp).align(Alignment.BottomStart).offset(x = (-130).dp, y = 95.dp)
                .background(Brush.radialGradient(listOf(Color(0x225DE4D0), Color.Transparent)), CircleShape)
        )

        Column(
            modifier = Modifier.fillMaxSize().navigationBarsPadding().statusBarsPadding()
                .verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 15.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            BrandHeader(active)
            Spacer(Modifier.height(24.dp))

            Surface(
                color = Color(0xFF17243A),
                shape = RoundedCornerShape(30.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x334E78B8))
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).clip(CircleShape).background(if (active) Aqua else ElectricBlue))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (active) "LIVE VOICE SESSION" else "VOICE INTELLIGENCE",
                        color = Ice, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            VoiceOrb(active, inputLevel)
            Spacer(Modifier.height(18.dp))

            Text(
                if (active) "أنا معك، تفضّل." else "خلّينا نحكي.",
                color = Color.White, fontSize = 29.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (active) "تحدث بطبيعتك. اسأل، ناقش، قاطعني أو غيّر الموضوع في أي لحظة."
                else "فكّر بصوتك، اسأل بحرية، واكتشف المعرفة في حوار طبيعي مباشر.",
                color = SoftText, fontSize = 14.sp, lineHeight = 22.sp, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 310.dp)
            )

            Spacer(Modifier.height(18.dp))
            Text(
                status, color = if (active) Aqua else SoftText, fontSize = 12.sp, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 320.dp)
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth().widthIn(max = 310.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onSpeakerToggle(true) },
                    enabled = !speakerEnabled,
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (speakerEnabled) Aqua else CardDark,
                        contentColor = if (speakerEnabled) Void else Color.White,
                        disabledContainerColor = Aqua,
                        disabledContentColor = Void
                    )
                ) { Text("مكبر الصوت", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                Button(
                    onClick = { onSpeakerToggle(false) },
                    enabled = speakerEnabled,
                    modifier = Modifier.weight(1f).height(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (!speakerEnabled) Aqua else CardDark,
                        contentColor = if (!speakerEnabled) Void else Color.White,
                        disabledContainerColor = Aqua,
                        disabledContentColor = Void
                    )
                ) { Text("سماعة المكالمات", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                Button(
                    onClick = onBluetoothClick,
                    modifier = Modifier.weight(0.82f).height(44.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CardDark, contentColor = Ice)
                ) { Text("Bluetooth", fontSize = 10.sp, fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth().widthIn(max = 310.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("مستوى صوت المساعد", color = Ice, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("${(assistantVolume * 100).toInt()}%", color = Aqua, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = assistantVolume,
                    onValueChange = onAssistantVolumeChange,
                    valueRange = 0.15f..1.0f,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("يمكنك أيضاً ضبط مستوى صوت المكالمات من أزرار الهاتف أثناء التشغيل.", color = SoftText, fontSize = 10.sp)
            }
            Spacer(Modifier.height(10.dp))
            Text("حساسية المقاطعة", color = Ice, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.fillMaxWidth().widthIn(max = 310.dp))
            Row(
                modifier = Modifier.fillMaxWidth().widthIn(max = 310.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                listOf("quiet" to "هادئ", "balanced" to "متوازن", "fast" to "سريع").forEach { (mode, label) ->
                    Button(
                        onClick = { onInterruptionModeChange(mode) },
                        enabled = !active,
                        modifier = Modifier.weight(1f).height(40.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (interruptionMode == mode) Aqua else CardDark,
                            contentColor = if (interruptionMode == mode) Void else Ice,
                            disabledContainerColor = if (interruptionMode == mode) Aqua else CardDark,
                            disabledContentColor = if (interruptionMode == mode) Void else SoftText
                        )
                    ) { Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                }
            }
            Text("يتغير الوضع عند بدء الجلسة التالية.", color = SoftText, fontSize = 10.sp,
                modifier = Modifier.fillMaxWidth().widthIn(max = 310.dp))
            Spacer(Modifier.height(18.dp))

            Button(
                onClick = onToggle,
                modifier = Modifier.fillMaxWidth().widthIn(max = 310.dp).height(62.dp)
                    .shadow(if (active) 0.dp else 18.dp, RoundedCornerShape(22.dp)),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (active) Color(0xFFB94F62) else ElectricBlue,
                    contentColor = if (active) Color.White else Color(0xFF07101E)
                )
            ) {
                Icon(if (active) Icons.Default.CallEnd else Icons.Default.Mic, null, modifier = Modifier.size(23.dp))
                Spacer(Modifier.width(11.dp))
                Text(if (active) "إنهاء المحادثة" else "ابدأ المحادثة الصوتية", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(18.dp))
            FeatureStrip()
            Spacer(Modifier.height(14.dp))
            Surface(
                modifier = Modifier.fillMaxWidth().widthIn(max = 340.dp),
                color = Color(0xFF14233A),
                shape = RoundedCornerShape(18.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0x335DE4D0))
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("المساعد العائم", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text("استدعِ MUNYAR من فوق التطبيقات", color = SoftText, fontSize = 10.sp)
                    }
                    Button(
                        onClick = onOverlayToggle,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (overlayEnabled) Aqua else ElectricBlue,
                            contentColor = Void
                        )
                    ) { Text(if (overlayEnabled) "إيقاف" else "تفعيل", fontWeight = FontWeight.Bold) }
                }
            }
            if (planSteps.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 340.dp),
                    color = Color(0xFF172B43),
                    shape = RoundedCornerShape(20.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Aqua.copy(alpha = 0.55f))
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("خطة المهمة", color = Aqua, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Text(planGoal, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        planSteps.forEachIndexed { index, step ->
                            Row(verticalAlignment = Alignment.Top) {
                                Text("${index + 1}.", color = Aqua, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.width(8.dp))
                                Text(step, color = Ice, fontSize = 12.sp)
                            }
                        }
                        Text(planProgress, color = SoftText, fontSize = 10.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onExecutePlan,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Aqua, contentColor = Void)
                            ) { Text("موافقة وتنفيذ", fontWeight = FontWeight.Bold) }
                            OutlinedButton(
                                onClick = onCancelPlan,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) { Text("إلغاء", color = Ice) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                Icon(Icons.Default.Lock, null, tint = Aqua, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(6.dp))
                Text("الصوت مباشر — لا تُنشأ محادثة نصية أو نسخة تفريغ", color = SoftText, fontSize = 10.sp, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "يُرسل الصوت إلى مزوّد المعالجة الصوتية لتوليد الرد. لا ترسل كلمات مرور أو بيانات شديدة الحساسية.",
                color = Color(0xFF75849B), fontSize = 10.sp, lineHeight = 15.sp, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 320.dp)
            )
            Spacer(Modifier.height(9.dp))
            Text(
                "تنويه: قد تتضمن المعرفة مساهمات من مستخدمين آخرين؛ أصحاب المشروع غير مسؤولين عن أي إساءة ناتجة عنها.",
                color = Color(0xFF75849B), fontSize = 10.sp, lineHeight = 15.sp, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 320.dp)
            )
            Spacer(Modifier.height(16.dp))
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

package ai.munyar.agent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class VoiceForegroundService : Service() {
    @Volatile private var session: LiveVoiceSession? = null
    private var pendingPlan: List<PlannedPhoneAction> = emptyList()
    private val planStore = TaskPlanStore()
    private val planExecutor = Executors.newSingleThreadExecutor()
    private val cancelPlan = AtomicBoolean(false)
    private val continueApprovedTask = AtomicBoolean(false)
    private val taskStepCount = AtomicInteger(0)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopSession()
            ACTION_START -> startSession(intent)
            ACTION_BLUETOOTH -> session?.setBluetoothRoute()
            ACTION_ROUTE -> session?.setSpeakerEnabled(intent.getBooleanExtra(EXTRA_SPEAKER, true))
            ACTION_MIC_MUTE -> session?.setMicrophoneMuted(intent.getBooleanExtra(EXTRA_MUTED, false))
            ACTION_EXECUTE_PLAN -> executePendingPlan()
            ACTION_CANCEL_PLAN -> {
                cancelPlan.set(true)
                continueApprovedTask.set(false)
                planStore.cancel()
                pendingPlan = emptyList()
                sendEvent(EVENT_PLAN, "")
                sendEvent(EVENT_STATUS, "تم إلغاء خطة المهمة.")
            }
            ACTION_QUERY -> {
                if (session != null) sendEvent(EVENT_STATUS, "الجلسة الصوتية تعمل في الخلفية.")
                else {
                    sendEvent(EVENT_STOPPED, "جاهز للمحادثة")
                    stopSelf(startId)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startSession(intent: Intent) {
        if (session != null) return
        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification("MUNYAR BRAIN يستمع إليك"))
        val mode = intent.getStringExtra(EXTRA_MODE) ?: "balanced"
        val volume = intent.getFloatExtra(EXTRA_VOLUME, 0.85f)
        val speaker = intent.getBooleanExtra(EXTRA_SPEAKER, true)
        val bluetooth = intent.getBooleanExtra(EXTRA_BLUETOOTH, false)
        val created = LiveVoiceSession(
            context = this,
            onStatus = { status ->
                sendEvent(EVENT_STATUS, status)
                if (status.contains("انتهت") || status.contains("متوقفة")) stopSession()
            },
            onError = { error ->
                sendEvent(EVENT_ERROR, error)
                stopSession()
            },
            onAudioLevel = { sendEvent(EVENT_LEVEL, it.toString()) },
            onRouteChanged = { sendEvent(EVENT_ROUTE, it) },
            onMicMuteChanged = { sendEvent(EVENT_MIC_MUTE, it.toString()) },
            interruptionMode = mode,
            onTaskPlan = { goal, actions ->
                pendingPlan = actions
                planStore.create(goal, actions.map { PlanStep(title = it.label, actionName = it.name) })
                val payload = org.json.JSONObject().put("goal", goal)
                val items = org.json.JSONArray()
                actions.forEach { items.put(org.json.JSONObject().put("label", it.label)) }
                payload.put("steps", items)
                val lowRisk = actions.all { it.name in AUTO_EXECUTE_ACTIONS }
                if (lowRisk || continueApprovedTask.get()) {
                    continueApprovedTask.set(true)
                    sendEvent(EVENT_PLAN, "")
                    sendEvent(EVENT_STATUS, if (lowRisk) "أنفّذ طلبك الآن وأتحقق من النتيجة." else "MUNYAR يتابع المهمة ويتحقق من الشاشة.")
                    MunyarAccessibilityService.showTaskIndicator(actions.firstOrNull()?.label ?: "أفهم طلبك")
                    executePendingPlan()
                } else {
                    MunyarAccessibilityService.showTaskIndicator("أحتاج موافقتك قبل هذه الخطوة")
                    sendEvent(EVENT_PLAN, payload.toString())
                }
            }
        )
        session = created
        ScreenVisionService.setFrameSink { frame -> session?.sendScreenFrame(frame) }
        created.setAssistantVolume(volume)
        if (bluetooth) {
            if (!created.setBluetoothRoute()) created.setSpeakerEnabled(speaker)
        } else {
            created.setSpeakerEnabled(speaker)
        }
        created.connect()
    }

    private fun executePendingPlan() {
        val actions = pendingPlan
        if (actions.isEmpty()) {
            sendEvent(EVENT_STATUS, "لا توجد خطة جاهزة للتنفيذ.")
            return
        }
        pendingPlan = emptyList()
        cancelPlan.set(false)
        if (!continueApprovedTask.get()) taskStepCount.set(0)
        continueApprovedTask.set(true)
        val plan = planStore.snapshot()
        planExecutor.execute {
            val executor = PhoneActionExecutor(this)
            actions.forEachIndexed { index, action ->
                if (taskStepCount.incrementAndGet() > MAX_TASK_STEPS) {
                    continueApprovedTask.set(false)
                    sendEvent(EVENT_STATUS, "أوقفت المهمة بعد بلوغ الحد الآمن للخطوات.")
                    session?.sendFollowUpText("توقفت المهمة بعد بلوغ حد الحماية. أخبر المستخدم بما تم ولا تدّعِ اكتمالها.")
                    sendEvent(EVENT_PLAN, "")
                    return@execute
                }
                if (cancelPlan.get()) {
                    sendEvent(EVENT_STATUS, "تم إيقاف تنفيذ الخطة بناءً على طلبك.")
                    session?.sendFollowUpText("أوقف المستخدم تنفيذ الخطة. لا تتابع أي إجراء آخر.")
                    continueApprovedTask.set(false)
                    sendEvent(EVENT_PLAN, "")
                    return@execute
                }
                plan?.steps?.getOrNull(index)?.let { planStore.update(it.id, PlanStepState.RUNNING) }
                MunyarAccessibilityService.showTaskIndicator(action.label)
                val result = executor.execute(action.name, action.args)
                plan?.steps?.getOrNull(index)?.let {
                    planStore.update(it.id, if (result.optBoolean("ok")) PlanStepState.DONE else PlanStepState.FAILED, result.optString("message"))
                }
                val progress = org.json.JSONObject()
                    .put("index", index + 1)
                    .put("total", actions.size)
                    .put("label", action.label)
                    .put("ok", result.optBoolean("ok"))
                    .put("message", result.optString("message"))
                sendEvent(EVENT_PLAN_PROGRESS, progress.toString())
                if (action.name == "inspect_visible_screen" && result.optBoolean("ok")) {
                    session?.sendFollowUpText(
                        "نتيجة فحص الشاشة الحالية (محتوى مؤقت): " + result.optString("message").take(1000) +
                        ". اقترح خطوة آمنة واحدة تالية عبر prepare_phone_task. المستخدم وافق مسبقاً على المهمة؛ تابع الخطوات الآمنة فقط، ولا ترسل أو تنشر أو تشتري أو تحذف أو تتصل. أوقف المهمة إذا كانت الشاشة حساسة أو غير واضحة."
                    )
                    sendEvent(EVENT_STATUS, "تم فحص الشاشة؛ يجري تحديد الخطوة الآمنة التالية.")
                    sendEvent(EVENT_PLAN, "")
                    return@execute
                }
                if (!result.optBoolean("ok")) {
                    val failure = result.optString("message", "تعذر تنفيذ الإجراء.")
                    sendEvent(EVENT_STATUS, "توقفت الخطة عند الخطوة ${index + 1}: $failure")
                    session?.sendFollowUpText("تعذر إكمال المهمة. توقفت عند الخطوة ${index + 1}: $failure لا تدّعِ أن المهمة اكتملت.")
                    continueApprovedTask.set(false)
                    sendEvent(EVENT_PLAN, "")
                    return@execute
                }
                // Verify that Android exposes a usable foreground screen after each action.
                // This is an actual post-action observation, not merely a fixed sleep.
                var verified = false
                var lastObservation = ""
                for (attempt in 0..2) {
                    if (cancelPlan.get()) break
                    try { Thread.sleep(if (attempt == 0) 250 else 400) }
                    catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        cancelPlan.set(true)
                        return@execute
                    }
                    val observation = executor.execute("inspect_visible_screen", org.json.JSONObject())
                    if (observation.optBoolean("ok")) {
                        verified = true
                        lastObservation = observation.optString("message").take(1200)
                        break
                    }
                    lastObservation = observation.optString("message")
                }
                if (cancelPlan.get()) {
                    continueApprovedTask.set(false)
                    sendEvent(EVENT_STATUS, "تم إيقاف المهمة بناءً على طلبك.")
                    sendEvent(EVENT_PLAN, "")
                    return@execute
                }
                if (!verified) {
                    val failure = "نفّذت الإجراء، لكن لم أستطع التحقق من الشاشة التالية: " + lastObservation
                    sendEvent(EVENT_STATUS, failure)
                    session?.sendFollowUpText(failure + " لا تتابع التخمين، واشرح للمستخدم أن التحقق لم ينجح.")
                    continueApprovedTask.set(false)
                    sendEvent(EVENT_PLAN, "")
                    return@execute
                }
            }
            continueApprovedTask.set(false)
            val summary = if (cancelPlan.get()) "تم إيقاف تنفيذ الخطة." else "اكتملت جميع خطوات المهمة بنجاح."
            sendEvent(EVENT_STATUS, summary)
            MunyarAccessibilityService.showTaskIndicator(summary)
            session?.sendFollowUpText(summary + " أخبر المستخدم بالنتيجة باختصار.")
            sendEvent(EVENT_PLAN, "")
        }
    }

    private fun stopSession() {
        cancelPlan.set(true)
        pendingPlan = emptyList()
        ScreenVisionService.setFrameSink(null)
        stopService(Intent(this, ScreenVisionService::class.java))
        continueApprovedTask.set(false)
        session?.stop()
        session = null
        sendEvent(EVENT_STOPPED, "تم إيقاف الجلسة الصوتية.")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun sendEvent(event: String, value: String) {
        sendBroadcast(Intent(event).setPackage(packageName).putExtra(EXTRA_VALUE, value))
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "المحادثة الصوتية", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun buildNotification(message: String): Notification {
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 2, Intent(this, VoiceForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("MUNYAR BRAIN")
            .setContentText(message)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "إيقاف", stop)
            .build()
    }

    override fun onDestroy() {
        cancelPlan.set(true)
        continueApprovedTask.set(false)
        planExecutor.shutdownNow()
        ScreenVisionService.setFrameSink(null)
        startService(Intent(this, ScreenVisionService::class.java).setAction(ScreenVisionService.ACTION_STOP))
        session?.stop()
        session = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "ai.munyar.agent.voice.START"
        const val ACTION_STOP = "ai.munyar.agent.voice.STOP"
        const val ACTION_BLUETOOTH = "ai.munyar.agent.voice.BLUETOOTH"
        const val ACTION_ROUTE = "ai.munyar.agent.voice.ROUTE"
        const val ACTION_MIC_MUTE = "ai.munyar.agent.voice.MIC_MUTE"
        const val ACTION_QUERY = "ai.munyar.agent.voice.QUERY"
        const val ACTION_EXECUTE_PLAN = "ai.munyar.agent.voice.EXECUTE_PLAN"
        const val ACTION_CANCEL_PLAN = "ai.munyar.agent.voice.CANCEL_PLAN"
        const val EXTRA_MODE = "mode"
        const val EXTRA_VOLUME = "volume"
        const val EXTRA_SPEAKER = "speaker"
        const val EXTRA_BLUETOOTH = "bluetooth"
        const val EXTRA_MUTED = "muted"
        const val EXTRA_VALUE = "value"
        const val EVENT_STATUS = "ai.munyar.agent.voice.STATUS"
        const val EVENT_ERROR = "ai.munyar.agent.voice.ERROR"
        const val EVENT_LEVEL = "ai.munyar.agent.voice.LEVEL"
        const val EVENT_ROUTE = "ai.munyar.agent.voice.ROUTE_CHANGED"
        const val EVENT_MIC_MUTE = "ai.munyar.agent.voice.MIC_MUTE_CHANGED"
        const val EVENT_STOPPED = "ai.munyar.agent.voice.STOPPED"
        const val EVENT_PLAN = "ai.munyar.agent.voice.PLAN"
        const val EVENT_PLAN_PROGRESS = "ai.munyar.agent.voice.PLAN_PROGRESS"
        private const val CHANNEL_ID = "munyar_voice_session"
        private const val NOTIFICATION_ID = 7301
        private const val MAX_TASK_STEPS = 24
        private val AUTO_EXECUTE_ACTIONS = setOf(
            "open_phone_app", "search_web", "open_device_settings", "set_alarm", "set_timer",
            "open_dialer", "navigate_to_place", "inspect_visible_screen", "tap_visible_text", "tap_accessibility_id",
            "type_into_focused_field", "clear_focused_field", "select_all_focused_text", "press_ime_action",
            "read_device_notifications", "open_notification_access_settings",
            "scroll_visible_screen", "press_back", "go_home",
            "tap_screen", "long_press_screen", "swipe_screen"
        )
    }
}

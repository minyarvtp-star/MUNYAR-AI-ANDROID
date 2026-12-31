package ai.munyar.agent

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Handler
import android.os.Looper
import android.util.Base64
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt
import kotlin.math.pow

/**
 * Native speech-to-speech session. Microphone PCM is streamed directly to the
 * live model; no speech recognizer or transcript is created or persisted.
 */
class LiveVoiceSession(
    context: Context,
    private val onStatus: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val onAudioLevel: (Float) -> Unit = {},
    private val interruptionMode: String = "balanced",
    private val onTaskPlan: (String, List<PlannedPhoneAction>) -> Unit = { _, _ -> },
    private val onRouteChanged: (String) -> Unit = {},
    private val onMicMuteChanged: (Boolean) -> Unit = {}
) {
    private val main = Handler(Looper.getMainLooper())
    private val appContext = context.applicationContext
    private val routeController: AudioRouteController = AudioRouteController(context) { route ->
        if ((route.startsWith("المخرج النشط:") && route.contains("Bluetooth", ignoreCase = true)) ||
            route.startsWith("تم تأكيد اتصال سماعة Bluetooth")) {
            bluetoothEnabled = true
            speakerEnabled = false
        } else if (route.startsWith("المخرج النشط:") && route.contains("مكبر الهاتف")) {
            bluetoothEnabled = false
            speakerEnabled = true
        } else if (route.startsWith("المخرج النشط:") && route.contains("سماعة الأذن")) {
            bluetoothEnabled = false
            speakerEnabled = false
        } else if (route.contains("Bluetooth", ignoreCase = true) &&
            (route.contains("لم يؤكد") || route.contains("تعذر") || route.contains("انقطع") || route.contains("رفض Android"))) {
            bluetoothEnabled = false
            speakerEnabled = true
            routeController.selectSpeaker()
        }
        recorder?.let(::configureAudioEffects)
        applyAssistantVolume()
        postStatus(route)
        main.post { if (running.get()) onRouteChanged(route) }
    }
    private val client = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .connectTimeout(75, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val playback = Executors.newSingleThreadExecutor()
    private val playbackQueue = ArrayBlockingQueue<ByteArray>(64)
    private val playbackWorkerStarted = AtomicBoolean(false)
    private val running = AtomicBoolean(false)
    @Volatile private var ready = false
    @Volatile private var setupWatchdog: Runnable? = null
    @Volatile private var socket: WebSocket? = null
    @Volatile private var recorder: AudioRecord? = null
    @Volatile private var player: AudioTrack? = null
    @Volatile private var captureThread: Thread? = null
    @Volatile private var echoCanceler: AcousticEchoCanceler? = null
    @Volatile private var noiseSuppressor: NoiseSuppressor? = null
    @Volatile private var automaticGainControl: AutomaticGainControl? = null
    private val audioEffectsLock = Any()
    @Volatile private var echoCancellationActive = false
    @Volatile private var speakerEnabled = true
    @Volatile private var bluetoothEnabled = false
    @Volatile private var microphoneMuted = false
    private val firstOutputChunkReceived = AtomicBoolean(false)
    private val firstOutputPcmPlayed = AtomicBoolean(false)
    @Volatile private var requestedAssistantVolume = 0.55f
    @Volatile private var assistantVolume = 0.55f
    private var outputRmsEnvelope = 0.12

    /** Send a single user-consented, bounded screen frame as transient visual context. */
    fun sendScreenFrame(jpeg: ByteArray): Boolean {
        if (!running.get() || !ready || jpeg.isEmpty() || jpeg.size > 340_000) return false
        val encoded = Base64.encodeToString(jpeg, Base64.NO_WRAP)
        val payload = JSONObject().put(
            "realtimeInput",
            JSONObject().put("video", JSONObject().put("mimeType", "image/jpeg").put("data", encoded))
        )
        return socket?.send(payload.toString()) == true
    }

    fun setSpeakerEnabled(enabled: Boolean) {
        val selected = if (enabled) routeController.selectSpeaker() else routeController.selectEarpiece()
        if (selected) {
            speakerEnabled = enabled
            bluetoothEnabled = false
            recorder?.let(::configureAudioEffects)
            applyAssistantVolume()
        } else postStatus("تعذر اختيار المخرج المطلوب؛ تحقق من توصيل الجهاز الصوتي.")
    }

    fun setBluetoothRoute(): Boolean {
        val selected = routeController.selectBluetooth()
        if (selected) {
            bluetoothEnabled = true
            speakerEnabled = false
            recorder?.let(::configureAudioEffects)
            applyAssistantVolume()
        } else {
            postStatus("لم يتم العثور على سماعة Bluetooth متوافقة أو تعذر تفعيلها.")
        }
        return selected
    }

    fun setAssistantVolume(volume: Float) {
        requestedAssistantVolume = volume.coerceIn(0.15f, 1.0f)
        applyAssistantVolume()
    }

    private fun applyAssistantVolume() {
        val routeLimit = if (speakerEnabled) {
            if (echoCancellationActive) 0.52f else 0.42f
        } else 1.0f
        assistantVolume = requestedAssistantVolume.coerceAtMost(routeLimit)
        runCatching { player?.setVolume(assistantVolume) }
    }

    /** Rebuild route-sensitive audio effects after speaker/earpiece/Bluetooth changes. */
    private fun configureAudioEffects(record: AudioRecord) {
        synchronized(audioEffectsLock) {
            runCatching { echoCanceler?.release() }
            runCatching { noiseSuppressor?.release() }
            runCatching { automaticGainControl?.release() }
            echoCanceler = if (AcousticEchoCanceler.isAvailable()) runCatching {
                AcousticEchoCanceler.create(record.audioSessionId)?.apply { enabled = true }
            }.getOrNull() else null
            echoCancellationActive = echoCanceler?.enabled == true
            noiseSuppressor = if (NoiseSuppressor.isAvailable()) runCatching {
                NoiseSuppressor.create(record.audioSessionId)?.apply { enabled = true }
            }.getOrNull() else null
            // AGC is disabled on the built-in speaker to avoid lifting residual echo.
            automaticGainControl = if (!speakerEnabled && AutomaticGainControl.isAvailable()) runCatching {
                AutomaticGainControl.create(record.audioSessionId)?.apply { enabled = true }
            }.getOrNull() else null
            if (speakerEnabled && !echoCancellationActive) {
                postStatus("تنبيه صوتي: إلغاء الصدى غير متاح؛ خُفّض مستوى مكبر الصوت لتقليل رجوع الصوت.")
            }
            applyAssistantVolume()
        }
    }

    /** App-local microphone mute: keeps the live stream clock stable while sending silence. */
    fun setMicrophoneMuted(muted: Boolean) {
        microphoneMuted = muted
        main.post {
            onMicMuteChanged(muted)
            if (muted) onAudioLevel(0f)
            onStatus(if (muted) "الميكروفون مكتوم؛ اضغط فتح الكتم للمتابعة." else "تم فتح كتم الميكروفون؛ يمكنك التحدث.")
        }
    }

    fun connect() {
        if (running.get()) return
        running.set(true)
        postStatus("جارٍ الاتصال بالمحادثة الصوتية...")
        val base = BuildConfig.MUNYAR_API_BASE_URL.trimEnd('/')
            .replaceFirst("https://", "wss://")
            .replaceFirst("http://", "ws://")
        val mode = interruptionMode.takeIf { it in setOf("quiet", "balanced", "fast") } ?: "balanced"
        val request = Request.Builder().url("$base/v1/live?mode=$mode").build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                postStatus("تم الاتصال بالخادم؛ أنتظر تأكيد جاهزية محرك الصوت...")
                val watchdog = Runnable {
                    if (running.get() && !ready) {
                        postError("اتصل التطبيق بالخادم، لكن محرك الصوت لم يكتمل تجهيزه خلال المهلة. أعد المحاولة، وإذا تكررت المشكلة فالمطلوب فحص اتصال Gemini على الخادم.")
                        webSocket.close(1011, "client_setup_timeout")
                        stopInternal()
                    }
                }
                setupWatchdog = watchdog
                main.postDelayed(watchdog, 15_000)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleServerMessage(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                // Be defensive: some WebSocket proxies may mislabel JSON as binary.
                // Gemini Live control and audio payloads are JSON, so decode either frame type.
                val payload = bytes.utf8()
                if (payload.startsWith("{")) {
                    handleServerMessage(payload)
                } else {
                    postError("وصلت رسالة غير مفهومة من خادم الصوت. أعد المحاولة.")
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                stopInternal()
                postError("تعذر تشغيل المحادثة الصوتية. تحقق من اتصال الإنترنت وإعداد خدمة الصوت.")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                val wasReady = ready
                val wasRunning = running.get()
                setupWatchdog?.let { main.removeCallbacks(it) }
                setupWatchdog = null
                stopInternal()
                if (!wasReady && wasRunning) {
                    postError("أُغلق اتصال محرك الصوت قبل أن يصبح جاهزاً (رمز $code). أعد المحاولة؛ إذا تكرر ذلك فالمشكلة في تهيئة الخدمة الخلفية.")
                } else {
                    postStatus("انتهت المحادثة الصوتية.")
                }
            }
        })
    }

    private fun handleServerMessage(raw: String) {
        if (!running.get()) return
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return
        val toolCalls = root.optJSONObject("toolCall")?.optJSONArray("functionCalls")
        if (toolCalls != null && toolCalls.length() > 0) {
            // A plan request takes precedence over every other tool in the same provider event.
            // Payment and purchase screens are blocked by the accessibility executor; ordinary actions execute directly.
            val planCall = (0 until toolCalls.length()).mapNotNull { toolCalls.optJSONObject(it) }
                .firstOrNull { it.optString("name") == "prepare_phone_task" }
            if (planCall != null) {
                val responses = org.json.JSONArray()
                for (callIndex in 0 until toolCalls.length()) {
                    val call = toolCalls.optJSONObject(callIndex) ?: continue
                    val callName = call.optString("name")
                    val callId = call.optString("id")
                    if (callName != "prepare_phone_task") {
                        responses.put(JSONObject().put("id", callId).put("name", callName)
                            .put("response", JSONObject().put("ok", false)
                                .put("error", "conflicting_tool_batch")
                                .put("message", "أرسل النموذج أكثر من إجراء في الطلب نفسه؛ لم يُنفّذ أي إجراء. أعد طلب المهمة بشكل منفصل.")))
                        continue
                    }
                    val args = call.optJSONObject("args") ?: JSONObject()
                    val goal = args.optString("goal").trim().take(240)
                    val rawSteps = args.optJSONArray("steps")
                    val actions = mutableListOf<PlannedPhoneAction>()
                    if (goal.isNotBlank() && rawSteps != null && rawSteps.length() == 1) {
                        for (stepIndex in 0 until rawSteps.length()) {
                            val step = rawSteps.optJSONObject(stepIndex) ?: continue
                            val actionName = step.optString("action")
                            val actionArgs = JSONObject()
                            val label = when (actionName) {
                                "open_phone_app" -> {
                                    actionArgs.put("app_name", step.optString("app_name"))
                                    "فتح ${step.optString("app_name")}".take(100)
                                }
                                "search_web" -> {
                                    actionArgs.put("query", step.optString("query"))
                                    "البحث عن ${step.optString("query")}".take(100)
                                }
                                "open_device_settings" -> "فتح إعدادات الهاتف"
                                "set_alarm" -> {
                                    actionArgs.put("hour", step.optInt("hour", -1))
                                    actionArgs.put("minute", step.optInt("minute", -1))
                                    actionArgs.put("label", step.optString("label"))
                                    "ضبط منبه الساعة ${step.optInt("hour", -1)}:${step.optInt("minute", -1)}"
                                }
                                "set_timer" -> {
                                    actionArgs.put("duration_seconds", step.optInt("duration_seconds", -1))
                                    actionArgs.put("label", step.optString("label"))
                                    "ضبط مؤقت لمدة ${step.optInt("duration_seconds", -1)} ثانية"
                                }
                                "open_dialer" -> {
                                    actionArgs.put("phone_number", step.optString("phone_number"))
                                    "فتح لوحة الاتصال"
                                }
                                "navigate_to_place" -> {
                                    actionArgs.put("place", step.optString("place"))
                                    "فتح الخرائط إلى ${step.optString("place")}".take(100)
                                }
                                "read_device_notifications" -> "قراءة الإشعارات الحديثة بعد تفعيل صلاحيتها"
                                "open_notification_access_settings" -> "فتح إعداد صلاحية الإشعارات"
                                "inspect_visible_screen" -> "فحص عناصر الشاشة الظاهرة"
                                "tap_visible_text" -> {
                                    actionArgs.put("text", step.optString("text"))
                                    "النقر على عنصر ظاهر".take(100)
                                }
                                "tap_accessibility_id" -> {
                                    actionArgs.put("view_id", step.optString("view_id"))
                                    "النقر على أيقونة أو عنصر عبر معرّف الواجهة"
                                }
                                "tap_screen" -> {
                                    actionArgs.put("x", step.optDouble("x", -1.0))
                                    actionArgs.put("y", step.optDouble("y", -1.0))
                                    "نقر موضعي على الشاشة"
                                }
                                "long_press_screen" -> {
                                    actionArgs.put("x", step.optDouble("x", -1.0))
                                    actionArgs.put("y", step.optDouble("y", -1.0))
                                    actionArgs.put("duration_ms", step.optLong("duration_ms", 800L))
                                    "ضغط مطوّل على الشاشة"
                                }
                                "swipe_screen" -> {
                                    actionArgs.put("start_x", step.optDouble("start_x", -1.0))
                                    actionArgs.put("start_y", step.optDouble("start_y", -1.0))
                                    actionArgs.put("end_x", step.optDouble("end_x", -1.0))
                                    actionArgs.put("end_y", step.optDouble("end_y", -1.0))
                                    actionArgs.put("duration_ms", step.optLong("duration_ms", 450L))
                                    "سحب عنصر على الشاشة"
                                }
                                "type_into_focused_field" -> {
                                    actionArgs.put("text", step.optString("text"))
                                    "إدخال نص في الحقل المحدد"
                                }
                                "clear_focused_field" -> "مسح محتوى الحقل المحدد"
                                "select_all_focused_text" -> "تحديد النص داخل الحقل"
                                "press_ime_action" -> {
                                    actionArgs.put("action", step.optString("ime_action", "enter"))
                                    "تنفيذ أمر لوحة المفاتيح"
                                }
                                "scroll_visible_screen" -> {
                                    actionArgs.put("forward", step.optBoolean("forward", true))
                                    if (step.optBoolean("forward", true)) "تمرير الشاشة للأسفل" else "تمرير الشاشة للأعلى"
                                }
                                "press_back" -> "الرجوع إلى الشاشة السابقة"
                                "go_home" -> "العودة إلى الشاشة الرئيسية"
                                else -> ""
                            }
                            if (label.isNotBlank()) actions += PlannedPhoneAction(actionName, actionArgs, label)
                        }
                    }
                    val ok = goal.isNotBlank() && rawSteps != null &&
                        rawSteps.length() == 1 && actions.size == rawSteps.length()
                    if (ok) onTaskPlan(goal, actions)
                    val requiresConfirmation = actions.any { it.name !in AUTO_EXECUTE_ACTIONS }
                    val response = JSONObject()
                        .put("ok", ok)
                        .put("needs_user_confirmation", ok && requiresConfirmation)
                        .put("steps", actions.size)
                        .put("message", if (!ok) "تعذر إنشاء خطة آمنة." else if (requiresConfirmation) "هذه الخطوة تحتاج مراجعتك." else "إجراء منخفض المخاطر؛ يمكن تنفيذه مباشرة ضمن طلبك.")
                    responses.put(JSONObject().put("id", callId)
                        .put("name", callName).put("response", response))
                    postStatus(if (!ok) "تعذر إعداد خطة صالحة." else if (requiresConfirmation) "جهزت خطوة تحتاج موافقتك." else "جارٍ تنفيذ طلبك والتحقق من النتيجة.")
                }
                if (responses.length() > 0) {
                    socket?.send(JSONObject().put("toolResponse", JSONObject().put("functionResponses", responses)).toString())
                }
                return
            } else {
                val responses = org.json.JSONArray()
                val executor = PhoneActionExecutor(appContext)
                for (index in 0 until toolCalls.length()) {
                    val call = toolCalls.optJSONObject(index) ?: continue
                    val id = call.optString("id")
                    val name = call.optString("name")
                    val args = call.optJSONObject("args") ?: JSONObject()
                    val response = executor.execute(name, args)
                    responses.put(JSONObject().put("id", id).put("name", name).put("response", response))
                    postStatus(response.optString("message", "تم تنفيذ الإجراء."))
                }
                if (responses.length() > 0) {
                    socket?.send(JSONObject().put("toolResponse", JSONObject().put("functionResponses", responses)).toString())
                }
            }
            return
        }
        val serverContent = root.optJSONObject("serverContent")
        val heard = serverContent?.optJSONObject("inputTranscription")?.optString("text").orEmpty()
        if (heard.isNotBlank()) postStatus("وصلني كلامك؛ أجهّز الرد الصوتي...")
        val spoken = serverContent?.optJSONObject("outputTranscription")?.optString("text").orEmpty()
        if (spoken.isNotBlank()) postStatus("وصل رد MUNYAR؛ جارٍ تشغيل الصوت...")
        if (root.has("setupComplete")) {
            setupWatchdog?.let { main.removeCallbacks(it) }
            setupWatchdog = null
            if (!ready && running.get()) startAudio()
            return
        }
        val error = root.optJSONObject("error")
        if (error != null) {
            postError("لم يتمكن محرك الصوت من بدء الجلسة. حاول مرة أخرى لاحقاً.")
            stop()
            return
        }
        val content = root.optJSONObject("serverContent") ?: return
        if (content.optBoolean("interrupted")) {
            // A confirmed model interruption invalidates all queued speech immediately.
            playbackQueue.clear()
            runCatching { player?.pause(); player?.flush(); if (running.get()) player?.play() }
        }
        val parts = content.optJSONObject("modelTurn")?.optJSONArray("parts") ?: return
        for (index in 0 until parts.length()) {
            val inline = parts.optJSONObject(index)?.optJSONObject("inlineData") ?: continue
            val encoded = inline.optString("data")
            if (encoded.isBlank() || !running.get()) continue
            val pcm = runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull() ?: continue
            // Preserve every PCM chunk in arrival order. The previous small
            // 12-chunk queue discarded its oldest audio whenever network delivery
            // briefly outran AudioTrack, which sounded like clipped syllables.
            // A larger bounded queue absorbs short bursts; apply brief backpressure
            // rather than silently deleting speech.
            if (firstOutputChunkReceived.compareAndSet(false, true)) {
                postStatus("وصلني الرد الصوتي من MUNYAR — جارٍ تشغيله...")
            }
            val queued = try {
                playbackQueue.offer(pcm, 750, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                false
            }
            if (!queued) {
                postError("تراكمت مقاطع الصوت أسرع من قدرة الهاتف على تشغيلها. أعد المحاولة بعد إغلاق التطبيقات الثقيلة.")
                stop()
                return
            }
            startPlaybackWorker()
        }
        if (content.optBoolean("turnComplete")) postStatus("أنا أسمعك، تفضل بالحديث...")
    }

    private fun startPlaybackWorker() {
        if (!playbackWorkerStarted.compareAndSet(false, true)) return
        playback.execute {
            while (running.get() && ready) {
                val pcm = try {
                    playbackQueue.poll(100, TimeUnit.MILLISECONDS)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                } ?: continue
                val track = player ?: break
                val boosted = enhanceSpeechLoudness(pcm)
                track.setVolume(assistantVolume)
                var offset = 0
                while (offset < boosted.size && running.get() && ready) {
                    val written = track.write(boosted, offset, boosted.size - offset, AudioTrack.WRITE_BLOCKING)
                    if (written < 0) {
                        postError("وصل الرد الصوتي، لكن نظام الهاتف رفض تشغيله (AudioTrack: $written). افحص مخرج الصوت ثم أعد المحاولة.")
                        return@execute
                    }
                    if (written == 0) {
                        Thread.yield()
                        continue
                    }
                    if (firstOutputPcmPlayed.compareAndSet(false, true)) {
                        postStatus("MUNYAR يتحدث الآن — يمكنك مقاطعتي في أي وقت.")
                    }
                    offset += written
                }
            }
        }
    }

    /**
     * Applies modest make-up gain to incoming PCM16 speech and a smooth limiter.
     * Audio is processed in-place copy; raw audio is never stored or logged.
     */
    private fun enhanceSpeechLoudness(input: ByteArray): ByteArray {
        if (input.size < 2) return input
        val output = ByteArray(input.size)
        var energy = 0.0
        var samples = 0
        var i = 0
        while (i + 1 < input.size) {
            val sample = ((input[i].toInt() and 0xff) or (input[i + 1].toInt() shl 8)).toShort().toInt()
            val normalized = sample / 32768.0
            energy += normalized * normalized
            samples++
            i += 2
        }

        // Adaptive block-level gain: lift quiet speech, restrain loud blocks,
        // then use a smooth saturating limiter to protect against clipping.
        val rms = kotlin.math.sqrt(energy / samples.coerceAtLeast(1))
        // Faster attack, slower release keeps gain changes smooth between chunks.
        val envelopeRate = if (rms > outputRmsEnvelope) 0.35 else 0.08
        outputRmsEnvelope += (rms - outputRmsEnvelope) * envelopeRate
        val targetRms = 0.11
        val adaptiveGain = (targetRms / outputRmsEnvelope.coerceAtLeast(0.012)).pow(0.55).coerceIn(0.8, 1.55)
        val limiterDrive = 1.05
        i = 0
        while (i + 1 < input.size) {
            val sample = ((input[i].toInt() and 0xff) or (input[i + 1].toInt() shl 8)).toShort().toInt()
            val amplified = (sample / 32768.0) * adaptiveGain
            val limited = kotlin.math.tanh(amplified * limiterDrive)
            val value = (limited * 32767.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            output[i] = value.toByte()
            output[i + 1] = (value shr 8).toByte()
            i += 2
        }
        return output
    }

    private fun startAudio() {
        try {
            val inputRate = 16_000
            val outputRate = 24_000
            val inputMin = AudioRecord.getMinBufferSize(
                inputRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            val outputMin = AudioTrack.getMinBufferSize(
                outputRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            require(inputMin > 0 && outputMin > 0) { "audio_hardware_unavailable" }

            val audioFormatIn = AudioFormat.Builder()
                .setSampleRate(inputRate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()
            val audioFormatOut = AudioFormat.Builder()
                .setSampleRate(outputRate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()

            val record = AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                .setAudioFormat(audioFormatIn)
                .setBufferSizeInBytes(maxOf(inputMin * 2, 6_400))
                .build()
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(audioFormatOut)
                .setBufferSizeInBytes(maxOf(outputMin * 3, 14_400))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            check(record.state == AudioRecord.STATE_INITIALIZED && track.state == AudioTrack.STATE_INITIALIZED) {
                "audio_initialization_failed"
            }

            recorder = record
            player = track
            routeController.refresh()
            // Preserve a Bluetooth selection made while Gemini was still completing setup.
            when {
                bluetoothEnabled || routeController.isBluetoothRoutePending() -> {
                    bluetoothEnabled = true
                    speakerEnabled = false
                }
                speakerEnabled -> routeController.selectSpeaker()
                else -> routeController.selectEarpiece()
            }
            configureAudioEffects(record)
            track.play()
            record.startRecording()
            check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                "microphone_start_failed"
            }
            ready = true
            startPlaybackWorker()
            postStatus("الميكروفون يعمل الآن — تكلّم وسأستمع إليك.")
            captureThread = Thread({ captureLoop(record) }, "munyar-live-mic").apply {
                priority = Thread.MAX_PRIORITY
                start()
            }
        } catch (_: SecurityException) {
            stopInternal()
            postError("إذن الميكروفون غير متاح. اسمح للتطبيق باستخدام الميكروفون من إعدادات الهاتف.")
        } catch (failure: Exception) {
            stopInternal()
            val reason = when (failure.message) {
                "audio_hardware_unavailable" -> "نظام الهاتف لا يوفر إعداد الصوت المطلوب."
                "audio_initialization_failed" -> "فشل تهيئة جهاز تسجيل أو تشغيل الصوت."
                "microphone_start_failed" -> "النظام لم يبدأ تسجيل الميكروفون رغم نجاح التهيئة."
                else -> "تعذر بدء الميكروفون على هذا الجهاز: ${failure.javaClass.simpleName}."
            }
            postError(reason)
        }
    }

    private fun captureLoop(record: AudioRecord) {
        val samples = ShortArray(640) // 40 ms at 16 kHz
        var firstFrameSent = false
        while (running.get() && ready) {
            val count = record.read(samples, 0, samples.size, AudioRecord.READ_NON_BLOCKING)
            if (count < 0) {
                val reason = when (count) {
                    AudioRecord.ERROR_INVALID_OPERATION -> "تعذر تشغيل تسجيل الميكروفون (INVALID_OPERATION)."
                    AudioRecord.ERROR_BAD_VALUE -> "إعدادات تسجيل الميكروفون غير مدعومة على هذا الجهاز."
                    AudioRecord.ERROR_DEAD_OBJECT -> "انقطع اتصال الميكروفون بالنظام. أعد تشغيل المحادثة."
                    else -> "حدث خطأ أثناء قراءة الميكروفون (رمز $count)."
                }
                ready = false
                running.set(false)
                runCatching { socket?.close(1011, "microphone_read_failed") }
                releaseAudio()
                postError(reason)
                return
            }
            if (count == 0) {
                try {
                    Thread.sleep(10)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return
                }
                continue
            }
            val bytes = ByteBuffer.allocate(count * 2).order(ByteOrder.LITTLE_ENDIAN)
            var energy = 0.0
            for (i in 0 until count) {
                // Keep the realtime transport cadence alive while muted, but never forward
                // captured microphone samples until the user explicitly unmutes.
                val sample: Short = if (microphoneMuted) 0.toShort() else samples[i]
                bytes.putShort(sample)
                val normalized = sample.toDouble() / 32768.0
                energy += normalized * normalized
            }
            val rms = sqrt(energy / count.coerceAtLeast(1)).toFloat()
            val level = (rms * 4.5f).coerceIn(0f, 1f)
            main.post { if (running.get()) onAudioLevel(level) }
            val frame = JSONObject()
                .put("realtimeInput", JSONObject().put("audio", JSONObject()
                    .put("mimeType", "audio/pcm;rate=16000")
                    .put("data", Base64.encodeToString(bytes.array(), Base64.NO_WRAP))))
            if (socket?.send(frame.toString()) != true) {
                ready = false
                running.set(false)
                releaseAudio()
                postError("الميكروفون يلتقط صوتك، لكن تعذر إرسال الصوت إلى الخادم. تحقق من الاتصال.")
                return
            }
            if (!firstFrameSent) {
                firstFrameSent = true
                postStatus("وصل صوت الميكروفون إلى قناة MUNYAR — استمر بالكلام.")
            }
        }
    }

    /** Sends a short, ephemeral execution result back into the live conversation. */
    fun sendFollowUpText(value: String): Boolean {
        val text = value.trim().take(1200)
        if (text.isBlank() || !running.get() || !ready) return false
        val turn = JSONObject()
            .put("role", "user")
            .put("parts", org.json.JSONArray().put(JSONObject().put("text", text)))
        val payload = JSONObject().put("clientContent", JSONObject()
            .put("turns", org.json.JSONArray().put(turn))
            .put("turnComplete", true))
        val sent = socket?.send(payload.toString()) == true
        if (!sent) postStatus("تم تنفيذ الإجراء، لكن تعذر إرسال النتيجة إلى MUNYAR.")
        return sent
    }

    fun stop() {
        running.set(false)
        ready = false
        playbackQueue.clear()
        socket?.close(1000, "user_ended_session")
        socket = null
        releaseAudio()
        main.post { onAudioLevel(0f) }
        postStatus("المحادثة الصوتية متوقفة.")
    }

    private fun stopInternal() {
        running.set(false)
        ready = false
        playbackQueue.clear()
        val current = socket
        socket = null
        current?.close(1000, "session_stopped")
        releaseAudio()
    }

    private fun releaseAudio() {
        runCatching { recorder?.let { if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop() } }
        runCatching { recorder?.release() }
        synchronized(audioEffectsLock) {
            runCatching { echoCanceler?.release() }
            runCatching { noiseSuppressor?.release() }
            runCatching { automaticGainControl?.release() }
            echoCanceler = null
            noiseSuppressor = null
            automaticGainControl = null
            echoCancellationActive = false
        }
        runCatching { player?.pause(); player?.flush(); player?.release() }
        routeController.close()
        recorder = null
        player = null
        captureThread = null
        playbackQueue.clear()
        playback.shutdownNow()
    }

    private val AUTO_EXECUTE_ACTIONS = setOf(
        "open_phone_app", "search_web", "open_device_settings", "set_alarm", "set_timer",
        "open_dialer", "navigate_to_place", "inspect_visible_screen", "tap_visible_text", "tap_accessibility_id",
        "tap_screen", "long_press_screen", "swipe_screen", "type_into_focused_field",
        "clear_focused_field", "select_all_focused_text", "press_ime_action",
        "read_device_notifications", "open_notification_access_settings",
        "scroll_visible_screen", "press_back", "go_home"
    )

    private fun postStatus(value: String) = main.post { onStatus(value) }
    private fun postError(value: String) = main.post { onError(value) }
}

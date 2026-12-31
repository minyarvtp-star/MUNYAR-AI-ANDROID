package ai.munyar.agent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * Opt-in, foreground screen observation. Frames are processed on-device and discarded;
 * only a short in-memory OCR summary is exposed to the task executor. Nothing is logged
 * or persisted. Android displays its own screen-sharing indicator and stop affordance.
 */
class ScreenVisionService : Service() {
    private var projection: MediaProjection? = null
    private var projectionCallback: MediaProjection.Callback? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var worker: HandlerThread? = null
    private var workerHandler: Handler? = null
    private val latinRecognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private val lastFrameAt = AtomicLong(0L)
    private val frameProcessing = java.util.concurrent.atomic.AtomicBoolean(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture()
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.action != ACTION_START) return START_NOT_STICKY
        if (projection != null) return START_NOT_STICKY

        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val data = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (resultCode != android.app.Activity.RESULT_OK || data == null) {
            sendStatus("لم تتم الموافقة على مشاركة الشاشة.")
            stopSelf(startId)
            return START_NOT_STICKY
        }

        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, data)
            startCapture()
            sendStatus("مشاركة الشاشة مفعّلة بإذنك؛ المعالجة محلية ومؤقتة.")
        } catch (_: SecurityException) {
            sendStatus("رفض Android بدء مشاركة الشاشة. أعد منح الإذن من داخل التطبيق.")
            stopCapture()
            stopSelf(startId)
        } catch (_: Exception) {
            sendStatus("تعذر بدء مراقبة الشاشة على هذا الجهاز.")
            stopCapture()
            stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun startCapture() {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
        val scale = minOf(1f, 1200f / metrics.widthPixels.toFloat())
        val width = (metrics.widthPixels * scale).toInt().coerceAtLeast(1)
        val height = (metrics.heightPixels * scale).toInt().coerceAtLeast(1)
        val density = metrics.densityDpi

        worker = HandlerThread("munyar-screen-vision").also { it.start() }
        workerHandler = Handler(worker!!.looper)
        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader?.setOnImageAvailableListener({ reader ->
            val now = System.currentTimeMillis()
            if (now - lastFrameAt.get() < FRAME_INTERVAL_MS) {
                reader.acquireLatestImage()?.close()
                return@setOnImageAvailableListener
            }
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            lastFrameAt.set(now)
            processFrame(image)
        }, workerHandler)

        val activeProjection = projection ?: return
        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                projection = null
                projectionCallback = null
                sendStatus("تم إيقاف مشاركة الشاشة من النظام أو المستخدم.")
                releaseCaptureResources()
                stopSelf()
            }
        }
        projectionCallback = callback
        activeProjection.registerCallback(callback, workerHandler)
        virtualDisplay = activeProjection.createVirtualDisplay(
            "MUNYAR-BRAIN-SCREEN",
            width, height, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface, null, workerHandler
        )
    }

    private fun processFrame(image: Image) {
        var bitmap: Bitmap? = null
        try {
            val plane = image.planes.firstOrNull() ?: return
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width
            val paddedWidth = image.width + rowPadding / pixelStride
            val padded = Bitmap.createBitmap(paddedWidth, image.height, Bitmap.Config.ARGB_8888)
            buffer.rewind()
            padded.copyPixelsFromBuffer(buffer)
            bitmap = Bitmap.createBitmap(padded, 0, 0, image.width, image.height)
            padded.recycle()
        } catch (_: Exception) {
            return
        } finally {
            image.close()
        }

        val frame = bitmap ?: return
        if (!frameProcessing.compareAndSet(false, true)) { frame.recycle(); return }
        try {
            val input = InputImage.fromBitmap(frame, 0)
            latinRecognizer.process(input)
                .addOnSuccessListener { result ->
                    try {
                        val allLines = result.textBlocks.flatMap { block -> block.lines }
                        val text = allLines.map { it.text.trim() }.filter { it.length >= 2 }
                            .distinct().take(MAX_LINES).joinToString("\n").take(MAX_CHARS)
                        val purchaseFlow = containsPurchasePaymentMarker(text)
                        val secretScreen = containsSecretInputMarker(text)
                        val accessibilitySafe = MunyarAccessibilityService.isSafeForVisualStreaming()
                        if (purchaseFlow || secretScreen || !accessibilitySafe) {
                            latestSummary.set("")
                            ScreenMapStore.clear(this)
                            sendStatus(
                                if (purchaseFlow) "تم حجب مشاركة الشاشة لأنها تتضمن شراءً أو دفعاً."
                                else if (secretScreen || !accessibilitySafe) "تم حجب مشاركة الشاشة لحماية بيانات حساسة أو حقول سرية."
                                else "تم حجب مشاركة الشاشة."
                            )
                        } else {
                            val visual = org.json.JSONArray()
                            if (!secretScreen) {
                                allLines.forEach { line ->
                                    val box = line.boundingBox ?: return@forEach
                                    val label = line.text.trim()
                                    if (label.isNotBlank() && visual.length() < 260) {
                                        visual.put(org.json.JSONObject()
                                            .put("label", label.take(180))
                                            .put("role", "ocr_text")
                                            .put("x", box.left.toFloat() / frame.width.coerceAtLeast(1))
                                            .put("y", box.top.toFloat() / frame.height.coerceAtLeast(1))
                                            .put("width", box.width().toFloat() / frame.width.coerceAtLeast(1))
                                            .put("height", box.height().toFloat() / frame.height.coerceAtLeast(1)))
                                    }
                                }
                            }
                            ScreenMapStore.updateVisual(this, visual)
                            latestSummary.set(text)
                            // Set-of-Marks IDs match the current accessibility map and are visual hints only.
                            ScreenMapStore.annotateBitmap(this, frame)
                            streamFrame(frame)
                            sendStatus(if (text.isBlank()) "تم تحديث خريطة الشاشة." else "تم تحديث خريطة الشاشة؛ OCR للنص اللاتيني وقراءة عناصر Android المتاحة.")
                        }
                    } catch (_: Exception) {
                        sendStatus("تعذرت معالجة نص الشاشة في هذه اللقطة.")
                    } finally {
                        frame.recycle()
                        frameProcessing.set(false)
                    }
                }
                .addOnFailureListener {
                    frame.recycle()
                    frameProcessing.set(false)
                    sendStatus("تعذرت قراءة لقطة الشاشة؛ ستستمر المحاولة في اللقطة التالية.")
                }
        } catch (_: Exception) {
            frame.recycle()
            frameProcessing.set(false)
        }
    }

    private fun streamFrame(bitmap: Bitmap) {
        val sink = frameSink.get() ?: return
        try {
            val output = java.io.ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 48, output)
            val bytes = output.toByteArray()
            if (bytes.size <= MAX_FRAME_BYTES) sink(bytes)
        } catch (_: Exception) {
            // Frame encoding is best-effort; OCR and accessibility remain available.
        }
    }

    private fun containsPurchasePaymentMarker(value: String): Boolean {
        val normalized = value.lowercase()
        // Guard the final commit/confirmation screen, not ordinary bank-app navigation.
        return listOf("buy now", "place order", "complete order", "confirm payment",
            "make payment", "pay now", "submit transfer", "confirm transfer",
            "send money now", "authorize payment", "confirm withdrawal", "confirm top up",
            "إتمام الشراء", "اتمام الشراء", "تأكيد الدفع", "تاكيد الدفع",
            "إتمام الطلب", "اتمام الطلب", "تأكيد التحويل", "تاكيد التحويل",
            "تنفيذ التحويل", "تأكيد السحب", "تاكيد السحب", "تأكيد الشحن",
            "تاكيد الشحن", "اعتماد العملية", "تأكيد العملية", "تاكيد العملية",
            "ادفع الآن", "دفع الآن", "تأكيد العملية المالية")
            .any(normalized::contains)
    }

    private fun containsSecretInputMarker(value: String): Boolean {
        val normalized = value.lowercase()
        return listOf("password", "passcode", "one-time", "verification code", "security code",
            "cvv", "cvc", "رمز التحقق", "كلمة المرور", "الرقم السري", "رمز التأكيد")
            .any(normalized::contains)
    }

    private fun releaseCaptureResources() {
        latestSummary.set("")
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.setOnImageAvailableListener(null, null) }
        runCatching { imageReader?.close() }
        imageReader = null
        worker?.quitSafely()
        worker = null
        workerHandler = null
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun stopCapture() {
        val activeProjection = projection
        projection = null
        val callback = projectionCallback
        projectionCallback = null
        if (callback != null) runCatching { activeProjection?.unregisterCallback(callback) }
        releaseCaptureResources()
        runCatching { activeProjection?.stop() }
    }

    private fun sendStatus(message: String) {
        sendBroadcast(Intent(EVENT_STATUS).setPackage(packageName).putExtra(EXTRA_VALUE, message))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "مشاركة شاشة MUNYAR", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun buildNotification(): Notification {
        val stop = android.app.PendingIntent.getService(
            this, 7412, Intent(this, ScreenVisionService::class.java).setAction(ACTION_STOP),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("MUNYAR BRAIN")
            .setContentText("مشاركة الشاشة مفعّلة — اضغط إيقاف لإنهائها")
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "إيقاف مشاركة الشاشة", stop)
            .build()
    }

    override fun onDestroy() {
        stopCapture()
        runCatching { latinRecognizer.close() }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "ai.munyar.agent.screen.START"
        const val ACTION_STOP = "ai.munyar.agent.screen.STOP"
        const val EXTRA_RESULT_CODE = "screen_result_code"
        const val EXTRA_RESULT_DATA = "screen_result_data"
        const val EVENT_STATUS = "ai.munyar.agent.screen.STATUS"
        const val EXTRA_VALUE = "value"
        private const val CHANNEL_ID = "munyar_screen_capture"
        private const val NOTIFICATION_ID = 7412
        private const val FRAME_INTERVAL_MS = 200L
        private const val MAX_LINES = 35
        private const val MAX_CHARS = 2600
        private const val MAX_FRAME_BYTES = 340_000
        private val latestSummary = AtomicReference("")
        private val frameSink = AtomicReference<((ByteArray) -> Unit)?>(null)

        fun setFrameSink(sink: ((ByteArray) -> Unit)?) { frameSink.set(sink) }
        fun latestVisibleText(): String = latestSummary.get()
        fun isRunning(): Boolean = latestSummary.get().isNotBlank()
    }
}

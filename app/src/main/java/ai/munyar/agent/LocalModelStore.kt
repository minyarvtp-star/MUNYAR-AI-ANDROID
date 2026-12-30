package ai.munyar.agent

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * Downloads and verifies the public Qwen LiteRT-LM artifact in app-private storage.
 * Prompts are never sent to the model host; the network is used only for the initial model download.
 */
class LocalModelStore(private val context: Context) {
    companion object {
        const val MODEL_NAME = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm"
        const val MODEL_URL = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/8c784d74ad0e9a6f1bdbdbc898682a50e7866727/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm"
        const val EXPECTED_BYTES = 1_597_931_520L
        const val EXPECTED_SHA256 = "2ac49902133f729199bbd23ad6714df32b20585c786f2546d2293cc371f35278"
        private const val MIN_RAM_BYTES = 5_500_000_000L
        private const val STORAGE_RESERVE_BYTES = 600_000_000L
        private const val PREFS = "munyar_local_model"
        private const val KEY_DOWNLOAD_ID = "download_id"
    }

    private val downloadManager = context.getSystemService(DownloadManager::class.java)
    private val modelDirectory: File
        get() = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads").apply { mkdirs() }
    private val modelFile: File
        get() = File(modelDirectory, MODEL_NAME)
    private var verifiedLastModified: Long = -1L

    /** Returns a user-facing compatibility issue, or null when download prerequisites are met. */
    fun prerequisiteIssue(): String? {
        val memory = ActivityManager.MemoryInfo()
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
        if (memory.totalMem < MIN_RAM_BYTES) {
            return "هذا الجهاز يبلّغ عن ذاكرة RAM أقل من الحد الموصى به (نحو 6GB). قد لا يعمل النموذج بثبات."
        }
        val required = EXPECTED_BYTES + STORAGE_RESERVE_BYTES
        val available = StatFs(modelDirectory.absolutePath).availableBytes
        if (available < required) {
            val availableGb = available / 1_000_000_000.0
            return "المساحة الحرة غير كافية. يلزم نحو 2.2GB على الأقل، والمتاح حالياً %.1fGB.".format(availableGb)
        }
        return null
    }

    /**
     * Gives a precise reason when verification fails. This also prevents the UI from
     * treating a missing/short download and a genuine checksum mismatch as the same error.
     */
    fun verifyModel(): ModelVerification {
        val file = modelFile
        if (!file.isFile) return ModelVerification(false, file.length(), null, "لم يُعثر على ملف النموذج في مجلد التطبيق.")
        val actualBytes = file.length()
        if (actualBytes != EXPECTED_BYTES) {
            return ModelVerification(
                false, actualBytes, null,
                "حجم الملف غير مكتمل أو غير صحيح: ${actualBytes} بايت من أصل ${EXPECTED_BYTES}. أعد التنزيل بعد التأكد من توفر مساحة كافية."
            )
        }
        if (verifiedLastModified == file.lastModified()) {
            return ModelVerification(true, actualBytes, EXPECTED_SHA256, "تم التحقق من الحجم والبصمة.")
        }
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).buffered(1024 * 1024).use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actual = digest.digest().joinToString("") {
            (it.toInt() and 0xff).toString(16).padStart(2, '0')
        }
        if (!actual.equals(EXPECTED_SHA256, ignoreCase = true)) {
            verifiedLastModified = -1L
            return ModelVerification(
                false, actualBytes, actual,
                "اكتمل التنزيل لكن بصمة SHA-256 لا تطابق النسخة الرسمية. تم رفض الملف لحماية جهازك؛ اضغط إعادة التنزيل."
            )
        }
        verifiedLastModified = file.lastModified()
        return ModelVerification(true, actualBytes, actual, "تم التحقق من الحجم والبصمة.")
    }

    /** Returns the model only after its exact size and SHA-256 have been verified. */
    fun installedModel(): File? = if (verifyModel().valid) modelFile else null

    fun forgetDownload(id: Long, removeDownloadRecord: Boolean = false) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_DOWNLOAD_ID).apply()
        // Removing a successful DownloadManager record also deletes its destination file.
        // Keep that record/file when the model passed verification and is about to load.
        if (removeDownloadRecord && id > 0L) runCatching { downloadManager.remove(id) }
    }

    fun removeInvalidModel() {
        verifiedLastModified = -1L
        if (modelFile.exists()) modelFile.delete()
    }

    fun startDownload(): Long {
        installedModel()?.let { return -1L }
        if (context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) == null) {
            throw IllegalStateException("تعذر الوصول إلى مساحة تخزين التطبيق لتنزيل النموذج.")
        }
        if (modelFile.exists()) modelFile.delete()
        val request = DownloadManager.Request(Uri.parse(MODEL_URL))
            .setTitle("MUNYAR AI — تنزيل نموذج الذكاء الاصطناعي")
            .setDescription("تنزيل نموذج Qwen المحلي. الحجم 1.6 جيجابايت.")
            .setAllowedOverMetered(false)
            .setAllowedOverRoaming(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, MODEL_NAME)
        val id = downloadManager.enqueue(request)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_DOWNLOAD_ID, id).apply()
        return id
    }

    fun savedDownloadId(): Long =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_DOWNLOAD_ID, -1L)

    fun snapshot(id: Long): DownloadSnapshot {
        installedModel()?.let {
            return DownloadSnapshot(DownloadManager.STATUS_SUCCESSFUL, it.length(), EXPECTED_BYTES, it.absolutePath)
        }
        if (id < 0L) return DownloadSnapshot(DownloadManager.STATUS_FAILED, 0L, 0L, null)
        val query = DownloadManager.Query().setFilterById(id)
        downloadManager.query(query)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                val downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                return DownloadSnapshot(status, downloaded, total, modelFile.absolutePath)
            }
        }
        return DownloadSnapshot(DownloadManager.STATUS_FAILED, 0L, 0L, null)
    }

    fun modelPath(): String? = installedModel()?.absolutePath
}

data class ModelVerification(
    val valid: Boolean,
    val actualBytes: Long,
    val actualSha256: String?,
    val message: String
)

data class DownloadSnapshot(
    val status: Int,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val localPath: String?
) {
    val progress: Int
        get() = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
}

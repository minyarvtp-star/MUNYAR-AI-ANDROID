package ai.munyar.agent

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import java.io.File

/**
 * Downloads the public Apache-2.0 Qwen2.5 1.5B LiteRT-LM artifact directly
 * to app-private storage. No Hugging Face token or provider API key is used.
 */
class LocalModelStore(private val context: Context) {
    companion object {
        const val MODEL_NAME = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm"
        const val MODEL_URL = "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm"
        const val EXPECTED_BYTES = 1_600_000_000L
        private const val PREFS = "munyar_local_model"
        private const val KEY_DOWNLOAD_ID = "download_id"
    }

    private val downloadManager = context.getSystemService(DownloadManager::class.java)
    private val modelFile: File
        get() = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), MODEL_NAME)

    fun installedModel(): File? = modelFile.takeIf { it.isFile && it.length() >= EXPECTED_BYTES * 9L / 10L }

    fun startDownload(): Long {
        installedModel()?.let { return -1L }
        if (modelFile.exists()) modelFile.delete()
        val request = DownloadManager.Request(Uri.parse(MODEL_URL))
            .setTitle("MUNYAR AI — تنزيل نموذج الذكاء الاصطناعي")
            .setDescription("تنزيل نموذج Qwen المحلي. الحجم التقريبي 1.6 جيجابايت.")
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
        installedModel()?.let { return DownloadSnapshot(DownloadManager.STATUS_SUCCESSFUL, it.length(), it.length(), it.absolutePath) }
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

data class DownloadSnapshot(
    val status: Int,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val localPath: String?
) {
    val progress: Int
        get() = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
}

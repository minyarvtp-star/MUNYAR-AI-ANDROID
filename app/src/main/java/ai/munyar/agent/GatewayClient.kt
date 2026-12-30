package ai.munyar.agent

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class GatewayClient(
    private val baseUrl: String,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(90, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(80, TimeUnit.SECONDS)
        .build()
) {
    fun sendMessage(message: String): String {
        val cleanMessage = message.trim()
        require(cleanMessage.isNotEmpty()) { "اكتب رسالتك أولاً." }
        require(cleanMessage.length <= 12_000) { "الرسالة أطول من الحد المسموح." }
        val normalizedBase = baseUrl.trimEnd('/')
        require(normalizedBase.startsWith("https://")) { "اتصال MUNYAR AI يجب أن يكون آمناً عبر HTTPS." }

        val payload = JSONObject().put("message", cleanMessage)
        val request = Request.Builder()
            .url("$normalizedBase/v1/chat")
            .header("Accept", "application/json")
            .post(payload.toString().toRequestBody(JSON))
            .build()

        client.newCall(request).execute().use { response ->
            return decodeGatewayResponse(response.body?.string().orEmpty(), response.code, response.isSuccessful)
        }
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()

        internal fun decodeGatewayResponse(body: String, statusCode: Int, successful: Boolean): String {
            val json = runCatching { JSONObject(body) }.getOrNull()
            if (!successful) {
                val message = json?.optString("error")?.takeIf { it.isNotBlank() }
                throw GatewayException(statusCode, message ?: "تعذر الاتصال بخدمة MUNYAR AI.")
            }
            return json?.optString("reply")?.takeIf { it.isNotBlank() }
                ?: throw GatewayException(statusCode, "وصل رد غير مكتمل من خادم MUNYAR AI.")
        }
    }
}

class GatewayException(val statusCode: Int, message: String) : Exception(message)

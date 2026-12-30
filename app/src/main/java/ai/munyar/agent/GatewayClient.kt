package ai.munyar.agent

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import com.google.gson.JsonParser
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class GatewayTurn(val role: String, val content: String)

class GatewayClient(
    private val baseUrl: String,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(90, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(80, TimeUnit.SECONDS)
        .build()
) {
    fun sendConversation(turns: List<GatewayTurn>): String {
        require(turns.isNotEmpty() && turns.size <= 30) { "عدد رسائل المحادثة غير صالح." }
        require(turns.last().role == "user") { "يجب أن تنتهي المحادثة برسالة من المستخدم." }
        var totalLength = 0
        val messages = JSONArray()
        turns.forEach { turn ->
            require(turn.role == "user" || turn.role == "assistant") { "نوع رسالة غير صالح." }
            val text = turn.content.trim()
            require(text.isNotEmpty() && text.length <= 12_000) { "إحدى الرسائل فارغة أو طويلة جداً." }
            totalLength += text.length
            require(totalLength <= 30_000) { "سجل المحادثة أكبر من الحد المسموح." }
            messages.put(JSONObject().put("role", turn.role).put("content", text))
        }

        val normalizedBase = baseUrl.trimEnd('/')
        require(normalizedBase.startsWith("https://")) { "اتصال MUNYAR AI يجب أن يكون آمناً عبر HTTPS." }
        val payload = JSONObject().put("messages", messages)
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
            val json = runCatching { JsonParser.parseString(body).takeIf { it.isJsonObject }?.asJsonObject }.getOrNull()
            if (!successful) {
                val message = json?.get("error")
                    ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
                    ?.asString
                    ?.takeIf { it.isNotBlank() }
                throw GatewayException(statusCode, message ?: "تعذر الاتصال بخدمة MUNYAR AI.")
            }
            return json?.get("reply")
                ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
                ?.asString
                ?.takeIf { it.isNotBlank() }
                ?: throw GatewayException(statusCode, "وصل رد غير مكتمل من خادم MUNYAR AI.")
        }
    }
}

class GatewayException(val statusCode: Int, message: String) : Exception(message)

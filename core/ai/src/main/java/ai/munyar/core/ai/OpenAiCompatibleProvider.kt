package ai.munyar.core.ai

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Works with OpenAI-compatible endpoints such as Groq and OpenRouter. */
class OpenAiCompatibleProvider(
    override val id: String,
    private val baseUrl: String,
    private val model: String,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(60, TimeUnit.SECONDS).build()
) : AiProvider {
    override fun generate(prompt: String, apiKey: CharArray): String {
        require(prompt.isNotBlank()) { "Prompt must not be blank" }
        require(apiKey.isNotEmpty()) { "API key is missing" }
        val payload = JSONObject()
            .put("model", model)
            .put("messages", org.json.JSONArray().put(
                JSONObject().put("role", "user").put("content", prompt)
            ))
        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/chat/completions")
            .header("Authorization", "Bearer " + String(apiKey))
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ProviderException("Provider request failed (HTTP ${response.code})")
            val body = response.body?.string().orEmpty()
            val content = JSONObject(body).optJSONArray("choices")
                ?.optJSONObject(0)?.optJSONObject("message")?.optString("content")
            return content?.takeIf { it.isNotBlank() }
                ?: throw ProviderException("Provider returned an empty response")
        }
    }

    private companion object { val JSON = "application/json; charset=utf-8".toMediaType() }
}

class ProviderException(message: String) : Exception(message)

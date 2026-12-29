package ai.munyar.core.ai

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class GeminiProvider(
    private val model: String,
    private val endpoint: String = "https://generativelanguage.googleapis.com/v1beta",
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(60, TimeUnit.SECONDS).build()
) : AiProvider {
    override val id: String = "gemini"

    override fun generate(prompt: String, apiKey: CharArray): String {
        require(prompt.isNotBlank()) { "Prompt must not be blank" }
        require(apiKey.isNotEmpty()) { "API key is missing" }
        val payload = JSONObject().put(
            "contents",
            org.json.JSONArray().put(
                JSONObject().put(
                    "parts",
                    org.json.JSONArray().put(JSONObject().put("text", prompt))
                )
            )
        )
        val request = Request.Builder()
            .url(endpoint.trimEnd('/') + "/models/" + model + ":generateContent")
            .header("x-goog-api-key", String(apiKey))
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw ProviderException("Gemini request failed (HTTP ${response.code})")
            val body = response.body?.string().orEmpty()
            val content = JSONObject(body).optJSONArray("candidates")
                ?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                ?.optJSONObject(0)?.optString("text")
            return content?.takeIf { it.isNotBlank() }
                ?: throw ProviderException("Gemini returned an empty response")
        }
    }

    private companion object { val JSON = "application/json; charset=utf-8".toMediaType() }
}

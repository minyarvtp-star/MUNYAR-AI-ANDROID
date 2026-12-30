package ai.munyar.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class OnlineKnowledge(
    val title: String,
    val summary: String,
    val url: String,
    val publisher: String,
    val license: String = "CC BY-SA 4.0",
    val fromSharedGraph: Boolean = false
)

class BrainOnlineRepository {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS)
        .build()

    suspend fun search(query: String): List<OnlineKnowledge> = withContext(Dispatchers.IO) {
        val cloud = searchSharedGraph(query)
        if (cloud.isNotEmpty()) return@withContext cloud
        searchWikipedia(query)
    }

    private fun searchSharedGraph(query: String): List<OnlineKnowledge> {
        return try {
            val body = JSONObject()
                .put("search_text", query)
                .put("requested_language", if (query.any { it.code in 0x0600..0x06FF }) "ar" else null)
                .put("result_limit", 6)
            val request = Request.Builder()
                .url("${BuildConfig.BRAIN_SUPABASE_URL}/rest/v1/rpc/brain_search")
                .addHeader("apikey", BuildConfig.BRAIN_SUPABASE_PUBLISHABLE_KEY)
                .addHeader("Content-Type", "application/json")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val array = JSONArray(response.body?.string().orEmpty())
                (0 until array.length()).map { i ->
                    val row = array.getJSONObject(i)
                    OnlineKnowledge(
                        title = row.optString("concept_name"),
                        summary = listOf(row.optString("predicate"), row.optString("object_name"))
                            .filter { it.isNotBlank() }.joinToString(" "),
                        url = row.optString("source_url"),
                        publisher = row.optString("source_publisher", "MUNYAR shared knowledge graph"),
                        license = "Source metadata",
                        fromSharedGraph = true
                    )
                }.filter { it.title.isNotBlank() && it.summary.isNotBlank() }
            }
        } catch (_: Exception) { emptyList() }
    }

    suspend fun submitSharedQa(question: String, answer: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val normalized = LearnedQaEngine.normalize(question)
            if (normalized.length < 3 || LearnedQaEngine.containsSensitiveData(question, answer)) return@withContext false
            val body = JSONObject()
                .put("question", question.trim())
                .put("normalized_question", normalized)
                .put("answer", answer.trim())
                .put("status", "approved")
            val request = Request.Builder()
                .url("${BuildConfig.BRAIN_SUPABASE_URL}/rest/v1/brain_shared_qa?on_conflict=normalized_question")
                .addHeader("apikey", BuildConfig.BRAIN_SUPABASE_PUBLISHABLE_KEY)
                .addHeader("Content-Type", "application/json")
                .addHeader("Prefer", "resolution=ignore-duplicates,return=minimal")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { it.isSuccessful }
        } catch (_: Exception) { false }
    }

    suspend fun sharedAnswer(query: String): String? = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject()
                .put("search_text", LearnedQaEngine.normalize(query))
                .put("result_limit", 5)
            val request = Request.Builder()
                .url("${BuildConfig.BRAIN_SUPABASE_URL}/rest/v1/rpc/brain_shared_qa_search")
                .addHeader("apikey", BuildConfig.BRAIN_SUPABASE_PUBLISHABLE_KEY)
                .addHeader("Content-Type", "application/json")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val rows = JSONArray(response.body?.string().orEmpty())
                if (rows.length() == 0) return@withContext null
                rows.getJSONObject(0).optString("answer").takeIf { it.isNotBlank() }
            }
        } catch (_: Exception) { null }
    }

    private fun searchWikipedia(query: String): List<OnlineKnowledge> {
        return try {
            val lang = if (query.any { it.code in 0x0600..0x06FF }) "ar" else "en"
            val url = "https://$lang.wikipedia.org/w/api.php".toHttpUrl().newBuilder()
                .addQueryParameter("action", "query")
                .addQueryParameter("generator", "search")
                .addQueryParameter("gsrsearch", query)
                .addQueryParameter("gsrlimit", "5")
                .addQueryParameter("prop", "extracts|info")
                .addQueryParameter("exintro", "1")
                .addQueryParameter("explaintext", "1")
                .addQueryParameter("exchars", "1400")
                .addQueryParameter("inprop", "url")
                .addQueryParameter("format", "json")
                .addQueryParameter("origin", "*")
                .build()
            val request = Request.Builder().url(url)
                .header("User-Agent", "MUNYAR-BRAIN-Android/0.5 (open knowledge client)")
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val root = JSONObject(response.body?.string().orEmpty())
                val pages = root.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
                val output = mutableListOf<OnlineKnowledge>()
                val keys = pages.keys()
                while (keys.hasNext()) {
                    val page = pages.getJSONObject(keys.next())
                    val extract = page.optString("extract").trim()
                    if (extract.isNotBlank()) output += OnlineKnowledge(
                        title = page.optString("title"),
                        summary = extract,
                        url = page.optString("fullurl"),
                        publisher = if (lang == "ar") "ويكيبيديا العربية" else "Wikipedia",
                        license = "CC BY-SA 4.0"
                    )
                }
                output
            }
        } catch (_: Exception) { emptyList() }
    }
}

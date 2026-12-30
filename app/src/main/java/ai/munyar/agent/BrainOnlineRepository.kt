package ai.munyar.agent

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient\nimport okhttp3.MediaType.Companion.toMediaType\nimport okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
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

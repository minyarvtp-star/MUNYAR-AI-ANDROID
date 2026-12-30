package ai.munyar.agent

import java.text.Normalizer
import java.util.Locale
import kotlin.math.max

object LearnedQaEngine {
    private val prefixes = listOf("علّمني", "علمني", "معلومة:", "تذكّر", "تعلم", "احفظ", "تذكر", "remember", "learn")
    private val sensitiveMarkers = listOf("كلمة المرور", "password", "api key", "مفتاح api", "رقم البطاقة", "رمز التحقق", "بطاقة الائتمان")
    private val stopWords = setOf("شو", "ما", "ماذا", "من", "هو", "هي", "هل", "كيف", "متى", "وين", "أين", "يعني", "ممكن", "لو", "سمحت", "عن")

    fun normalize(raw: String): String {
        val cleaned = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا')
            .replace('ى', 'ي').replace('ة', 'ه')
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ").trim()
        return cleaned.split(' ').filter { it.isNotBlank() && it !in stopWords }.joinToString(" ")
    }

    fun containsSensitiveData(question: String, answer: String): Boolean {
        val content = (question + " " + answer).lowercase(Locale.ROOT)
        return sensitiveMarkers.any { content.contains(it) }
    }

    fun isTeachingCommand(raw: String): Boolean = prefixes.any { raw.trimStart().startsWith(it, ignoreCase = true) }

    fun parseTeaching(raw: String): Pair<String, String>? {
        var text = raw.trim()
        val prefix = prefixes.firstOrNull { text.startsWith(it, ignoreCase = true) } ?: return null
        text = text.substring(prefix.length).trim().trimStart(':', '：', '-', ' ')
        val questionLabel = Regex("(?i)سؤال\\s*[:：]").find(text)
        val answerLabel = Regex("(?i)جواب\\s*[:：]").find(text)
        val pair = if (questionLabel != null && answerLabel != null && answerLabel.range.first > questionLabel.range.last) {
            text.substring(questionLabel.range.last + 1, answerLabel.range.first).trim() to
                text.substring(answerLabel.range.last + 1).trim()
        } else if ('|' in text) {
            val parts = text.split('|', limit = 2)
            parts[0].trim() to parts[1].trim()
        } else return null
        val q = pair.first.trim().trimEnd('؟', '?', '.', '!')
        val a = pair.second.trim()
        if (q.length !in 4..240 || a.length !in 1..1200) return null
        return q to a
    }

    fun bestMatch(query: String, candidates: List<StoredQa>): StoredQa? {
        val normalized = normalize(query)
        if (normalized.length < 3) return null
        return candidates.asSequence()
            .filter { it.statusEligible() }
            .map { it to similarity(normalized, it.normalizedQuestion) }
            .filter { it.second >= 0.52 }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun StoredQa.statusEligible() = scope == "personal"

    private fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isBlank() || b.isBlank()) return 0.0
        val at = a.split(' ').toSet()
        val bt = b.split(' ').toSet()
        val union = (at + bt).size
        val overlap = at.intersect(bt).size.toDouble() / max(1, union)
        val edit = 1.0 - levenshtein(a, b).toDouble() / max(a.length, b.length)
        return overlap * 0.72 + edit * 0.28
    }

    private fun levenshtein(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1, previous[j] + cost)
            }
            previous = current
        }
        return previous[b.length]
    }
}

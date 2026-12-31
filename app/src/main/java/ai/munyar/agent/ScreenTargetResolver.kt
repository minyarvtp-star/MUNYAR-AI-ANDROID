package ai.munyar.agent

/**
 * Resolves a user/model label to one current accessibility candidate.
 *
 * Matching is deliberately conservative: exact normalized matches win; otherwise a
 * single containment match is accepted. Ambiguous labels are rejected rather than
 * guessing which control the user meant.
 */
internal object ScreenTargetResolver {
    fun normalize(value: String): String = value.trim().lowercase()
        .replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
        .replace("أ", "ا").replace("إ", "ا").replace("آ", "ا")
        .replace("ى", "ي").replace("ة", "ه")
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        .replace(Regex("\\s+"), " ")

    fun <T> uniqueMatch(candidates: List<T>, query: String, label: (T) -> String): T? {
        val wanted = normalize(query)
        if (wanted.length < 2) return null
        val usable = candidates.mapNotNull { item ->
            val normalized = normalize(label(item))
            if (normalized.isBlank()) null else item to normalized
        }
        val exact = usable.filter { it.second == wanted }
        if (exact.size == 1) return exact.single().first
        if (exact.size > 1) return null
        val partial = usable.filter { it.second.contains(wanted) || wanted.contains(it.second) }
        return partial.singleOrNull()?.first
    }
}

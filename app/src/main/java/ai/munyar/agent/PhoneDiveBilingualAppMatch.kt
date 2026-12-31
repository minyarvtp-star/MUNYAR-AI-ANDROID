/*
 * MUNYAR BRAIN — bilingual app-name matcher
 * Adapted from PhoneDive Apps.kt.
 * Copyright (C) 2026 Omar Altamimi (عمر التميمي)
 * Original: https://github.com/tamtom/phonedive
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This file is a modified derivative under GNU GPLv3 and PhoneDive Section 7(b)
 * attribution terms. Keep this notice and the in-app About attribution.
 */
package ai.munyar.agent

/** Text normalization retained from the PhoneDive bilingual app-matching engine. */
private object PhoneDiveWords {
    private val tashkeel = Regex("[\\u064B-\\u065F\\u0670\\u0640]")
    private val punctuation = Regex("[\\p{Punct}،؟؛«»“”…]")

    fun norm(text: String): String = text.lowercase()
        .replace(tashkeel, "")
        .replace('أ', 'ا').replace('إ', 'ا').replace('آ', 'ا').replace('ٱ', 'ا')
        .replace('ى', 'ي').replace('ة', 'ه').replace('ؤ', 'و').replace('ئ', 'ي')
        .replace(punctuation, " ")
        .split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")

    fun hasArabic(text: String) = text.any { it in '\\u0600'..'\\u06FF' }
}

object PhoneDiveBilingualAppMatch {
    data class MatchScore(
        val totalPoints: Int,
        val distinctiveMatches: Int,
        val distinctiveTotal: Int,
        val matchedQueryTokens: Int,
        val totalQueryTokens: Int,
        val appTokenCount: Int,
    ) {
        val isConfident: Boolean get() {
            if (totalQueryTokens == 0) return false
            if (distinctiveTotal == 0) return false
            if (distinctiveMatches == 0) return false
            val distinctRatio = distinctiveMatches.toDouble() / distinctiveTotal.toDouble()
            return distinctRatio >= 0.65 && totalPoints >= 3
        }
    }

    private val wrappersPrefix = listOf("تطبيق ", "برنامج ", "ابلكيشن ", "اب ", "the ", "app ", "application ")
    private val wrappersSuffix = listOf(" تطبيق", " برنامج", " app", " application")
    private val stopTokens = setOf("of", "the", "for", "and", "in", "by", "my", "on", "to", "في", "من", "على")

    // Generic category words: boost a match when paired with a distinctive brand word,
    // but NEVER auto-launch an app on their own when a distinctive brand token failed to match.
    private val categorySynonyms: Map<String, Set<String>> = mapOf(
        "بن" to setOf("coffee", "cafe", "roastery", "beans"),
        "قهوه" to setOf("coffee", "cafe", "roastery"),
        "كوفي" to setOf("coffee", "cafe"),
        "كافيه" to setOf("cafe", "coffee"),
        "بنك" to setOf("bank", "banking"),
        "مصرف" to setOf("bank", "banking"),
        "طيران" to setOf("airlines", "airways", "air", "fly", "flights"),
        "خطوط" to setOf("airlines", "airways", "air"),
        "توصيل" to setOf("delivery", "express"),
        "مطعم" to setOf("restaurant", "food", "eat"),
        "مطاعم" to setOf("restaurant", "food", "eat"),
        "صيدليه" to setOf("pharmacy", "med", "pharma"),
        "سوق" to setOf("market", "store", "shop", "sooq", "souq", "mall"),
        "متجر" to setOf("store", "shop", "market", "mall"),
        "كاش" to setOf("cash", "pay", "wallet"),
        "باي" to setOf("pay", "wallet"),
        "محفظه" to setOf("wallet", "pay"),
        "دفع" to setOf("pay", "payment"),
        "موبايل" to setOf("mobile"),
        "جوال" to setOf("mobile"),
        "بزنس" to setOf("business"),
        "اعمال" to setOf("business"),
        "سفر" to setOf("travel", "flights", "trip"),
        "رحلات" to setOf("flights", "travel", "trip"),
        "اخبار" to setOf("news"),
        "طقس" to setOf("weather"),
        "رياضه" to setOf("sports", "sport"),
        "كوره" to setOf("football", "soccer", "sport"),
        "سياره" to setOf("car", "ride", "drive"),
        "تاكسي" to setOf("taxi", "ride", "cab"),
        "صحه" to setOf("health", "medical"),
        "طبي" to setOf("medical", "clinic", "health"),
        "بيت" to setOf("house", "home", "beit"),
        "البيت" to setOf("house", "home", "beit"),
        "ماء" to setOf("water"),
        "مياه" to setOf("water"),
        "قران" to setOf("quran"),
        "القران" to setOf("quran"),
        "صلاه" to setOf("prayer", "salat"),
        "اذان" to setOf("athan", "azan", "prayer"),
        "coffee" to setOf("coffee", "cafe"),
        "cafe" to setOf("cafe", "coffee"),
        "bank" to setOf("bank", "banking"),
        "airlines" to setOf("airlines", "airways", "air", "fly"),
        "pharmacy" to setOf("pharmacy", "pharma"),
        "store" to setOf("store", "shop", "market"),
        "delivery" to setOf("delivery", "express"),
        "mobile" to setOf("mobile"),
        "business" to setOf("business"),
    )

    // Distinctive bilingual concepts (count as brand/proper-noun matches!)
    private val distinctiveSynonyms: Map<String, Set<String>> = mapOf(
        "اردن" to setOf("jordan", "jordanian", "jo"),
        "الاردن" to setOf("jordan", "jordanian", "jo"),
        "اردني" to setOf("jordanian", "jordan"),
        "الاردني" to setOf("jordanian", "jordan"),
        "اردنيه" to setOf("jordanian", "jordan"),
        "الاردنيه" to setOf("jordanian", "jordan"),
        "سعودي" to setOf("saudi", "saudia", "ksa"),
        "السعودي" to setOf("saudi", "saudia", "ksa"),
        "السعوديه" to setOf("saudia", "saudi", "ksa"),
        "امارات" to setOf("emirates", "uae"),
        "الامارات" to setOf("emirates", "uae"),
        "عربي" to setOf("arab", "arabi", "arabic"),
        "العربي" to setOf("arab", "arabi", "arabic"),
        "العربيه" to setOf("arab", "arabic", "arabi"),
        "اسلامي" to setOf("islamic"),
        "الاسلامي" to setOf("islamic"),
        "الاسلاميه" to setOf("islamic"),
        "ملكي" to setOf("royal"),
        "الملكيه" to setOf("royal"),
        "وطني" to setOf("national", "watani"),
        "الوطني" to setOf("national", "watani"),
        "تجاري" to setOf("commercial", "tijari"),
        "التجاري" to setOf("commercial", "tijari"),
        "اسكان" to setOf("housing", "iskan"),
        "الاسكان" to setOf("housing", "iskan"),
        "اتحاد" to setOf("etihad", "union"),
        "الاتحاد" to setOf("etihad", "union"),
        "مفتوح" to setOf("open"),
        "المفتوح" to setOf("open"),
        "السوق" to setOf("sooq", "souq", "market"),
    )

    fun stripWrappers(norm: String): String {
        var s = norm.trim()
        var changed = true
        while (changed) {
            changed = false
            for (p in wrappersPrefix) {
                if (s.startsWith(p)) { s = s.removePrefix(p).trim(); changed = true }
            }
            for (suf in wrappersSuffix) {
                if (s.endsWith(suf)) { s = s.removeSuffix(suf).trim(); changed = true }
            }
        }
        return s
    }

    fun phoneticKey(raw: String): String {
        val s = PhoneDiveWords.norm(raw)
            .replace("ph", "f")
            .replace(" ", "")
            .replace("-", "")
            .replace("_", "")
        val sb = StringBuilder(s.length)
        var prev = '\u0000'
        for (ch in s) {
            val m = when (ch) {
                'u' -> 'o'
                'e', 'y' -> 'i'
                'c', 'q' -> 'k'
                'z' -> 's'
                else -> ch
            }
            if (m != prev) {
                sb.append(m)
                prev = m
            }
        }
        return sb.toString()
    }

    fun editDistance(a: String, b: String): Int {
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + cost)
            }
            val tmp = prev; prev = curr; curr = tmp
        }
        return prev[b.length]
    }

    /** Consonant skeleton shared across Arabic and Latin scripts, preserving vowel-initial words via 'A'. */
    fun skeleton(rawWord: String): String {
        val w = PhoneDiveWords.norm(rawWord).replace(" ", "")
        if (w.isEmpty()) return ""
        val pre = if (PhoneDiveWords.hasArabic(w)) w else w
            .replace("tion", "xn")
            .replace("sion", "xn")
            .replace("sh", "x")
            .replace("ch", "x")
            .replace("kh", "k")
            .replace("gh", "j")
            .replace("ph", "f")
            .replace("th", "t")
            .replace("ck", "k")
            .replace("qu", "k")
            .replace("wh", "w")
        // Collapse adjacent duplicate letters BEFORE dropping vowels (so "Noon" -> "non" -> "nn", "Dukkan" -> "dukan" -> "dkn").
        val dedup = StringBuilder(pre.length)
        var last = '\u0000'
        for (ch in pre) {
            if (ch != last) { dedup.append(ch); last = ch }
        }
        val d = dedup.toString()
        val sb = StringBuilder(d.length)
        val first = d.firstOrNull() ?: return ""
        if (first in "aeiouاع") sb.append('A')
        for (i in d.indices) {
            val ch = d[i]
            val isTrailingH = i == d.lastIndex && d.length >= 3 && (ch == 'h' || ch == 'ه')
            if (isTrailingH) continue
            val mapped: Char? = when (ch) {
                'ب', 'b', 'p' -> 'b'
                'ت', 'ط', 'ث', 't' -> 't'
                'ج', 'غ', 'g', 'j' -> 'j'
                'ح', 'ه', 'h' -> 'h'
                'خ', 'ك', 'ق', 'c', 'k', 'q' -> 'k'
                'د', 'ذ', 'ض', 'ظ', 'd' -> 'd'
                'ر', 'r' -> 'r'
                'ز', 'س', 'ص', 's', 'z' -> 's'
                'ش', 'x' -> 'x'
                'ف', 'f', 'v' -> 'f'
                'ل', 'l' -> 'l'
                'م', 'm' -> 'm'
                'ن', 'n' -> 'n'
                in '0'..'9' -> ch
                else -> null // vowels & glottals (a e i o u y w ا و ي ع ء)
            }
            if (mapped != null) sb.append(mapped)
        }
        return sb.toString()
    }

    private data class TokenRepr(
        val raw: String,
        val isGeneric: Boolean,
        val words: Set<String>,
        val skeletons: Set<String>,
    )

    private fun tokenizeForMatch(text: String): List<TokenRepr> {
        val rawParts = stripWrappers(PhoneDiveWords.norm(text)).split(' ').filter { it.isNotEmpty() }
        if (rawParts.isEmpty()) return emptyList()
        // Merge possessive/plural split "'s" (e.g., "Dimitri's" -> ["dimitri", "s"] -> ["dimitris"])
        val merged = ArrayList<String>(rawParts.size)
        for (p in rawParts) {
            if (p == "s" && merged.isNotEmpty() && !PhoneDiveWords.hasArabic(merged.last())) {
                merged[merged.lastIndex] = merged.last() + "s"
            } else {
                merged += p
            }
        }
        val out = ArrayList<TokenRepr>()
        var i = 0
        while (i < merged.size) {
            val cur = merged[i]
            if (cur in stopTokens) { i++; continue }
            // Merge "al"/"el"/"ال" + following word into one compound token ("Al Ameed" -> lAmd + Amd).
            if ((cur == "al" || cur == "el" || cur == "ال") && i + 1 < merged.size) {
                val next = merged[i + 1]
                val combined = "$cur$next"
                out += buildTokenRepr(combined, bareOverride = next, hasArticle = true)
                i += 2
                continue
            }
            val arArticle = PhoneDiveWords.hasArabic(cur) && cur.startsWith("ال") && cur.length >= 4
            val enArticle = !PhoneDiveWords.hasArabic(cur) && (cur.startsWith("al") || cur.startsWith("el")) && cur.length >= 5
            val bare = when {
                arArticle -> cur.drop(2)
                enArticle -> cur.drop(2)
                else -> null
            }
            out += buildTokenRepr(cur, bareOverride = bare, hasArticle = arArticle || enArticle)
            i++
        }
        return out
    }

    private fun buildTokenRepr(raw: String, bareOverride: String?, hasArticle: Boolean): TokenRepr {
        val isGeneric = raw in categorySynonyms || (bareOverride != null && bareOverride in categorySynonyms)
        val words = LinkedHashSet<String>()
        words += raw
        if (bareOverride != null) words += bareOverride
        categorySynonyms[raw]?.let { words.addAll(it) }
        if (bareOverride != null) categorySynonyms[bareOverride]?.let { words.addAll(it) }
        distinctiveSynonyms[raw]?.let { words.addAll(it) }
        if (bareOverride != null) distinctiveSynonyms[bareOverride]?.let { words.addAll(it) }

        val skels = LinkedHashSet<String>()
        if (hasArticle && bareOverride != null) {
            val bareSk = skeleton(bareOverride)
            if (bareSk.isNotEmpty()) {
                skels += bareSk
                skels += "l$bareSk"
            }
        } else {
            val sk = skeleton(raw)
            if (sk.isNotEmpty()) skels += sk
        }
        return TokenRepr(raw = raw, isGeneric = isGeneric, words = words, skeletons = skels)
    }

    private fun tokenSimilarity(q: TokenRepr, a: TokenRepr): Int {
        // 1. Direct normalized word or bilingual concept synonym match
        if (q.words.any { it in a.words }) return if (q.isGeneric) 1 else 3
        // 2. Shared Arabic<->Latin consonant skeleton match
        for (qs in q.skeletons) {
            if (qs.length < 3) continue
            for (as_ in a.skeletons) {
                if (as_.length < 3) continue
                if (qs == as_) return if (q.isGeneric) 1 else 3
                val minLen = minOf(qs.length, as_.length)
                if (minLen >= 4 && (qs.startsWith(as_) || as_.startsWith(qs))) return if (q.isGeneric) 1 else 2
                if (minLen >= 5) {
                    val maxD = if (minLen >= 7) 2 else 1
                    if (editDistance(qs, as_) <= maxD) return if (q.isGeneric) 1 else 2
                }
            }
        }
        return 0
    }

    fun scorePair(query: String, appLabel: String): MatchScore {
        val qTokens = tokenizeForMatch(query)
        val aTokens = tokenizeForMatch(appLabel)
        if (qTokens.isEmpty() || aTokens.isEmpty()) return MatchScore(0, 0, 0, 0, qTokens.size, aTokens.size)
        // Also compare whole-string skeletons (handles "Al Ameed" vs "العميد", "Cap Cut" vs "كاب كات", "AlRajhi" vs "الراجحي")
        val fullQ = skeleton(stripWrappers(PhoneDiveWords.norm(query)).replace(" ", ""))
        val fullA = skeleton(stripWrappers(PhoneDiveWords.norm(appLabel)).replace(" ", ""))
        var totalPoints = 0
        var distinctiveMatches = 0
        var distinctiveTotal = 0
        var matchedQueryTokens = 0
        for (qt in qTokens) {
            if (!qt.isGeneric) distinctiveTotal++
            var best = 0
            for (at in aTokens) {
                val s = tokenSimilarity(qt, at)
                if (s > best) best = s
            }
            if (best > 0) {
                totalPoints += best
                matchedQueryTokens++
                if (!qt.isGeneric) distinctiveMatches++
            }
        }
        if (fullQ.length >= 4 && fullA.length >= 4) {
            val maxD = if (minOf(fullQ.length, fullA.length) >= 7) 2 else 1
            if (fullQ == fullA) {
                totalPoints += 4
                if (distinctiveMatches == 0 && distinctiveTotal > 0) distinctiveMatches = distinctiveTotal
                if (matchedQueryTokens == 0) matchedQueryTokens = qTokens.size
            } else if (editDistance(fullQ, fullA) <= maxD) {
                totalPoints += 3
                if (distinctiveMatches == 0 && distinctiveTotal > 0) distinctiveMatches = distinctiveTotal
                if (matchedQueryTokens == 0) matchedQueryTokens = qTokens.size
            }
        }
        return MatchScore(totalPoints, distinctiveMatches, distinctiveTotal, matchedQueryTokens, qTokens.size, aTokens.size)
    }

    fun <T> bestMatch(query: String, candidates: List<Pair<String, T>>): T? {
        var bestScore: MatchScore? = null
        var bestLen = Int.MAX_VALUE
        var bestValue: T? = null
        for ((label, value) in candidates) {
            val sc = scorePair(query, label)
            if (!sc.isConfident) continue
            val better = bestScore == null ||
                sc.distinctiveMatches > bestScore.distinctiveMatches ||
                (sc.distinctiveMatches == bestScore.distinctiveMatches && sc.totalPoints > bestScore.totalPoints) ||
                (sc.distinctiveMatches == bestScore.distinctiveMatches && sc.totalPoints == bestScore.totalPoints && sc.appTokenCount < bestScore.appTokenCount) ||
                (sc.distinctiveMatches == bestScore.distinctiveMatches && sc.totalPoints == bestScore.totalPoints && sc.appTokenCount == bestScore.appTokenCount && label.length < bestLen)
            if (better) {
                bestScore = sc
                bestLen = label.length
                bestValue = value
            }
        }
        return bestValue
    }
}


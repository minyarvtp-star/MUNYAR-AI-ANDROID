package ai.munyar.agent

import java.text.Normalizer
import java.util.Locale

/** Lightweight, fully offline conversational layer. It complements, but does not replace, a language model. */
data class DialogueTurn(val role: String, val text: String)

class DialogueEngine {
    fun reply(input: String, history: List<DialogueTurn> = emptyList()): String {
        val raw = input.trim()
        if (raw.isBlank()) return "أنا معك. اكتب اللي حاب تحكي عنه."
        val q = normalize(raw)
        val previousUser = history.lastOrNull { it.role == "user" }?.text.orEmpty()
        val previousAssistant = history.lastOrNull { it.role == "assistant" }?.text.orEmpty()
        val topic = extractTopic(raw)
        return when {
            startsAny(q, "مرحبا", "اهلا", "هلا", "السلام عليكم", "صباح الخير", "مساء الخير") -> choose(raw, listOf("أهلاً فيك! كيف ماشي يومك؟", "يا هلا 😊 شو حاب نحكي اليوم؟", "وعليكم السلام ورحمة الله، نورت. كيفك؟"))
            containsAny(q, "كيفك", "كيف حالك", "شو اخبارك", "كيف امورك", "كيف يومك") -> choose(raw, listOf("أنا تمام وجاهز أسمعك وأحكي معك. إنت كيفك؟", "بخير، والأحلى إننا عم نحكي 😊 كيف أمورك إنت؟", "أنا جاهز للدردشة. خبرني، كيف كان يومك؟"))
            containsAny(q, "شكرا", "شكراً", "يسلمو", "مشكور", "يعطيك العافيه") -> choose(raw, listOf("العفو، من عيوني! في شي ثاني حاب نحكي فيه؟", "تكرم، أنا موجود.", "ولا يهمك 😊"))
            containsAny(q, "مع السلامه", "باي", "تصبح على خير", "الى اللقاء") -> choose(raw, listOf("مع السلامة! دير بالك على حالك.", "تصبح على خير، ومنحكي قريباً.", "إلى اللقاء، سعدت بالحكي معك."))
            containsAny(q, "نكت", "ضحكني", "احكيلي نكته", "بدي اضحك", "بدّي اضحك") -> "مرة واحد اشترى ساعة ضد الماء… صار يسألها كل يوم: قديش ضايل للمطر؟ 😄"
            containsAny(q, "زهقان", "ملان", "طفشان", "حاسس بالملل", "حاسة بالملل") -> "خلينا نغيّر الجو! بدك نحكي بموضوع غريب، نلعب أسئلة سريعة، ولا أقولك فكرة تعملها هلأ؟"
            containsAny(q, "زعلان", "مضايق", "متضايق", "مخنوق", "حزين") -> "آسف إنك عم تمر بشعور صعب. إذا بتحب، احكيلي شو صار؛ رح أسمعك بدون أحكام."
            containsAny(q, "معصب", "غضبان", "مقهور", "مستفز") -> "واضح إن في شي مضايقك. خذ راحتك واحكيلي شو اللي صار، ومنفكر فيه بهدوء."
            containsAny(q, "بحبك", "احبك", "بتحبني") -> "كلامك لطيف 😊 أنا ما عندي مشاعر بشرية، بس بقدر أكون رفيق محادثة وأسمعك وأساعدك."
            containsAny(q, "مين انت", "من انت", "شو انت", "احكيلي عن نفسك", "عرفني عن نفسك") -> "أنا MUNYAR BRAIN، مساعد محادثة محلي. بقدر أتذكر المعرفة اللي نتعلمها ونربطها، وأحاول أخلي الحوار طبيعي ومفيد. ولسه عم نطوّر قدراتي خطوة بخطوة."
            containsAny(q, "شو بتقدر", "ماذا تستطيع", "كيف بتساعدني", "شو بتعمل") -> "بقدر أحاورك، أساعدك ترتّب أفكارك، أشرح مفاهيم، وأسترجع المعلومات اللي انحفظت بذاكرتي. وإذا احتجنا معلومة أحدث، ممكن نبحث عنها لما يكون الاتصال مفعّلاً."
            isShortFollowUp(q) && previousAssistant.isNotBlank() -> "أكيد، خليني أوضح أكثر. لما حكيت: «" + previousAssistant.take(180) + "»، أي جزء حاب أفصّله؟"
            containsAny(q, "ليش", "لماذا", "كيف يعني", "وضح", "فهمني", "شو قصدك") && previousAssistant.isNotBlank() -> "سؤالك مرتبط باللي حكينا عنه قبل شوي. قصدي إن: «" + previousAssistant.take(220) + "». إذا بتحددلي النقطة اللي مو واضحة بشرحها بطريقة أبسط."
            q == "نعم" || q == "اه" || q == "اي" || q == "تمام" -> if (previousAssistant.isNotBlank()) "تمام 😊 بدك نكمل من هون، ولا ننتقل لموضوع ثاني؟" else "حلو! شو حاب نبدأ فيه؟"
            q == "لا" || q == "لأ" || q == "مو" -> "ولا يهمك. احكيلي شو الأنسب إلك أو شو بتحب نغيّر."
            else -> {
                val follow = when {
                    topic.isNotBlank() && previousUser.isNotBlank() && normalize(previousUser).contains(normalize(topic)) -> "واضح إننا مكملين بموضوع $topic. "
                    topic.isNotBlank() -> "موضوع $topic مهم. "
                    else -> ""
                }
                val responses = listOf("احكيلي أكثر، حاب أفهم وجهة نظرك. شو أهم نقطة بالموضوع؟", "فهمت عليك مبدئياً. شو اللي خلاك تفكر بهالطريقة؟", "ممكن نحكي فيها من أكثر من زاوية. إنت شو رأيك الشخصي؟", "خلينا نفكك الفكرة شوي شوي. شو الجزء اللي بدك نبدأ منه؟", "وصلتني فكرتك. عندك مثال من الواقع يوضحها أكثر؟")
                follow + responses[q.hashCode().absoluteValueSafe() % responses.size]
            }
        }
    }

    private fun normalize(value: String): String {
        val noMarks = Normalizer.normalize(value, Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        return noMarks.lowercase(Locale.ROOT).replace(Regex("[أإآٱ]"), "ا").replace('ى', 'ي').replace(Regex("[ًٌٍَُِّْـ]"), "").replace(Regex("[^\\p{L}\\p{N}\\s]"), " ").replace(Regex("\\s+"), " ").trim()
    }
    private fun startsAny(value: String, vararg terms: String) = terms.any { value.startsWith(normalize(it)) }
    private fun containsAny(value: String, vararg terms: String) = terms.any { normalize(it) in value }
    private fun isShortFollowUp(value: String) = value in setOf("ليش", "لماذا", "كيف", "وبعدين", "وبعدها", "شو يعني", "كيف هيك", "عنجد")
    private fun extractTopic(value: String): String = value.split(Regex("\\s+")).filter { it.length >= 4 && it !in setOf("يعني", "اللي", "هذا", "هاي", "عندي", "عندك", "ممكن", "بدي", "حابب") }.take(3).joinToString(" ")
    private fun choose(seed: String, options: List<String>): String = options[seed.hashCode().absoluteValueSafe() % options.size]
    private fun Int.absoluteValueSafe(): Int = if (this == Int.MIN_VALUE) 0 else kotlin.math.abs(this)
}

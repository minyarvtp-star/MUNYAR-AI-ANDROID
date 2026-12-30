package ai.munyar.agent

import java.text.Normalizer
import java.util.Locale

/** Offline retrieval-and-rules dialogue layer. It is deliberately honest about its limits. */
data class DialogueTurn(val role: String, val text: String)

private data class DialoguePattern(
    val phrases: List<String>,
    val responses: List<String>,
    val followUp: Boolean = false
)

class DialogueEngine {
    private val patterns = listOf(
        DialoguePattern(listOf("مرحبا", "اهلا", "هلا", "السلام عليكم", "صباح الخير", "مساء الخير"), listOf("أهلاً فيك! كيف ماشي يومك؟", "يا هلا 😊 شو حاب نحكي اليوم؟", "وعليكم السلام ورحمة الله، نورت. كيفك؟")),
        DialoguePattern(listOf("كيفك", "كيف حالك", "شو اخبارك", "كيف امورك", "كيف يومك"), listOf("أنا تمام وجاهز أسمعك وأحكي معك. إنت كيفك؟", "بخير، والأحلى إننا عم نحكي 😊 كيف أمورك إنت؟", "أنا جاهز للدردشة. خبرني، كيف كان يومك؟")),
        DialoguePattern(listOf("شكرا", "شكراً", "يسلمو", "مشكور", "يعطيك العافيه"), listOf("العفو، من عيوني! في شي ثاني حاب نحكي فيه؟", "تكرم، أنا موجود.", "ولا يهمك 😊")),
        DialoguePattern(listOf("مع السلامه", "باي", "تصبح على خير", "الى اللقاء"), listOf("مع السلامة! دير بالك على حالك.", "تصبح على خير، ومنحكي قريباً.", "إلى اللقاء، سعدت بالحكي معك.")),
        DialoguePattern(listOf("نكت", "ضحكني", "احكيلي نكته", "بدي اضحك"), listOf("مرة واحد اشترى ساعة ضد الماء… صار يسألها كل يوم: قديش ضايل للمطر؟ 😄", "مرة واحد سأل صاحبه: ليش الكمبيوتر بردان؟ قاله: فاتح Windows 😄")),
        DialoguePattern(listOf("زهقان", "ملان", "طفشان", "حاسس بالملل", "حاسة بالملل"), listOf("خلينا نغيّر الجو! بدك نحكي بموضوع غريب، نلعب أسئلة سريعة، ولا أقولك فكرة تعملها هلأ؟", "طيب نكسر الملل 😊 اختار موضوع عشوائي ومنبلش فيه.")),
        DialoguePattern(listOf("زعلان", "مضايق", "متضايق", "مخنوق", "حزين"), listOf("آسف إنك عم تمر بشعور صعب. إذا بتحب، احكيلي شو صار؛ رح أسمعك بدون أحكام.", "أنا معك. شو أكثر شي مضايقك بهالموضوع؟")),
        DialoguePattern(listOf("معصب", "غضبان", "مقهور", "مستفز"), listOf("واضح إن في شي مضايقك. خذ راحتك واحكيلي شو اللي صار، ومنفكر فيه بهدوء.")),
        DialoguePattern(listOf("بحبك", "احبك", "بتحبني"), listOf("كلامك لطيف 😊 أنا ما عندي مشاعر بشرية، بس بقدر أكون رفيق محادثة وأسمعك وأساعدك.")),
        DialoguePattern(listOf("مين انت", "من انت", "شو انت", "احكيلي عن نفسك"), listOf("أنا MUNYAR BRAIN، مساعد محادثة محلي. عندي محرك معرفة وذاكرة وقواعد حوار، وعم نطوّر قدراتي خطوة بخطوة.")),
        DialoguePattern(listOf("شو بتقدر", "ماذا تستطيع", "كيف بتساعدني", "شو بتعمل"), listOf("بقدر أحاورك، أساعدك ترتّب أفكارك، وأسترجع المعلومات اللي انحفظت بذاكرتي. بعض المهام المتقدمة تحتاج نماذج إضافية أو اتصالاً اختيارياً.")),
        DialoguePattern(listOf("رأيك", "شو رايك", "ما رأيك"), listOf("بقدر أساعدك تقارن الإيجابيات والسلبيات، لكن حتى أعطيك رأياً مفيداً بدي أعرف هدفك والظروف المحيطة.")),
        DialoguePattern(listOf("ساعدني", "محتاج مساعده", "بدي مساعده"), listOf("أكيد. احكيلي شو المشكلة أو الهدف، ومنقسمه لخطوات صغيرة وواضحة.")),
        DialoguePattern(listOf("ما فهمت", "مش فاهم", "مو فاهم", "مش واضح"), listOf("ولا يهمك. خليني أبسّطها: أي جزء تحديداً حسّيته معقد؟")),
        DialoguePattern(listOf("احكي", "نكمل", "كمل"), listOf("أكيد، نكمل. آخر موضوع كنا نحكي فيه هو: «{topic}». شو بتحب نضيف عليه؟"), true)
    )

    fun reply(input: String, history: List<DialogueTurn> = emptyList()): String {
        val raw = input.trim()
        if (raw.isBlank()) return "أنا معك. اكتب اللي حاب تحكي عنه."
        val normalized = normalize(raw)
        val previousAssistant = history.lastOrNull { it.role == "assistant" }?.text.orEmpty()
        val previousUser = history.lastOrNull { it.role == "user" }?.text.orEmpty()
        val recentTopic = extractTopic(previousUser).ifBlank { extractTopic(previousAssistant) }

        if (isShortFollowUp(normalized) && previousAssistant.isNotBlank()) {
            return when (normalized) {
                "ليش", "لماذا" -> "سؤال بمحله. قصدي من كلامي السابق: «${previousAssistant.take(200)}». أي نقطة بدك نوضح سببها؟"
                "كيف", "كيف يعني", "شو يعني", "شو قصدك", "وضح", "فهمني" -> "خليني أوضح أكثر. حكيت قبل شوي: «${previousAssistant.take(200)}». شو الجزء اللي بدك أفصّله؟"
                else -> "أكيد، نكمل من موضوعنا السابق${recentTopic.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""}. شو النقطة التالية؟"
            }
        }

        val exact = patterns.firstOrNull { pattern -> pattern.phrases.any { phrase -> phraseMatches(normalized, normalize(phrase)) } }
        if (exact != null) {
            val response = choose(raw, exact.responses)
            return if (exact.followUp && recentTopic.isNotBlank()) response.replace("{topic}", recentTopic) else response.replace("«{topic}»", "الموضوع اللي كنا نحكي فيه")
        }

        if (normalized in setOf("نعم", "اه", "اي", "تمام", "موافق")) {
            return if (previousAssistant.isNotBlank()) "تمام 😊 بدك نكمل من هون، ولا ننتقل لموضوع ثاني؟" else "حلو! شو حاب نبدأ فيه؟"
        }
        if (normalized in setOf("لا", "لأ", "مو")) return "ولا يهمك. احكيلي شو الأنسب إلك أو شو بتحب نغيّر."

        val topic = extractTopic(raw)
        val priorTopic = extractTopic(previousUser)
        val prefix = if (topic.isNotBlank() && priorTopic.isNotBlank() && overlap(topic, priorTopic)) {
            "واضح إننا مكملين بموضوع $topic. "
        } else if (topic.isNotBlank()) {
            "بالنسبة لموضوع $topic، "
        } else ""

        val responses = listOf(
            "احكيلي أكثر، حاب أفهم وجهة نظرك. شو أهم نقطة بالموضوع؟",
            "فهمت عليك مبدئياً. شو اللي خلاك تفكر بهالطريقة؟",
            "ممكن نحكي فيها من أكثر من زاوية. إنت شو رأيك الشخصي؟",
            "خلينا نفكك الفكرة شوي شوي. شو الجزء اللي بدك نبدأ منه؟",
            "وصلتني فكرتك. عندك مثال من الواقع يوضحها أكثر؟",
            "هاي نقطة تستحق النقاش. شو النتيجة اللي بتتمنى نوصل إلها؟"
        )
        return prefix + choose(raw, responses)
    }

    private fun normalize(value: String): String {
        val decomposed = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return decomposed.lowercase(Locale.ROOT)
            .replace(Regex("[أإآٱ]"), "ا")
            .replace('ى', 'ي')
            .replace('ة', 'ه')
            .replace(Regex("[ـًٌٍَُِّْ]"), "")
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), " ")
            .replace(Regex("\\s+"), " ").trim()
    }

    private fun phraseMatches(text: String, phrase: String): Boolean =
        text == phrase || " $text ".contains(" $phrase ")

    private fun isShortFollowUp(value: String): Boolean =
        value in setOf("ليش", "لماذا", "كيف", "كيف يعني", "شو يعني", "شو قصدك", "وضح", "فهمني", "وبعدين", "وبعدها", "عنجد")

    private fun extractTopic(value: String): String = normalize(value).split(Regex("\\s+"))
        .filter { it.length >= 4 && it !in stopWords }
        .take(4).joinToString(" ")

    private fun overlap(a: String, b: String): Boolean =
        a.split(" ").any { token -> token.length > 3 && b.contains(token) }

    private fun choose(seed: String, options: List<String>): String =
        options[seed.hashCode().absoluteValueSafe() % options.size]

    private fun Int.absoluteValueSafe(): Int = if (this == Int.MIN_VALUE) 0 else kotlin.math.abs(this)

    private val stopWords = setOf("يعني", "اللي", "هذا", "هاي", "عندي", "عندك", "ممكن", "بدي", "حابب", "حاب", "على", "الى", "من", "في", "كان", "كانت", "انه", "انها")
}

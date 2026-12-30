package ai.munyar.agent

import org.junit.Assert.assertTrue
import org.junit.Test

class DialogueEngineTest {
    private val engine = DialogueEngine()

    @Test fun respondsToGreetingInArabic() {
        assertTrue(engine.reply("مرحبا").contains("أهلاً") || engine.reply("مرحبا").contains("يا هلا"))
    }

    @Test fun handlesEmotionWithEmpathy() {
        val reply = engine.reply("أنا زعلان اليوم")
        assertTrue(reply.contains("احكيلي") || reply.contains("مضايقك"))
    }

    @Test fun usesConversationContextForWhyFollowUp() {
        val reply = engine.reply("ليش؟", listOf(
            DialogueTurn("user", "أنا متردد أبدأ"),
            DialogueTurn("assistant", "ممكن نرتب الخيارات ونقارن بينها.")
        ))
        assertTrue(reply.contains("ممكن نرتب الخيارات"))
    }

    @Test fun usesPreviousTopicWhenAskedToContinue() {
        val reply = engine.reply("نكمل", listOf(
            DialogueTurn("user", "خلينا نحكي عن البرمجة"),
            DialogueTurn("assistant", "أكيد، شو حاب تعرف؟")
        ))
        assertTrue(reply.contains("البرمجه"))
    }

    @Test fun doesNotClaimHumanFeelings() {
        assertTrue(engine.reply("بتحبني؟").contains("ما عندي مشاعر بشرية"))
    }

    @Test fun avoidsSubstringFalsePositiveForGreeting() {
        val reply = engine.reply("هذا مشروع جديد")
        assertTrue(!reply.contains("أهلاً فيك"))
    }

    @Test fun providesGenericConversationResponse() {
        assertTrue(engine.reply("عندي فكرة جديدة للمشروع").isNotBlank())
    }

    @Test fun handlesArabicNormalization() {
        assertTrue(engine.reply("أَهْلًا").contains("أهلاً") || engine.reply("أَهْلًا").contains("يا هلا"))
    }
}

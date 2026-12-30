package ai.munyar.agent

import org.junit.Assert.assertTrue
import org.junit.Test

class DialogueEngineTest {
    private val engine = DialogueEngine()

    @Test fun respondsToGreetingInArabic() {
        assertTrue(engine.reply("مرحبا").isNotBlank())
    }

    @Test fun handlesEmotionWithEmpathy() {
        val reply = engine.reply("أنا زعلان اليوم")
        assertTrue(reply.contains("احكيلي") || reply.contains("شعور"))
    }

    @Test fun usesConversationContextForFollowUp() {
        val reply = engine.reply("ليش؟", listOf(
            DialogueTurn("user", "أنا متردد أبدأ"),
            DialogueTurn("assistant", "ممكن نرتب الخيارات ونقارن بينها.")
        ))
        assertTrue(reply.contains("ممكن نرتب الخيارات"))
    }

    @Test fun doesNotClaimHumanFeelings() {
        assertTrue(engine.reply("بتحبني؟").contains("ما عندي مشاعر بشرية"))
    }

    @Test fun providesGenericConversationResponse() {
        assertTrue(engine.reply("عندي فكرة جديدة للمشروع").isNotBlank())
    }
}

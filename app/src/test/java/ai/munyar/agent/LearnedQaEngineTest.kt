package ai.munyar.agent

import org.junit.Assert.*
import org.junit.Test

class LearnedQaEngineTest {
    @Test fun parsesLabeledArabicQuestionAndAnswer() {
        val parsed = LearnedQaEngine.parseTeaching("علّمني سؤال: ما عاصمة الأردن؟ جواب: عمّان")
        assertEquals("ما عاصمة الأردن", parsed?.first)
        assertEquals("عمّان", parsed?.second)
    }

    @Test fun parsesCompactTeachingSyntax() {
        val parsed = LearnedQaEngine.parseTeaching("علمني: كم 2 + 2؟ | 4")
        assertEquals("كم 2 + 2", parsed?.first)
        assertEquals("4", parsed?.second)
    }

    @Test fun normalizesArabicDiacriticsAndCommonQuestionWords() {
        assertEquals(LearnedQaEngine.normalize("ما هي عاصمة الأردن؟"), LearnedQaEngine.normalize("شو عاصمة الاردن"))
    }

    @Test fun retrievesAnswerAfterQuestionRephrasing() {
        val saved = StoredQa("1", "ما هي عاصمة الأردن", LearnedQaEngine.normalize("ما هي عاصمة الأردن"), "عمّان", "personal", 0.85)
        val result = LearnedQaEngine.bestMatch("شو عاصمة الاردن؟", listOf(saved))
        assertEquals("عمّان", result?.answer)
    }

    @Test fun doesNotReturnUnrelatedQuestion() {
        val saved = StoredQa("1", "ما هي عاصمة الأردن", LearnedQaEngine.normalize("ما هي عاصمة الأردن"), "عمّان", "personal", 0.85)
        assertNull(LearnedQaEngine.bestMatch("كيف أزرع النعناع في البيت", listOf(saved)))
    }

    @Test fun doesNotUseSharedScopeAsPersonalMemory() {
        val shared = StoredQa("1", "ما هي عاصمة الأردن", LearnedQaEngine.normalize("ما هي عاصمة الأردن"), "عمّان", "shared", 0.9)
        assertNull(LearnedQaEngine.bestMatch("شو عاصمة الاردن", listOf(shared)))
    }

    @Test fun rejectsIncompleteTeaching() {
        assertNull(LearnedQaEngine.parseTeaching("علّمني سؤال: ما عاصمة الأردن؟"))
    }
    @Test fun recognizesUnvowelledAndEnglishTeachingPrefixes() {
        assertTrue(LearnedQaEngine.isTeachingCommand("علمني سؤال: ما عاصمة الأردن؟ جواب: عمّان"))
        assertTrue(LearnedQaEngine.isTeachingCommand("LEARN: What is 2 + 2? | 4"))
        assertTrue(LearnedQaEngine.isTeachingCommand("معلومة: الأرض كوكب"))
        assertTrue(LearnedQaEngine.isTeachingCommand("تذكّر سؤال: أين تقع عمّان؟ جواب: في الأردن"))
        assertFalse(LearnedQaEngine.isTeachingCommand("ما عاصمة الأردن؟"))
    }

    @Test fun parsesEnglishPrefixWithoutCaseMismatch() {
        val parsed = LearnedQaEngine.parseTeaching("LEARN: What is 2 + 2? | 4")
        assertEquals("What is 2 + 2", parsed?.first)
        assertEquals("4", parsed?.second)
    }

}

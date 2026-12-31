package ai.munyar.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScreenTargetResolverTest {
    @Test fun normalizesArabicDiacriticsAndAlefVariants() {
        assertEquals("اعدادات الهاتف", ScreenTargetResolver.normalize("إِعْدَادَاتُ الهاتف"))
    }

    @Test fun prefersOneExactMatchOverBroaderPartialMatches() {
        val selected = ScreenTargetResolver.uniqueMatch(
            listOf("Playlists", "Play", "Play next"), "Play"
        ) { it }
        assertEquals("Play", selected)
    }

    @Test fun rejectsAmbiguousPartialMatches() {
        val selected = ScreenTargetResolver.uniqueMatch(
            listOf("Playlists", "Play next"), "Play"
        ) { it }
        assertNull(selected)
    }

    @Test fun resolvesArabicVisibleTextWithoutDiacritics() {
        val selected = ScreenTargetResolver.uniqueMatch(
            listOf("الإعدادات", "المساعدة"), "الاعدادات"
        ) { it }
        assertEquals("الإعدادات", selected)
    }

    @Test fun rejectsRepeatedVisibleLabels() {
        val selected = ScreenTargetResolver.uniqueMatch(
            listOf("بحث", "بحث", "بحث متقدم"), "بحث"
        ) { it }
        assertNull(selected)
    }

    @Test fun rejectsEmptyAndVeryShortQueries() {
        assertNull(ScreenTargetResolver.uniqueMatch(listOf("OK"), " ", { it }))
        assertNull(ScreenTargetResolver.uniqueMatch(listOf("OK"), "x", { it }))
    }
}

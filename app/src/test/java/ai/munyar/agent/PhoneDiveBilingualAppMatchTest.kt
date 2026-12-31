package ai.munyar.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneDiveBilingualAppMatchTest {
    private val installed = listOf(
        "Al Ameed Coffee", "Starbucks Coffee", "Caribou Coffee", "Dimitri's Coffee",
        "Almosafer", "Shawarmer", "Bank of Jordan", "Jordan Islamic Bank", "Bank al Etihad",
        "Arab Bank", "Zain Cash", "Carrefour", "McDonald's", "Mrsool", "Jahez", "Shahid",
        "Dukkan", "CapCut", "Media", "Phone", "PhoneDive", "HungerStation", "AlRajhi"
    ).map { it to it }

    @Test
    fun matchesArabicSpokenBrandNamesToEnglishInstalledApps() {
        assertEquals("Al Ameed Coffee", PhoneDiveBilingualAppMatch.bestMatch("بن العميد", installed))
        assertEquals("Al Ameed Coffee", PhoneDiveBilingualAppMatch.bestMatch("تطبيق بن العميد", installed))
        assertEquals("Al Ameed Coffee", PhoneDiveBilingualAppMatch.bestMatch("العميد", installed))
        assertEquals("Al Ameed Coffee", PhoneDiveBilingualAppMatch.bestMatch("قهوة العميد", installed))
        assertEquals("Dimitri's Coffee", PhoneDiveBilingualAppMatch.bestMatch("قهوة ديمتريز", installed))
        assertEquals("Caribou Coffee", PhoneDiveBilingualAppMatch.bestMatch("كاريبو كوفي", installed))
        assertEquals("Starbucks Coffee", PhoneDiveBilingualAppMatch.bestMatch("ستاربكس", installed))
        assertEquals("Almosafer", PhoneDiveBilingualAppMatch.bestMatch("تطبيق المسافر", installed))
        assertEquals("Shawarmer", PhoneDiveBilingualAppMatch.bestMatch("شاورمر", installed))
        assertEquals("Bank of Jordan", PhoneDiveBilingualAppMatch.bestMatch("بنك الاردن", installed))
        assertEquals("Jordan Islamic Bank", PhoneDiveBilingualAppMatch.bestMatch("البنك الاسلامي الاردني", installed))
        assertEquals("Bank al Etihad", PhoneDiveBilingualAppMatch.bestMatch("بنك الاتحاد", installed))
        assertEquals("Arab Bank", PhoneDiveBilingualAppMatch.bestMatch("البنك العربي", installed))
        assertEquals("Zain Cash", PhoneDiveBilingualAppMatch.bestMatch("زين كاش", installed))
        assertEquals("Carrefour", PhoneDiveBilingualAppMatch.bestMatch("كارفور", installed))
        assertEquals("McDonald's", PhoneDiveBilingualAppMatch.bestMatch("ماكدونالدز", installed))
        assertEquals("Mrsool", PhoneDiveBilingualAppMatch.bestMatch("مرسول", installed))
        assertEquals("Jahez", PhoneDiveBilingualAppMatch.bestMatch("جاهز", installed))
        assertEquals("Shahid", PhoneDiveBilingualAppMatch.bestMatch("شاهد", installed))
        assertEquals("Dukkan", PhoneDiveBilingualAppMatch.bestMatch("دكان", installed))
        assertEquals("CapCut", PhoneDiveBilingualAppMatch.bestMatch("كاب كات", installed))
        assertEquals("HungerStation", PhoneDiveBilingualAppMatch.bestMatch("هنقرستيشن", installed))
        assertEquals("AlRajhi", PhoneDiveBilingualAppMatch.bestMatch("الراجحي", installed))
    }

    @Test
    fun rejectsGenericCategoryOnlyAndNonMatchingBrandQueries() {
        val withoutAmeed = installed.filter { it.first != "Al Ameed Coffee" }
        assertNull(PhoneDiveBilingualAppMatch.bestMatch("بن العميد", withoutAmeed))
        assertNull(PhoneDiveBilingualAppMatch.bestMatch("العميد", withoutAmeed))
    }
}

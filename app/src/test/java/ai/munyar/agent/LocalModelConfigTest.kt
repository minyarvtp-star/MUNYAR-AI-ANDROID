package ai.munyar.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelConfigTest {
    @Test
    fun modelDownloadUsesHttpsAndPublicApacheLicensedRepository() {
        assertTrue(LocalModelStore.MODEL_URL.startsWith("https://"))
        assertTrue(LocalModelStore.MODEL_URL.contains("huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/"))
    }

    @Test
    fun modelArtifactUsesLiteRtLmFormatAndExpectedContextVariant() {
        assertTrue(LocalModelStore.MODEL_NAME.endsWith(".litertlm"))
        assertTrue(LocalModelStore.MODEL_NAME.contains("ekv4096"))
        assertEquals(1_600_000_000L, LocalModelStore.EXPECTED_BYTES)
    }
}

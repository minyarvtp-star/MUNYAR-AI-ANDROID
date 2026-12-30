package ai.munyar.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelConfigTest {
    @Test
    fun modelDownloadUsesPinnedHttpsArtifactFromPublicRepository() {
        assertTrue(LocalModelStore.MODEL_URL.startsWith("https://"))
        assertTrue(LocalModelStore.MODEL_URL.contains("huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/"))
        assertTrue(LocalModelStore.MODEL_URL.contains("8c784d74ad0e9a6f1bdbdbc898682a50e7866727"))
    }

    @Test
    fun modelArtifactUsesExpectedLiteRtLmFileAndExactSize() {
        assertTrue(LocalModelStore.MODEL_NAME.endsWith(".litertlm"))
        assertTrue(LocalModelStore.MODEL_NAME.contains("ekv4096"))
        assertEquals(1_597_931_520L, LocalModelStore.EXPECTED_BYTES)
    }

    @Test
    fun modelSha256IsAValidExpectedDigest() {
        assertEquals(64, LocalModelStore.EXPECTED_SHA256.length)
        assertTrue(LocalModelStore.EXPECTED_SHA256.matches(Regex("[0-9a-f]{64}")))
        assertEquals(
            "2ac49902133f729199bbd23ad6714df32b20585c786f2546d2293cc371f35278",
            LocalModelStore.EXPECTED_SHA256
        )
    }
}

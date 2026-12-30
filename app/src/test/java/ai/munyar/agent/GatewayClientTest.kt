package ai.munyar.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class GatewayClientTest {
    @Test fun parsesSuccessfulGatewayReply() {
        assertEquals(
            "مرحباً",
            GatewayClient.decodeGatewayResponse("""{"reply":"مرحباً"}""", 200, true)
        )
    }

    @Test fun mapsServerErrorMessage() {
        val error = assertThrows(GatewayException::class.java) {
            GatewayClient.decodeGatewayResponse("""{"error":"تم بلوغ حصة Gemini"}""", 429, false)
        }
        assertEquals(429, error.statusCode)
        assertEquals("تم بلوغ حصة Gemini", error.message)
    }

    @Test fun rejectsEmptySuccessfulReply() {
        assertThrows(GatewayException::class.java) {
            GatewayClient.decodeGatewayResponse("""{"reply":""}""", 200, true)
        }
    }

    @Test fun rejectsMalformedSuccessfulPayload() {
        assertThrows(GatewayException::class.java) {
            GatewayClient.decodeGatewayResponse("not-json", 200, true)
        }
    }

    @Test fun rejectsNonTextReply() {
        assertThrows(GatewayException::class.java) {
            GatewayClient.decodeGatewayResponse("""{"reply":{"text":"hello"}}""", 200, true)
        }
    }
}

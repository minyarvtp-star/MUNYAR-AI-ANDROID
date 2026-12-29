package ai.munyar.core.security

/**
 * Contract only. Production implementation must use Android Keystore-backed
 * encryption and must never persist plaintext provider keys or log them.
 */
interface SecretStore {
    fun put(providerId: String, apiKey: CharArray)
    fun get(providerId: String): CharArray?
    fun remove(providerId: String)
}

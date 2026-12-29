package ai.munyar.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores provider credentials as AES-256-GCM ciphertext. The AES key is
 * non-exportable and protected by Android Keystore; only ciphertext is stored
 * in app-private preferences. API keys are never logged.
 */
class AndroidSecretStore(context: Context) : SecretStore {
    private val preferences = context.applicationContext
        .getSharedPreferences("munyar_secure_secrets", Context.MODE_PRIVATE)

    @Synchronized
    override fun put(providerId: String, apiKey: CharArray) {
        require(providerId.matches(Regex("[a-zA-Z0-9_.-]{1,64}"))) { "Invalid provider id" }
        require(apiKey.isNotEmpty()) { "API key must not be empty" }
        val plain = String(apiKey)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encrypted = cipher.doFinal(plain.toByteArray(StandardCharsets.UTF_8))
            val payload = cipher.iv + encrypted
            check(preferences.edit().putString(providerId, Base64.encodeToString(payload, Base64.NO_WRAP)).commit()) {
                "Unable to persist encrypted credential"
            }
        } finally {
            apiKey.fill('\u0000')
        }
    }

    @Synchronized
    override fun get(providerId: String): CharArray? {
        require(providerId.matches(Regex("[a-zA-Z0-9_.-]{1,64}"))) { "Invalid provider id" }
        val encoded = preferences.getString(providerId, null) ?: return null
        val payload = try { Base64.decode(encoded, Base64.NO_WRAP) } catch (_: IllegalArgumentException) {
            remove(providerId)
            return null
        }
        if (payload.size <= IV_LENGTH) {
            remove(providerId)
            return null
        }
        val iv = payload.copyOfRange(0, IV_LENGTH)
        val encrypted = payload.copyOfRange(IV_LENGTH, payload.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
        return String(cipher.doFinal(encrypted), StandardCharsets.UTF_8).toCharArray()
    }

    @Synchronized
    override fun remove(providerId: String) {
        require(providerId.matches(Regex("[a-zA-Z0-9_.-]{1,64}"))) { "Invalid provider id" }
        preferences.edit().remove(providerId).apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "munyar_provider_credentials_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
        const val TAG_BITS = 128
    }
}

package com.example.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Protects app-managed bridge authentication tokens using Android Keystore (AES-256-GCM).
 * Never logs raw tokens or stores plaintext secrets in Room.
 */
class KeystoreSecretManager(private val context: Context) {

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "nexa_agent_hub_bridge_aes_key"
        private const val PREFS_NAME = "nexa_keystore_vault"
        private const val KEY_ENCRYPTED_BRIDGE_TOKEN = "enc_bridge_token"
        private const val KEY_BRIDGE_TOKEN_IV = "enc_bridge_token_iv"
        private const val GCM_TAG_BITS = 128
        private const val TOKEN_BYTES = 32
    }

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun getOrCreateSecretKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    private var ephemeralFallbackToken: String? = null

    fun getOrCreateBridgeToken(): String {
        val existing = readDecryptedToken()
        if (existing != null) return existing
        return rotateBridgeToken()
    }

    fun rotateBridgeToken(): String {
        val rawBytes = ByteArray(TOKEN_BYTES)
        SecureRandom().nextBytes(rawBytes)
        val token = Base64.encodeToString(rawBytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

        val key = getOrCreateSecretKey()
        if (key != null) {
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val encrypted = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
                val iv = cipher.iv
                prefs.edit()
                    .putString(KEY_ENCRYPTED_BRIDGE_TOKEN, Base64.encodeToString(encrypted, Base64.NO_WRAP))
                    .putString(KEY_BRIDGE_TOKEN_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                    .apply()
                ephemeralFallbackToken = token
                return token
            } catch (_: Exception) {
                // Fall back to in-memory ephemeral token (never written in plaintext)
            }
        }
        ephemeralFallbackToken = token
        return token
    }

    fun getRedactedTokenPreview(): String {
        val token = getOrCreateBridgeToken()
        return if (token.length >= 8) {
            "${token.take(4)}••••••••${token.takeLast(4)}"
        } else {
            "••••••••"
        }
    }

    private fun readDecryptedToken(): String? {
        ephemeralFallbackToken?.let { return it }
        val encBase64 = prefs.getString(KEY_ENCRYPTED_BRIDGE_TOKEN, null) ?: return null
        val ivBase64 = prefs.getString(KEY_BRIDGE_TOKEN_IV, null) ?: return null
        val key = getOrCreateSecretKey() ?: return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val encrypted = Base64.decode(encBase64, Base64.NO_WRAP)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plain = String(cipher.doFinal(encrypted), Charsets.UTF_8)
            ephemeralFallbackToken = plain
            plain
        } catch (_: Exception) {
            null
        }
    }
}

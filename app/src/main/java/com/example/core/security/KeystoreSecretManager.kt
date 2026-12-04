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
    private val ephemeralSecretCache = java.util.concurrent.ConcurrentHashMap<String, String>()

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
        return redactPreview(getOrCreateBridgeToken())
    }

    fun redactPreview(raw: String): String {
        val trimmed = raw.trim()
        return when {
            trimmed.isEmpty() -> ""
            trimmed.length >= 10 -> "${trimmed.take(4)}••••${trimmed.takeLast(4)}"
            trimmed.length >= 4 -> "${trimmed.take(2)}••••"
            else -> "••••"
        }
    }

    fun endpointSecretKey(endpointId: String): String {
        val cleanId = endpointId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return "endpoint_api_key_$cleanId"
    }

    fun mcpAccessTokenKey(slug: String): String =
        "mcp_access_${slug.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"

    fun mcpRefreshTokenKey(slug: String): String =
        "mcp_refresh_${slug.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"

    fun mcpClientIdKey(slug: String): String =
        "mcp_client_id_${slug.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"

    fun mcpClientSecretKey(slug: String): String =
        "mcp_client_secret_${slug.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"

    fun mcpTokenEndpointKey(slug: String): String =
        "mcp_token_ep_${slug.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"

    fun mcpRevocationEndpointKey(slug: String): String =
        "mcp_revoke_ep_${slug.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"

    fun deleteMcpSecrets(slug: String) {
        deleteSecret(mcpAccessTokenKey(slug))
        deleteSecret(mcpRefreshTokenKey(slug))
        deleteSecret(mcpClientIdKey(slug))
        deleteSecret(mcpClientSecretKey(slug))
        deleteSecret(mcpTokenEndpointKey(slug))
        deleteSecret(mcpRevocationEndpointKey(slug))
    }

    fun saveSecret(secretKey: String, plaintext: String) {
        val safeName = sanitizeSecretName(secretKey)
        val trimmed = plaintext.trim()
        if (trimmed.isEmpty()) {
            deleteSecret(safeName)
            return
        }
        ephemeralSecretCache[safeName] = trimmed
        val key = getOrCreateSecretKey()
        if (key != null) {
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val encrypted = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
                val iv = cipher.iv
                prefs.edit()
                    .putString("sec_enc_$safeName", Base64.encodeToString(encrypted, Base64.NO_WRAP))
                    .putString("sec_iv_$safeName", Base64.encodeToString(iv, Base64.NO_WRAP))
                    .apply()
            } catch (_: Exception) {
                // Kept in memory only if Keystore cipher fails on host JVM
            }
        }
    }

    fun getSecret(secretKey: String): String? {
        val safeName = sanitizeSecretName(secretKey)
        ephemeralSecretCache[safeName]?.let { return it }
        val encBase64 = prefs.getString("sec_enc_$safeName", null) ?: return null
        val ivBase64 = prefs.getString("sec_iv_$safeName", null) ?: return null
        val key = getOrCreateSecretKey() ?: return null
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            val iv = Base64.decode(ivBase64, Base64.NO_WRAP)
            val encrypted = Base64.decode(encBase64, Base64.NO_WRAP)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plain = String(cipher.doFinal(encrypted), Charsets.UTF_8)
            ephemeralSecretCache[safeName] = plain
            plain
        } catch (_: Exception) {
            null
        }
    }

    fun hasSecret(secretKey: String): Boolean = !getSecret(secretKey).isNullOrBlank()

    fun deleteSecret(secretKey: String) {
        val safeName = sanitizeSecretName(secretKey)
        ephemeralSecretCache.remove(safeName)
        prefs.edit()
            .remove("sec_enc_$safeName")
            .remove("sec_iv_$safeName")
            .apply()
    }

    private fun sanitizeSecretName(raw: String): String {
        return raw.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "default_secret" }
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

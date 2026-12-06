package id.vern.antigravity.util

import android.content.SharedPreferences
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts sensitive settings and stored credentials using AES-GCM backed by
 * the Android Keystore, with seamless migration for legacy plaintext entries.
 */
object SecurePrefsHelper {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "antigravity_secret_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    const val ENC_PREFIX = "enc:v1:"

    private val lock = Any()

    fun isEncrypted(value: String?): Boolean =
        !value.isNullOrBlank() && value.startsWith(ENC_PREFIX)

    fun formatEncryptedPayload(iv: ByteArray, cipherText: ByteArray): String {
        val ivB64 = Base64.getEncoder().encodeToString(iv)
        val ctB64 = Base64.getEncoder().encodeToString(cipherText)
        return "$ENC_PREFIX$ivB64:$ctB64"
    }

    fun parseEncryptedPayload(payload: String): Pair<ByteArray, ByteArray>? {
        if (!payload.startsWith(ENC_PREFIX)) return null
        val rest = payload.removePrefix(ENC_PREFIX)
        val sep = rest.indexOf(':')
        if (sep <= 0 || sep >= rest.length - 1) return null
        return runCatching {
            val iv = Base64.getDecoder().decode(rest.substring(0, sep))
            val ct = Base64.getDecoder().decode(rest.substring(sep + 1))
            if (iv.isEmpty() || ct.isEmpty()) null else Pair(iv, ct)
        }.getOrNull()
    }

    fun encryptWithSecretKey(key: SecretKey, plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        val cipher = Cipher.getInstance(TRANSFORMATION)
        // Let JCA or explicit IV initialize depending on Keystore constraints
        val iv = ByteArray(GCM_IV_BYTES).also { SecureRandom().nextBytes(it) }
        return try {
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val generatedIv = cipher.iv
            val cipherText = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            formatEncryptedPayload(generatedIv, cipherText)
        } catch (_: Exception) {
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            val cipherText = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            formatEncryptedPayload(iv, cipherText)
        }
    }

    fun decryptWithSecretKey(key: SecretKey, payload: String): String? {
        if (payload.isEmpty()) return ""
        val parts = parseEncryptedPayload(payload) ?: return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, parts.first))
        val plainBytes = cipher.doFinal(parts.second)
        return String(plainBytes, Charsets.UTF_8)
    }

    private fun getOrCreateKeystoreKey(): SecretKey? = synchronized(lock) {
        try {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        setUnlockedDeviceRequired(false)
                    }
                }
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (e: Exception) {
            android.util.Log.w("SecurePrefs", "Keystore key unavailable: ${e.message}")
            null
        }
    }

    fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        val key = getOrCreateKeystoreKey() ?: return plaintext
        return runCatching { encryptWithSecretKey(key, plaintext) }.getOrElse { plaintext }
    }

    fun decryptOrNull(stored: String?): String? {
        if (stored.isNullOrEmpty()) return ""
        if (!isEncrypted(stored)) return stored
        val key = getOrCreateKeystoreKey() ?: return null
        return runCatching { decryptWithSecretKey(key, stored) }.getOrNull()
    }

    fun decrypt(stored: String?): String = decryptOrNull(stored).orEmpty()

    fun getSecretString(prefs: SharedPreferences, key: String, defaultValue: String = ""): String {
        val raw = prefs.getString(key, null) ?: return defaultValue
        if (raw.isEmpty()) return defaultValue
        if (!isEncrypted(raw)) {
            // Migrate plaintext secret into Keystore-encrypted form lazily.
            val encrypted = encrypt(raw)
            if (isEncrypted(encrypted)) {
                prefs.edit().putString(key, encrypted).apply()
            }
            return raw
        }
        return decrypt(raw).ifEmpty { defaultValue }
    }

    fun putSecretString(editor: SharedPreferences.Editor, key: String, plaintext: String) {
        val trimmed = plaintext.trim()
        if (trimmed.isEmpty()) {
            editor.remove(key)
        } else {
            editor.putString(key, encrypt(trimmed))
        }
    }
}

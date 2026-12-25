package io.github.asterlywin.navora.sources.network

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts/decrypts one secret. The real one is backed by Android Keystore. */
interface SecretCipher {
    fun encrypt(plain: ByteArray): ByteArray?
    fun decrypt(cipher: ByteArray): ByteArray?
}

/**
 * AES-256/GCM with a key that never leaves the Android Keystore.
 * Stored form is IV || ciphertext. Any failure returns null (the caller
 * treats it as "no saved password"), never a crash and never plaintext.
 */
class KeystoreCipher : SecretCipher {
    override fun encrypt(plain: ByteArray): ByteArray? = runCatching {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.iv + cipher.doFinal(plain)
    }.onFailure { Log.e(TAG, "Credential encrypt failed", it) }.getOrNull()

    override fun decrypt(cipher: ByteArray): ByteArray? = runCatching {
        if (cipher.size <= IV_BYTES) return null
        val iv = cipher.copyOfRange(0, IV_BYTES)
        val body = cipher.copyOfRange(IV_BYTES, cipher.size)
        val instance = Cipher.getInstance(TRANSFORMATION)
        instance.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, iv))
        instance.doFinal(body)
    }.onFailure { Log.e(TAG, "Credential decrypt failed", it) }.getOrNull()

    // Synchronized: two threads generating the key at once could replace
    // the alias, orphaning ciphertext written under the first key.
    @Synchronized
    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val TAG = "CredentialStore"
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "navora_network_credentials"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}

/**
 * Server passwords, encrypted at rest. The preferences file holds only
 * Base64 ciphertext; plaintext exists only in memory at connect time.
 * Nothing here is part of settings or the phase 5 backup.
 */
class CredentialStore(
    context: Context,
    private val cipher: SecretCipher = KeystoreCipher(),
) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun put(sourceId: String, password: String) {
        if (password.isEmpty()) {
            remove(sourceId)
            return
        }
        val encrypted = cipher.encrypt(password.encodeToByteArray()) ?: return
        prefs.edit()
            .putString(sourceId, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    fun get(sourceId: String): String? {
        val stored = prefs.getString(sourceId, null) ?: return null
        val bytes = runCatching { Base64.decode(stored, Base64.NO_WRAP) }.getOrNull()
            ?: return null
        return cipher.decrypt(bytes)?.decodeToString()
    }

    fun has(sourceId: String): Boolean = prefs.contains(sourceId)

    fun remove(sourceId: String) {
        prefs.edit().remove(sourceId).apply()
    }

    companion object {
        const val PREFS_NAME = "navora_network_credentials"
    }
}

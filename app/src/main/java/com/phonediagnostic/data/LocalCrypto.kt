package com.phonediagnostic.data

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
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts what the app keeps on disk (log, metric history, permission
 * snapshot) line by line with AES-256-GCM.
 *
 * The data key is random, and stored only wrapped by a key that lives in the
 * Android Keystore (hardware-backed where the phone has it) and never leaves
 * it. Unwrapping happens once per process, so each line costs only a software
 * AES operation rather than a Keystore round trip.
 *
 * If the Keystore is unusable (rare, broken vendor images) lines are stored as
 * before, in plain text inside the app's private storage, rather than the app
 * losing the feature. Lines written in plain text by earlier versions are still
 * read, and get re-encrypted the next time the file is rewritten.
 */
object LocalCrypto {

    private const val PREFIX = "e1:"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val WRAP_ALIAS = "phone_diagnostic_wrap"
    private const val PREFS = "local_crypto"
    private const val KEY_WRAPPED = "wrapped_data_key"
    private const val GCM_BITS = 128
    private const val IV_BYTES = 12

    @Volatile
    private var dataKey: SecretKey? = null
    @Volatile
    private var unavailable = false
    private val random = SecureRandom()

    fun init(context: Context) {
        if (dataKey != null || unavailable) return
        synchronized(this) {
            if (dataKey != null || unavailable) return
            dataKey = runCatching { loadOrCreate(context.applicationContext) }.getOrNull()
            if (dataKey == null) unavailable = true
        }
    }

    fun isEncrypted(line: String) = line.startsWith(PREFIX)

    fun encrypt(plain: String): String {
        val key = dataKey ?: return plain
        return runCatching {
            val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_BITS, iv))
            PREFIX + Base64.encodeToString(iv + cipher.doFinal(plain.toByteArray()), Base64.NO_WRAP)
        }.getOrDefault(plain)
    }

    /** Plain lines pass through; encrypted lines that cannot be read return null. */
    fun decrypt(line: String): String? {
        if (!isEncrypted(line)) return line
        val key = dataKey ?: return null
        return runCatching {
            val raw = Base64.decode(line.substring(PREFIX.length), Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_BITS, raw, 0, IV_BYTES))
            String(cipher.doFinal(raw, IV_BYTES, raw.size - IV_BYTES))
        }.getOrNull()
    }

    private fun loadOrCreate(context: Context): SecretKey {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val wrapKey = wrappingKey()
        prefs.getString(KEY_WRAPPED, null)?.let { stored ->
            val raw = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, wrapKey, GCMParameterSpec(GCM_BITS, raw, 0, IV_BYTES))
            return SecretKeySpec(cipher.doFinal(raw, IV_BYTES, raw.size - IV_BYTES), "AES")
        }
        val fresh = ByteArray(32).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, wrapKey)
        val wrapped = cipher.iv + cipher.doFinal(fresh)
        prefs.edit().putString(KEY_WRAPPED, Base64.encodeToString(wrapped, Base64.NO_WRAP)).commit()
        return SecretKeySpec(fresh, "AES")
    }

    private fun wrappingKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(WRAP_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        gen.init(
            KeyGenParameterSpec.Builder(
                WRAP_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }
}

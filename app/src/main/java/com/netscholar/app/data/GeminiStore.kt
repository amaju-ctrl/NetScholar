package com.netscholar.app.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the user's OWN Gemini key on this phone only, encrypted with a key from the Android Keystore.
 * It is never written to Firestore and never sent to NetScholar. Signing out wipes it.
 */
object GeminiStore {
    private const val ALIAS = "netscholar_gemini_key"
    private const val PREFS = "gemini_prefs"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        return cipher.iv + cipher.doFinal(plain)
    }

    private fun decrypt(data: ByteArray): ByteArray {
        val iv = data.copyOfRange(0, 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(data.copyOfRange(12, data.size))
    }

    fun hasKey(ctx: Context) = prefs(ctx).contains("k") && getKey(ctx) != null

    fun saveKey(ctx: Context, key: String) {
        val enc = Base64.encodeToString(encrypt(key.toByteArray()), Base64.NO_WRAP)
        prefs(ctx).edit().putString("k", enc).apply()
    }

    fun getKey(ctx: Context): String? =
        prefs(ctx).getString("k", null)?.let { runCatching { String(decrypt(Base64.decode(it, Base64.NO_WRAP))) }.getOrNull() }

    fun removeKey(ctx: Context) { prefs(ctx).edit().remove("k").remove("model").apply() }

    fun model(ctx: Context): String? = prefs(ctx).getString("model", null)
    fun setModel(ctx: Context, v: String?) { prefs(ctx).edit().putString("model", v).apply() }

    fun language(ctx: Context): String = prefs(ctx).getString("lang", "Simple English") ?: "Simple English"
    fun setLanguage(ctx: Context, v: String) { prefs(ctx).edit().putString("lang", v).apply() }

    fun clearAll(ctx: Context) {
        prefs(ctx).edit().clear().apply()
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
    }
}

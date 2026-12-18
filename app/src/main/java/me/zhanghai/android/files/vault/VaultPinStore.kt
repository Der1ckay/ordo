/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.vault

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import me.zhanghai.android.files.app.application

/**
 * App-specific four-digit PIN verifier. The verifier is an HMAC under a non-exportable Android
 * Keystore key, so the stored value cannot be used for an offline PIN dictionary attack.
 *
 * This PIN gates the app UI. Vault file encryption remains independently protected by the
 * existing Tink/Android Keystore streaming key.
 */
object VaultPinStore {
    private const val PREFERENCES = "vault_pin"
    private const val KEY_ALIAS = "file_explorer_vault_pin"
    private const val KEY_SALT = "salt"
    private const val KEY_VERIFIER = "verifier"
    private const val KEYSTORE = "AndroidKeyStore"
    private const val MAC_ALGORITHM = "HmacSHA256"
    private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
    private const val KEY_LOCKED_UNTIL = "locked_until"
    private const val KEY_LOCKOUT_LEVEL = "lockout_level"
    private const val MAX_ATTEMPTS = 5
    private const val BASE_LOCKOUT_MILLIS = 30_000L
    private const val MAX_LOCKOUT_MILLIS = 5 * 60_000L

    private val preferences
        get() = application.getSharedPreferences(PREFERENCES, 0)

    val isSet: Boolean
        get() = preferences.contains(KEY_SALT) && preferences.contains(KEY_VERIFIER)

    @Synchronized
    @Throws(Exception::class)
    fun setPin(pin: String) {
        require(pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }) { "PIN must contain four digits" }
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val verifier = calculateVerifier(getOrCreateKey(), salt, pin)
        check(
            preferences.edit()
                .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString(KEY_VERIFIER, Base64.encodeToString(verifier, Base64.NO_WRAP))
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putInt(KEY_LOCKOUT_LEVEL, 0)
                .remove(KEY_LOCKED_UNTIL)
                .commit()
        ) { "Could not save vault PIN" }
    }

    @Synchronized
    @Throws(Exception::class)
    fun verifyPin(pin: String): Boolean {
        if (pin.length != PIN_LENGTH || !pin.all { it in '0'..'9' }) return false
        val now = System.currentTimeMillis()
        if (now < preferences.getLong(KEY_LOCKED_UNTIL, 0L)) return false
        val saltText = preferences.getString(KEY_SALT, null) ?: return false
        val verifierText = preferences.getString(KEY_VERIFIER, null) ?: return false
        val key = getExistingKey() ?: return false
        val salt = Base64.decode(saltText, Base64.NO_WRAP)
        val expected = Base64.decode(verifierText, Base64.NO_WRAP)
        val actual = calculateVerifier(key, salt, pin)
        if (MessageDigest.isEqual(expected, actual)) {
            preferences.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putInt(KEY_LOCKOUT_LEVEL, 0)
                .remove(KEY_LOCKED_UNTIL)
                .apply()
            return true
        }
        val attempts = preferences.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        if (attempts >= MAX_ATTEMPTS) {
            val level = (preferences.getInt(KEY_LOCKOUT_LEVEL, 0) + 1).coerceAtMost(4)
            val duration = (BASE_LOCKOUT_MILLIS * (1L shl (level - 1)))
                .coerceAtMost(MAX_LOCKOUT_MILLIS)
            preferences.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putInt(KEY_LOCKOUT_LEVEL, level)
                .putLong(KEY_LOCKED_UNTIL, now + duration)
                .apply()
        } else {
            preferences.edit().putInt(KEY_FAILED_ATTEMPTS, attempts).apply()
        }
        return false
    }

    private fun calculateVerifier(key: SecretKey, salt: ByteArray, pin: String): ByteArray =
        Mac.getInstance(MAC_ALGORITHM).run {
            init(key)
            update(salt)
            doFinal(pin.toByteArray(Charsets.US_ASCII))
        }

    private fun getOrCreateKey(): SecretKey {
        getExistingKey()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build()
        )
        return generator.generateKey()
    }

    private fun getExistingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private const val PIN_LENGTH = 4
}

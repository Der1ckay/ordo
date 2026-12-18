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

    private val preferences
        get() = application.getSharedPreferences(PREFERENCES, 0)

    val isSet: Boolean
        get() = preferences.contains(KEY_SALT) && preferences.contains(KEY_VERIFIER)

    @Synchronized
    @Throws(Exception::class)
    fun setPin(pin: String) {
        require(pin.length == PIN_LENGTH && pin.all(Char::isDigit)) { "PIN must contain four digits" }
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        val verifier = calculateVerifier(getOrCreateKey(), salt, pin)
        check(
            preferences.edit()
                .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString(KEY_VERIFIER, Base64.encodeToString(verifier, Base64.NO_WRAP))
                .commit()
        ) { "Could not save vault PIN" }
    }

    @Synchronized
    @Throws(Exception::class)
    fun verifyPin(pin: String): Boolean {
        if (pin.length != PIN_LENGTH || !pin.all(Char::isDigit)) return false
        val saltText = preferences.getString(KEY_SALT, null) ?: return false
        val verifierText = preferences.getString(KEY_VERIFIER, null) ?: return false
        val key = getExistingKey() ?: return false
        val salt = Base64.decode(saltText, Base64.NO_WRAP)
        val expected = Base64.decode(verifierText, Base64.NO_WRAP)
        val actual = calculateVerifier(key, salt, pin)
        return MessageDigest.isEqual(expected, actual)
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

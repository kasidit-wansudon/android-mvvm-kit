package com.oakstack.mvvmkit.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties.BLOCK_MODE_GCM
import android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE
import android.security.keystore.KeyProperties.KEY_ALGORITHM_AES
import android.security.keystore.KeyProperties.PURPOSE_DECRYPT
import android.security.keystore.KeyProperties.PURPOSE_ENCRYPT
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject

internal interface Vault {
    fun seal(text: String): ByteArray

    /** Null if it cannot be read any more. */
    fun open(sealed: ByteArray): String?
}

/**
 * AES-GCM with a key that never leaves the Android Keystore. A copy of the database is worthless without
 * the device; that is also why it cannot be read after moving to a new phone.
 */
internal class KeystoreVault @Inject constructor() : Vault {
    // A key can become unusable and stay in the Keystore. Nobody could sign in any more until it is replaced.
    override fun seal(text: String): ByteArray = try {
        encrypt(text)
    } catch (_: GeneralSecurityException) {
        encryptWithNewKey(text)
    } catch (_: ProviderException) {
        encryptWithNewKey(text)
    }

    private fun encryptWithNewKey(text: String): ByteArray {
        keyStore().deleteEntry(ALIAS)
        return encrypt(text)
    }

    private fun encrypt(text: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return cipher.iv + cipher.doFinal(text.encodeToByteArray())
    }

    override fun open(sealed: ByteArray): String? = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, IV_LENGTH))
        cipher.doFinal(sealed, IV_LENGTH, sealed.size - IV_LENGTH).decodeToString()
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null // too short
    } catch (_: ProviderException) {
        null // how some devices report that the key is gone
    }

    @Synchronized
    private fun key(): SecretKey {
        (keyStore().getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, PURPOSE_ENCRYPT or PURPOSE_DECRYPT)
            .setBlockModes(BLOCK_MODE_GCM)
            .setEncryptionPaddings(ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
    }

    private fun keyStore() = KeyStore.getInstance(PROVIDER).apply { load(null) }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "session"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
    }
}

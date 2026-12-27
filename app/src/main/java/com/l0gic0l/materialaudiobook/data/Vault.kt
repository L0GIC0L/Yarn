package com.l0gic0l.materialaudiobook.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Locks passwords and keys of servers with a key that never leaves the phone's own keystore. */
interface Vault {
    /** Null when the phone cannot lock it. Then it is not to be written down. */
    fun seal(text: String): String?
    fun open(sealed: String): String?
}

class PhoneVault : Vault {
    private val key: SecretKey by lazy {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        store.getKey(NAME, null) as? SecretKey ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    override fun seal(text: String): String? = runCatching {
        val cipher = Cipher.getInstance(KIND).apply { init(Cipher.ENCRYPT_MODE, key) }
        Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }.getOrNull()

    override fun open(sealed: String): String? = runCatching {
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(KIND).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, IV)) }
        String(cipher.doFinal(bytes, IV, bytes.size - IV))
    }.getOrNull()

    private companion object {
        const val NAME = "servers"
        const val KIND = "AES/GCM/NoPadding"
        const val IV = 12
    }
}

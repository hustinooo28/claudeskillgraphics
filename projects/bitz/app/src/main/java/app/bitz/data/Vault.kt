package app.bitz.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts Bitz's data file with an AES-256-GCM key that lives in the Android Keystore
 * (hardware-backed on most phones). The key never leaves the Keystore and cannot be exported.
 */
object Vault {
    private const val ALIAS = "bitz_data_key_v1"
    private val MAGIC = byteArrayOf('B'.code.toByte(), 'Z'.code.toByte(), 1)

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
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

    fun encrypt(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return MAGIC + c.iv + c.doFinal(plain)
    }

    fun isEncrypted(bytes: ByteArray) = bytes.size > 15 && bytes.copyOfRange(0, 3).contentEquals(MAGIC)

    fun decrypt(bytes: ByteArray): ByteArray {
        val iv = bytes.copyOfRange(3, 15)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return c.doFinal(bytes, 15, bytes.size - 15)
    }

    fun destroyKey() {
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
    }
}

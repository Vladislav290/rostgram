package io.github.rostgram.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Secrets that lie on the phone: the key of the database and the keys of the chats with a phrase. They are encrypted
 * with a key that the security chip does not give away, so the files are useless on another device.
 */
class Vault(context: Context) {
    private val folder = File(context.noBackupFilesDir, "vault").apply { mkdirs() }

    private fun master(): SecretKey {
        val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        fun make(strong: Boolean): SecretKey {
            val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setIsStrongBoxBacked(strong)
                .build()
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec) }.generateKey()
        }
        return try {
            make(true)
        } catch (_: StrongBoxUnavailableException) {
            make(false)
        }
    }

    @Synchronized
    fun write(name: String, data: ByteArray) {
        val cipher = Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, master()) }
        val file = File(folder, name)
        val fresh = File(folder, "$name.new")
        fresh.outputStream().use { out ->
            out.write(cipher.iv)
            out.write(cipher.doFinal(data))
            out.fd.sync()
        }
        check(fresh.renameTo(file)) { "could not save $name" }
    }

    @Synchronized
    fun read(name: String): ByteArray? {
        val file = File(folder, name)
        if (!file.exists()) return null
        val all = file.readBytes()
        val cipher = Cipher.getInstance(MODE).apply { init(Cipher.DECRYPT_MODE, master(), GCMParameterSpec(128, all, 0, IV)) }
        return cipher.doFinal(all, IV, all.size - IV)
    }

    /** The name under which the key of an account lies. */
    fun database(slot: Int) = if (slot == 0) "database" else "database$slot"

    /** The key of TDLib's database. A damaged one is not replaced silently: that would lose the account. */
    fun key(slot: Int): ByteArray = read(database(slot)) ?: ByteArray(32).also {
        SecureRandom().nextBytes(it)
        write(database(slot), it)
    }

    @Synchronized
    fun forget(name: String) {
        File(folder, name).delete()
    }

    @Synchronized
    fun clear() {
        folder.listFiles()?.forEach { it.delete() }
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "rostgram"
        const val MODE = "AES/GCM/NoPadding"
        const val IV = 12
    }
}

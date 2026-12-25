package com.bringyour.network

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import org.json.JSONObject

/*
 * The pending account (PendingAccounts, owner decision 10) in the platform's
 * secure store: one file in the app's no-backup directory, sealed with
 * AES-256-GCM by a key that lives in the Android Keystore and never leaves
 * it. It holds a new network's token and two marks, never a recovery phrase.
 * Nothing here is backed up or moved to another device: the no-backup
 * directory is outside Auto Backup and device transfer, and a Keystore key
 * can't be exported. A file that doesn't open reads as none. Every method can
 * be called on any thread; one lock orders them.
 */
class AndroidPendingAccountStore(context: Context) : PendingAccountStore {

    private val file = File(context.applicationContext.noBackupFilesDir, FILE)
    private val stateLock = Any()

    override fun read(): PendingAccount? = synchronized(stateLock) {
        try {
            if (!file.exists()) {
                return null
            }
            val bytes = ByteBuffer.wrap(file.readBytes())
            val iv = ByteArray(bytes.get().toInt())
            bytes.get(iv)
            val sealed = ByteArray(bytes.remaining())
            bytes.get(sealed)
            val key = existingKey() ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            val json = JSONObject(String(cipher.doFinal(sealed), Charsets.UTF_8))
            PendingAccount(
                byJwt = json.getString("by_jwt"),
                networkId = json.getString("network_id"),
                phraseUnconfirmed = json.getBoolean("phrase_unconfirmed"),
                clientPending = json.getBoolean("client_pending"),
                createdAtMillis = json.getLong("created_at_millis"),
                // one an older version saved is a created network's
                newNetwork = json.optBoolean("new_network", true),
            )
        } catch (e: Exception) {
            null
        }
    }

    override fun write(account: PendingAccount): Boolean = synchronized(stateLock) {
        try {
            val json = JSONObject()
                .put("by_jwt", account.byJwt)
                .put("network_id", account.networkId)
                .put("phrase_unconfirmed", account.phraseUnconfirmed)
                .put("client_pending", account.clientPending)
                .put("created_at_millis", account.createdAtMillis)
                .put("new_network", account.newNetwork)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: newKey())
            val sealed = cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
            val iv = cipher.iv
            file.parentFile?.mkdirs()
            // written whole, then moved over the last one
            val partial = File(file.parentFile, FILE + "." + UUID.randomUUID() + ".partial")
            try {
                FileOutputStream(partial).use { out ->
                    out.write(byteArrayOf(iv.size.toByte()))
                    out.write(iv)
                    out.write(sealed)
                    out.fd.sync()
                }
                partial.renameTo(file)
            } finally {
                partial.delete()
            }
        } catch (e: Exception) {
            false
        }
    }

    override fun clear() {
        synchronized(stateLock) {
            file.delete()
        }
    }

    private fun existingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun newKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val FILE = "pending_account"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "urnetwork.pending_account"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
    }
}

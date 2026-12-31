package com.bringyour.network.ui.wallet

import android.content.Context
import android.os.UserManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SnFleetClaimStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/*
 * The sdk's secret store for a Top 200 spot (sdk SnFleetClaimStore,
 * apple/BTEASY.md, Claiming a Top 200 spot), on Android. The spot's key is a
 * second item beside the payout key, protected the same way: a file per
 * network id in the app's no-backup directory, sealed by an AES-256-GCM key
 * that lives in the Android Keystore under an alias of its own. Neither the
 * file nor the Keystore key is backed up or moved to another device.
 *
 * A sign out and the deletion of the recovery phrase leave it: the spot is
 * renewed with it. An account deletion takes it (forgetNetwork).
 *
 * A second key would lose the spot the first one registered, so an answer of
 * no key means there certainly is none, and a save never replaces an item.
 * Nothing here logs, and a seed is written nowhere but sealed.
 */
class AndroidSnFleetClaimStore(context: Context) : SnFleetClaimStore {

    private val appContext = context.applicationContext

    private val seeds = SnFleetSeedFiles(
        directory = File(appContext.noBackupFilesDir, DIRECTORY),
        sealer = KeystoreSeedSealer(),
        // before the first unlock after a restart the app's files are hidden
        storageUnlocked = { appContext.getSystemService(UserManager::class.java)?.isUserUnlocked == true },
    )

    override fun loadSnFleetHotkeySeed(networkId: String?): String = seeds.load(networkId)

    override fun saveSnFleetHotkeySeed(networkId: String?, seedHex: String?): Boolean = seeds.save(networkId, seedHex)

    /** The payout key's phrase, as its own store answers the person who is signed in. */
    override fun loadSnFleetColdkeyPhrase(networkId: String?): String =
        ownPayoutKeyPhrase(
            owner = networkId?.let { PayoutKeyOwner.active(appContext, it) },
            networkId = networkId,
            store = AndroidBittensorLocalKeyStore.shared(appContext),
        )

    /** Removes the network's spot key after an account deletion. False if it could not be shown gone. */
    fun forgetNetwork(networkId: String?): Boolean = seeds.forget(networkId)

    companion object {
        private const val DIRECTORY = "sn-fleet-hotkey"

        @Volatile
        private var instance: AndroidSnFleetClaimStore? = null

        /** The app's one store. */
        fun shared(context: Context): AndroidSnFleetClaimStore =
            instance ?: synchronized(this) {
                instance ?: AndroidSnFleetClaimStore(context).also { instance = it }
            }
    }
}

/** A seed as its file holds it: sealed, with its nonce. */
internal class SealedSeed(val iv: ByteArray, val sealed: ByteArray)

/** Seals a seed with a key that never leaves the device. Every call may throw. */
internal interface SnFleetSeedSealer {
    /** This device has secure storage at all. */
    fun available(): Boolean

    /** Seals [plain] with a new key under [alias]. */
    fun seal(alias: String, plain: ByteArray, associatedData: ByteArray): SealedSeed

    /** Opens what [seal] sealed, with the key under [alias]. */
    fun open(alias: String, seed: SealedSeed, associatedData: ByteArray): ByteArray

    /** Removes the key under [alias]: nothing it sealed opens again. */
    fun forget(alias: String)
}

/**
 * The rules of the spot key's store over a directory and a sealer, so they run
 * in plain JVM tests. Safe for concurrent use: one lock orders the calls.
 */
internal class SnFleetSeedFiles(
    private val directory: File,
    private val sealer: SnFleetSeedSealer,
    private val storageUnlocked: () -> Boolean,
) {
    private val stateLock = Any()

    // networks whose account was deleted: a claim that still ran then saves nothing after it
    private val forgotten = mutableSetOf<String>()

    /**
     * The network's seed; "" only when there certainly is none; else one of
     * the sdk's BittensorLocalKeyStore* answers.
     */
    fun load(networkId: String?): String {
        if (networkId.isNullOrEmpty()) {
            return Sdk.BittensorLocalKeyStoreUnavailable
        }
        synchronized(stateLock) {
            return loadWithLock(networkId)
        }
    }

    /** True once the seed is written and read back. Never replaces an item. */
    fun save(networkId: String?, seedHex: String?): Boolean {
        if (networkId.isNullOrEmpty() || seedHex.isNullOrEmpty()) {
            return false
        }
        synchronized(stateLock) {
            return try {
                val target = itemFile(networkId).toPath()
                // checked before a key is made: a new one would take the alias
                // the item there was sealed with
                if (networkId in forgotten || !storageUnlocked() || !Files.notExists(target)) {
                    return false
                }
                directory.mkdirs()
                val partial = File(directory, fileName(networkId) + "." + UUID.randomUUID() + PARTIAL_SUFFIX)
                try {
                    FileOutputStream(partial).use { out ->
                        out.write(sealWithLock(networkId, seedHex))
                        out.fd.sync()
                    }
                    // a move with no replace option refuses an item already there
                    Files.move(partial.toPath(), target)
                } finally {
                    partial.delete()
                }
                syncDirectory()
                if (loadWithLock(networkId) == seedHex) {
                    return true
                }
                // the sdk uses no seed it was told was not saved, so this one goes
                Files.deleteIfExists(target)
                false
            } catch (e: Exception) {
                false
            }
        }
    }

    /** Removes the network's seed for good. False if it could not be shown gone. */
    fun forget(networkId: String?): Boolean {
        if (networkId.isNullOrEmpty()) {
            return false
        }
        synchronized(stateLock) {
            forgotten.add(networkId)
            val target = itemFile(networkId).toPath()
            runCatching { Files.deleteIfExists(target) }
            // without its key no copy of the item opens, whether the file went or not
            runCatching { sealer.forget(keyAlias(networkId)) }
            return Files.notExists(target)
        }
    }

    private fun loadWithLock(networkId: String): String = try {
        val target = itemFile(networkId).toPath()
        when {
            // hidden files look absent
            !storageUnlocked() -> Sdk.BittensorLocalKeyStoreUnavailable
            // true only for a file known not to exist: one that can't be looked up is not known
            Files.notExists(target) -> if (sealer.available()) "" else Sdk.BittensorLocalKeyStoreAbsent
            else -> openWithLock(networkId, Files.readAllBytes(target)) ?: Sdk.BittensorLocalKeyStoreUnavailable
        }
    } catch (e: Exception) {
        Sdk.BittensorLocalKeyStoreUnavailable
    }

    private fun sealWithLock(networkId: String, seedHex: String): ByteArray {
        val plain = seedHex.toByteArray(Charsets.UTF_8)
        try {
            return encode(sealer.seal(keyAlias(networkId), plain, associatedData(networkId)))
        } finally {
            plain.fill(0)
        }
    }

    // null for a file this store did not write whole
    private fun openWithLock(networkId: String, bytes: ByteArray): String? {
        val seed = decode(bytes) ?: return null
        val plain = sealer.open(keyAlias(networkId), seed, associatedData(networkId))
        try {
            return String(plain, Charsets.UTF_8).takeIf { it.isNotEmpty() }
        } finally {
            plain.fill(0)
        }
    }

    // the move is on disk too before the seed registers anything. Best effort:
    // not every file system lets a directory be synced
    private fun syncDirectory() {
        runCatching {
            FileChannel.open(directory.toPath(), StandardOpenOption.READ).use { it.force(true) }
        }
    }

    // a hash of the network id names the file and the key, so no id can name a path
    private fun fileName(networkId: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest((NAME_CONTEXT + networkId).toByteArray(Charsets.UTF_8))
            .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    private fun itemFile(networkId: String): File = File(directory, fileName(networkId) + ITEM_SUFFIX)

    private fun keyAlias(networkId: String): String = KEY_ALIAS_PREFIX + fileName(networkId)

    // a file renamed to another network does not open
    private fun associatedData(networkId: String): ByteArray =
        (ASSOCIATED_DATA_CONTEXT + networkId).toByteArray(Charsets.UTF_8)

    private fun encode(seed: SealedSeed): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeByte(FORMAT)
            out.writeInt(seed.iv.size)
            out.write(seed.iv)
            out.writeInt(seed.sealed.size)
            out.write(seed.sealed)
        }
        return bytes.toByteArray()
    }

    private fun decode(bytes: ByteArray): SealedSeed? {
        DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            if (input.readByte().toInt() != FORMAT) {
                return null
            }
            val iv = readPart(input) ?: return null
            val sealed = readPart(input) ?: return null
            return if (input.available() == 0) SealedSeed(iv, sealed) else null
        }
    }

    private fun readPart(input: DataInputStream): ByteArray? {
        val size = input.readInt()
        if (size !in 1..MAX_PART_BYTES) {
            return null
        }
        return ByteArray(size).also { input.readFully(it) }
    }

    companion object {
        private const val FORMAT = 1
        private const val MAX_PART_BYTES = 4096
        private const val ITEM_SUFFIX = ".key"
        private const val PARTIAL_SUFFIX = ".partial"
        private const val KEY_ALIAS_PREFIX = "network.ur.sn-fleet-hotkey."
        private const val NAME_CONTEXT = "urnetwork sn fleet hotkey\u0000"
        private const val ASSOCIATED_DATA_CONTEXT = "urnetwork sn fleet hotkey v1\u0000"
    }
}

/** Seals with an AES-256-GCM key in the Android Keystore, one per alias. */
private class KeystoreSeedSealer : SnFleetSeedSealer {

    override fun available(): Boolean = try {
        KeyStore.getInstance(ANDROID_KEY_STORE)
        true
    } catch (e: KeyStoreException) {
        // no provider has one
        false
    }

    override fun seal(alias: String, plain: ByteArray, associatedData: ByteArray): SealedSeed {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, newKey(alias))
        cipher.updateAAD(associatedData)
        val sealed = cipher.doFinal(plain)
        return SealedSeed(cipher.iv, sealed)
    }

    override fun open(alias: String, seed: SealedSeed, associatedData: ByteArray): ByteArray {
        val key = (keyStore().getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
            ?: throw KeyStoreException("no key")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, seed.iv))
        cipher.updateAAD(associatedData)
        return cipher.doFinal(seed.sealed)
    }

    override fun forget(alias: String) {
        val keyStore = keyStore()
        if (keyStore.containsAlias(alias)) {
            keyStore.deleteEntry(alias)
        }
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

    private fun newKey(alias: String): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .setRandomizedEncryptionRequired(true)
                // the claim goes on by itself, with nobody there to authenticate
                .setUserAuthenticationRequired(false)
                .build()
        )
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEY_STORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_BITS = 256
        private const val TAG_BITS = 128
    }
}

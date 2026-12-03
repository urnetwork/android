package com.bringyour.network.sidecar

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarKeyStore
import com.bringyour.sdk.SidecarSecret
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * What the sidecar role's key store is held to (QD-702: no limit is a
 * constant). Its defaults are [default]'s alone.
 */
data class SidecarKeyStoreSettings(
    // The longest value the store keeps or reads back, in bytes of its base64
    // text: the core keeps U's wraps and a few keys here, each well under a
    // kilobyte, so 64 KiB refuses only a damaged or planted file.
    val valueMaxByteCount: Int,
    // What a sealed file may add to its value: the format's version, the iv
    // with its length and the AES-GCM tag, 256 bytes with room to spare.
    val sealOverheadMaxByteCount: Int,
) {
    companion object {
        fun default() = SidecarKeyStoreSettings(
            valueMaxByteCount = 64 * 1024,
            sealOverheadMaxByteCount = 256,
        )
    }
}

/**
 * Seals and opens one secret, bound to its associated data: AES-GCM under the
 * non-exportable AndroidKeyStore key in the app ([AndroidKeyStoreSecretCipher]),
 * a fake in the JVM tests. Each call throws when it cannot: no key, a tag that
 * does not match, a sealed value it does not read.
 */
interface SidecarSecretCipher {
    fun seal(plaintext: ByteArray, associatedData: ByteArray): ByteArray

    fun open(sealed: ByteArray, associatedData: ByteArray): ByteArray
}

/** A read of one secret: a SidecarSecret's status (the sdk's numbers) and, when Present, its value. */
data class SidecarSecretRead(
    val status: Int,
    val valueBase64: String = "",
)

/**
 * The sidecar role's secrets, each sealed by [cipher] into a file of its own
 * under [directory] (noBackupFilesDir/sidecar-keys, which Auto Backup leaves
 * out: §5.9, §18.4). The statuses are D-SDK-15's, as the sdk numbers them:
 *
 * - Locked while the user has not unlocked the device since it started (Direct
 *   Boot: the files are in credential encrypted storage), for every call;
 * - Absent only for a store that works and holds no such item: the file is
 *   known not to be there;
 * - Failed for anything the store cannot vouch for: a file it cannot read or
 *   open, a value its key does not open (another name's file, a damaged one, a
 *   lost key), a value past the settings' bound, or a fault of any kind.
 *
 * Locked and Failed create, overwrite and delete nothing. A file is bound to
 * its item's name by the cipher's associated data, so a file moved under
 * another name opens as Failed, never as another item. A write lands whole or
 * not at all (a synced temporary file moved over the old one).
 *
 * Never throws: the sdk calls it across gobind, where a thrown exception would
 * end the app. Safe for concurrent use: the sdk calls it on Go threads,
 * possibly several at once.
 */
class SidecarSecretFiles(
    private val directory: () -> File,
    private val cipher: SidecarSecretCipher,
    private val userUnlocked: () -> Boolean,
    private val settings: SidecarKeyStoreSettings = SidecarKeyStoreSettings.default(),
) {
    companion object {
        // the sealed file's format, its first byte
        const val FORMAT_VERSION: Byte = 1

        // what every file's associated data starts with, before the item's name
        const val ASSOCIATED_DATA_PREFIX = "urnetwork-android-sidecar-secret-v1"

        const val SEALED_SUFFIX = ".sealed"
        const val TEMPORARY_SUFFIX = ".tmp"
    }

    private val stateLock = Any()

    /** Keeps the value under name, replacing any earlier one: Ok, Locked or Failed. */
    fun put(name: String, valueBase64: String): Int = guardedWrite {
        if (valueBase64.length > settings.valueMaxByteCount) {
            return@guardedWrite Sdk.SidecarKeyStoreFailed
        }
        val plaintext = valueBase64.toByteArray(Charsets.UTF_8)
        try {
            val sealed = cipher.seal(plaintext, associatedData(name))
            val directoryPath = directory().toPath()
            Files.createDirectories(directoryPath)
            val path = sealedPath(directoryPath, name)
            val temporaryPath = temporaryPath(directoryPath, name)
            FileOutputStream(temporaryPath.toFile()).use { out ->
                out.write(byteArrayOf(FORMAT_VERSION))
                out.write(sealed)
                out.fd.sync()
            }
            Files.move(
                temporaryPath,
                path,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
            Sdk.SidecarKeyStoreOk
        } finally {
            plaintext.fill(0)
        }
    }

    /** The value under name, with its status: Present, Absent, Locked or Failed. */
    fun get(name: String): SidecarSecretRead {
        val failed = SidecarSecretRead(Sdk.SidecarSecretFailed)
        return try {
            synchronized(stateLock) {
                if (!userUnlocked()) {
                    return SidecarSecretRead(Sdk.SidecarSecretLocked)
                }
                val path = sealedPath(directory().toPath(), name)
                when {
                    Files.exists(path, LinkOption.NOFOLLOW_LINKS) -> read(path, name) ?: failed
                    // known not to be there; a path the store cannot stat is
                    // neither, and reads Failed below
                    Files.notExists(path, LinkOption.NOFOLLOW_LINKS) ->
                        SidecarSecretRead(Sdk.SidecarSecretAbsent)
                    else -> failed
                }
            }
        } catch (_: Throwable) {
            failed
        }
    }

    /** Deletes the value under name: Ok whether it was deleted or absent, else Locked or Failed. */
    fun delete(name: String): Int = guardedWrite {
        val directoryPath = directory().toPath()
        Files.deleteIfExists(temporaryPath(directoryPath, name))
        Files.deleteIfExists(sealedPath(directoryPath, name))
        Sdk.SidecarKeyStoreOk
    }

    // runs a write under the lock: Locked before the user's first unlock, and
    // Failed for anything that throws
    private fun guardedWrite(write: () -> Int): Int = try {
        synchronized(stateLock) {
            if (!userUnlocked()) {
                Sdk.SidecarKeyStoreLocked
            } else {
                write()
            }
        }
    } catch (_: Throwable) {
        Sdk.SidecarKeyStoreFailed
    }

    // the value of the regular file at path, opened for name; null where the
    // store cannot vouch for it
    private fun read(path: Path, name: String): SidecarSecretRead? {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            return null
        }
        val maxByteCount = settings.valueMaxByteCount.toLong() + settings.sealOverheadMaxByteCount
        if (Files.size(path) > maxByteCount) {
            return null
        }
        val bytes = Files.readAllBytes(path)
        if (bytes.size < 2 || bytes.size > maxByteCount || bytes[0] != FORMAT_VERSION) {
            return null
        }
        val plaintext = cipher.open(bytes.copyOfRange(1, bytes.size), associatedData(name))
        try {
            if (plaintext.isEmpty() || plaintext.size > settings.valueMaxByteCount) {
                return null
            }
            return SidecarSecretRead(Sdk.SidecarSecretPresent, String(plaintext, Charsets.UTF_8))
        } finally {
            plaintext.fill(0)
        }
    }

    // the item's file: its name's SHA-256, so any name the core makes is a
    // safe file name and the directory lists none of them
    private fun sealedPath(directoryPath: Path, name: String): Path =
        directoryPath.resolve(fileName(name) + SEALED_SUFFIX)

    private fun temporaryPath(directoryPath: Path, name: String): Path =
        directoryPath.resolve(fileName(name) + TEMPORARY_SUFFIX)

    private fun fileName(name: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(name.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private fun associatedData(name: String): ByteArray =
        (ASSOCIATED_DATA_PREFIX + "\u0000" + name).toByteArray(Charsets.UTF_8)
}

/**
 * AES-256-GCM under a key that never leaves AndroidKeyStore, made at the first
 * seal under [alias] and usable from the user's first unlock on: no lock-screen
 * authentication is asked of it, as the sidecar role runs only while the app is
 * open (owner decision 197). Its iv is the keystore's own, random for each
 * seal. Open never makes a key: a lost key opens nothing.
 */
class AndroidKeyStoreSecretCipher(
    private val alias: String,
) : SidecarSecretCipher {
    companion object {
        private const val PROVIDER = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_SIZE_BITS = 256
        private const val TAG_SIZE_BITS = 128
        private const val IV_SIZE_BYTES = 12
    }

    // one key generation at a time, so two first seals never make two keys
    // under the alias, the second replacing the first
    private val keyLock = Any()

    override fun seal(plaintext: ByteArray, associatedData: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key(create = true))
        cipher.updateAAD(associatedData)
        val ciphertext = cipher.doFinal(plaintext)
        val iv = cipher.iv
        check(iv != null && iv.size == IV_SIZE_BYTES) { "the keystore answered an unexpected iv" }
        return byteArrayOf(iv.size.toByte()) + iv + ciphertext
    }

    override fun open(sealed: ByteArray, associatedData: ByteArray): ByteArray {
        check(sealed.isNotEmpty() && sealed[0].toInt() == IV_SIZE_BYTES) { "not a sealed value" }
        check(sealed.size > 1 + IV_SIZE_BYTES) { "not a sealed value" }
        val key = checkNotNull(key(create = false)) { "no key under the alias" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            key,
            GCMParameterSpec(TAG_SIZE_BITS, sealed, 1, IV_SIZE_BYTES),
        )
        cipher.updateAAD(associatedData)
        return cipher.doFinal(sealed, 1 + IV_SIZE_BYTES, sealed.size - 1 - IV_SIZE_BYTES)
    }

    private fun key(create: Boolean): SecretKey? = synchronized(keyLock) {
        val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return@synchronized it }
        if (!create) {
            return@synchronized null
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_SIZE_BITS)
                .setRandomizedEncryptionRequired(true)
                .build(),
        )
        generator.generateKey()
    }
}

/**
 * The sdk's SidecarKeyStore (D-SDK-15) over [files]: the sdk calls it on Go
 * threads with base64 values and reads statuses, never an exception. A
 * SidecarSecret that cannot be made answers null, which the sdk reads as
 * Failed.
 */
class AndroidSidecarKeyStore(
    private val files: SidecarSecretFiles,
) : SidecarKeyStore {
    companion object {
        // the directory under noBackupFilesDir, and the AndroidKeyStore alias
        // of its key: the VPN component's forwarding keys have their own
        // (§5.9, android-ui-forwarding)
        const val DIRECTORY_NAME = "sidecar-keys"
        const val KEY_ALIAS = "network.ur.sidecar.keystore.v1"
    }

    override fun putSecret(name: String?, valueBase64: String?): Int {
        if (name.isNullOrEmpty() || valueBase64 == null) {
            return Sdk.SidecarKeyStoreFailed
        }
        return files.put(name, valueBase64)
    }

    override fun getSecret(name: String?): SidecarSecret? = try {
        val read = if (name.isNullOrEmpty()) {
            SidecarSecretRead(Sdk.SidecarSecretFailed)
        } else {
            files.get(name)
        }
        SidecarSecret().apply {
            status = read.status
            if (read.status == Sdk.SidecarSecretPresent) {
                valueBase64 = read.valueBase64
            }
        }
    } catch (_: Throwable) {
        null
    }

    override fun deleteSecret(name: String?): Int {
        if (name.isNullOrEmpty()) {
            return Sdk.SidecarKeyStoreFailed
        }
        return files.delete(name)
    }
}

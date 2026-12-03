package com.bringyour.network.sidecar

import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/**
 * The sidecar role's key store (D-SDK-15) over a fake cipher, in a temporary
 * directory: AndroidKeyStore itself needs a device, so the cipher seam stands
 * in for it, and the statuses are the store's own. Present for what it
 * sealed, Absent only for an item a working store knows is not there, Locked
 * before the user's first unlock, Failed for anything it cannot vouch for,
 * and never an exception.
 */
class AndroidSidecarKeyStoreTest {

    /**
     * A stand-in for AES-GCM: a tag over the associated data and the
     * plaintext, then the plaintext masked. It opens only what it sealed under
     * the same associated data, and fails as a lost key or a failing keystore
     * would.
     */
    private class FakeCipher : SidecarSecretCipher {
        var keyLost = false
        var sealFails = false
        var openThrowsError = false

        override fun seal(plaintext: ByteArray, associatedData: ByteArray): ByteArray {
            check(!sealFails) { "the keystore refused the key" }
            return tag(associatedData, plaintext) + mask(plaintext)
        }

        override fun open(sealed: ByteArray, associatedData: ByteArray): ByteArray {
            if (openThrowsError) {
                throw OutOfMemoryError("a fault below the cipher")
            }
            check(!keyLost) { "no key under the alias" }
            check(sealed.size > TAG_SIZE) { "not a sealed value" }
            val plaintext = mask(sealed.copyOfRange(TAG_SIZE, sealed.size))
            check(tag(associatedData, plaintext).contentEquals(sealed.copyOf(TAG_SIZE))) { "the tag does not match" }
            return plaintext
        }

        private fun tag(associatedData: ByteArray, plaintext: ByteArray): ByteArray =
            MessageDigest.getInstance("SHA-256").digest(associatedData + plaintext).copyOf(TAG_SIZE)

        private fun mask(bytes: ByteArray): ByteArray =
            ByteArray(bytes.size) { i -> (bytes[i].toInt() xor 0x5a).toByte() }

        companion object {
            const val TAG_SIZE = 16
        }
    }

    private val root: File = Files.createTempDirectory("sidecar-keys-test").toFile()
    private val directory = File(root, "sidecar-keys")
    private val cipher = FakeCipher()
    private var unlocked = true

    private fun store(
        directoryOf: () -> File = { directory },
        settings: SidecarKeyStoreSettings = SidecarKeyStoreSettings.default(),
    ) = SidecarSecretFiles(
        directory = directoryOf,
        cipher = cipher,
        userUnlocked = { unlocked },
        settings = settings,
    )

    // names as the core makes them (keys_unlock.go's unlockStoreItemName)
    private val name = "urnetwork-sidecar-v1/unlock/2f0c9a4e-7b1d-4c3a-9e5f-0a1b2c3d4e5f/1"
    private val otherName = "urnetwork-sidecar-v1/unlock/9d8c7b6a-5f4e-4d3c-8b2a-1f0e9d8c7b6a/1"
    private val value = "c2VhbGVkIGluIHRoZSB0ZXN0IGFsb25l"

    @After
    fun removeTheDirectory() {
        root.walkBottomUp().forEach { it.setWritable(true); it.setReadable(true); it.setExecutable(true) }
        root.deleteRecursively()
    }

    private fun sealedFiles(): List<File> =
        directory.listFiles()?.filter { it.name.endsWith(SidecarSecretFiles.SEALED_SUFFIX) }.orEmpty()

    @Test
    fun aValuePutIsReadBackPresent() {
        val store = store()

        assertEquals(Sdk.SidecarKeyStoreOk, store.put(name, value))
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretPresent, value), store.get(name))
        // a second put replaces the first
        assertEquals(Sdk.SidecarKeyStoreOk, store.put(name, "bmV3ZXI="))
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretPresent, "bmV3ZXI="), store.get(name))
        // one file for the item, whose name shows nothing of the item's
        val files = sealedFiles()
        assertEquals(1, files.size)
        assertFalse(files.single().name.contains("unlock"))
        assertFalse(String(files.single().readBytes(), Charsets.ISO_8859_1).contains("bmV3ZXI="))
        // and the values survive the store: a new one over the same files reads them
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretPresent, "bmV3ZXI="), store().get(name))
    }

    @Test
    fun anItemNeverPutIsAbsentInAWorkingStore() {
        // before the directory exists
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretAbsent), store().get(name))
        // and beside another item
        assertEquals(Sdk.SidecarKeyStoreOk, store().put(otherName, value))
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretAbsent), store().get(name))
    }

    @Test
    fun everyCallIsLockedBeforeTheUsersFirstUnlockAndChangesNothing() {
        val store = store()
        assertEquals(Sdk.SidecarKeyStoreOk, store.put(name, value))
        val before = sealedFiles().single().readBytes()

        unlocked = false
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretLocked), store.get(name))
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretLocked), store.get(otherName))
        assertEquals(Sdk.SidecarKeyStoreLocked, store.put(name, "bmV3ZXI="))
        assertEquals(Sdk.SidecarKeyStoreLocked, store.put(otherName, value))
        assertEquals(Sdk.SidecarKeyStoreLocked, store.delete(name))

        assertArrayEquals(before, sealedFiles().single().readBytes())
        unlocked = true
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretPresent, value), store.get(name))
    }

    @Test
    fun aValueTheKeyCannotOpenIsFailedNeverAbsent() {
        val store = store()
        assertEquals(Sdk.SidecarKeyStoreOk, store.put(name, value))

        cipher.keyLost = true
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretFailed), store.get(name))
        // an item never put still reads absent: the store knows it is not there
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretAbsent), store.get(otherName))
    }

    @Test
    fun aFileMovedUnderAnotherItemsNameIsFailed() {
        val store = store()
        assertEquals(Sdk.SidecarKeyStoreOk, store.put(name, value))
        assertEquals(Sdk.SidecarKeyStoreOk, store.put(otherName, "b3RoZXI="))
        val files = sealedFiles()
        // each item's file is bound to its name: swap the two
        val first = files[0].readBytes()
        files[0].writeBytes(files[1].readBytes())
        files[1].writeBytes(first)

        assertEquals(SidecarSecretRead(Sdk.SidecarSecretFailed), store.get(name))
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretFailed), store.get(otherName))
    }

    @Test
    fun aDamagedFileIsFailed() {
        val store = store()
        assertEquals(Sdk.SidecarKeyStoreOk, store.put(name, value))
        val file = sealedFiles().single()
        val sealed = file.readBytes()

        for (damaged in listOf(
            ByteArray(0),
            byteArrayOf(SidecarSecretFiles.FORMAT_VERSION),
            sealed.copyOf(sealed.size - 1),
            sealed.copyOf().also { it[0] = 7 },
            sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() },
        )) {
            file.writeBytes(damaged)
            assertEquals(damaged.size.toString(), SidecarSecretRead(Sdk.SidecarSecretFailed), store.get(name))
        }
    }

    @Test
    fun aPathTheStoreCannotStatIsFailedNeverAbsent() {
        // the directory is a file: nothing under it can be known to be absent
        directory.parentFile.mkdirs()
        directory.writeText("not a directory")

        assertEquals(SidecarSecretRead(Sdk.SidecarSecretFailed), store().get(name))
        assertEquals(Sdk.SidecarKeyStoreFailed, store().put(name, value))
        assertEquals(Sdk.SidecarKeyStoreFailed, store().delete(name))
    }

    @Test
    fun aSealThatFailsIsFailedAndKeepsTheOldValue() {
        val store = store()
        assertEquals(Sdk.SidecarKeyStoreOk, store.put(name, value))

        cipher.sealFails = true
        assertEquals(Sdk.SidecarKeyStoreFailed, store.put(name, "bmV3ZXI="))
        assertEquals(Sdk.SidecarKeyStoreFailed, store.put(otherName, value))

        assertEquals(SidecarSecretRead(Sdk.SidecarSecretPresent, value), store.get(name))
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretAbsent), store.get(otherName))
    }

    @Test
    fun deleteIsOkWhetherOrNotTheItemWasThere() {
        val store = store()
        assertEquals(Sdk.SidecarKeyStoreOk, store.delete(name))
        assertEquals(Sdk.SidecarKeyStoreOk, store.put(name, value))
        assertEquals(Sdk.SidecarKeyStoreOk, store.delete(name))
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretAbsent), store.get(name))
        assertTrue(sealedFiles().isEmpty())
        assertEquals(Sdk.SidecarKeyStoreOk, store.delete(name))
    }

    @Test
    fun aValuePastTheSettingsBoundIsFailed() {
        val settings = SidecarKeyStoreSettings(valueMaxByteCount = 16, sealOverheadMaxByteCount = 32)
        val store = store(settings = settings)

        assertEquals(Sdk.SidecarKeyStoreFailed, store.put(name, "A".repeat(17)))
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretAbsent), store.get(name))
        assertEquals(Sdk.SidecarKeyStoreOk, store.put(name, "A".repeat(16)))
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretPresent, "A".repeat(16)), store.get(name))

        // a file larger than any value it could hold is not read
        sealedFiles().single().writeBytes(ByteArray(16 + 32 + 1) { 1 })
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretFailed), store.get(name))
    }

    @Test
    fun theStoreNeverThrows() {
        val broken = store(directoryOf = { throw IllegalStateException("no files directory") })
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretFailed), broken.get(name))
        assertEquals(Sdk.SidecarKeyStoreFailed, broken.put(name, value))
        assertEquals(Sdk.SidecarKeyStoreFailed, broken.delete(name))

        val unlockUnknown = SidecarSecretFiles(
            directory = { directory },
            cipher = cipher,
            userUnlocked = { throw SecurityException("no user manager") },
        )
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretFailed), unlockUnknown.get(name))
        assertEquals(Sdk.SidecarKeyStoreFailed, unlockUnknown.put(name, value))

        val store = store()
        assertEquals(Sdk.SidecarKeyStoreOk, store.put(name, value))
        cipher.openThrowsError = true
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretFailed), store.get(name))
    }

    @Test
    fun theStatusesAreTheSdksNumbers() {
        // the store answers the sdk's numbers one for one (sdk sidecar_keystore.go)
        assertEquals(0, Sdk.SidecarKeyStoreFailed)
        assertEquals(1, Sdk.SidecarKeyStoreOk)
        assertEquals(4, Sdk.SidecarKeyStoreLocked)
        assertEquals(0, Sdk.SidecarSecretFailed)
        assertEquals(2, Sdk.SidecarSecretPresent)
        assertEquals(3, Sdk.SidecarSecretAbsent)
        assertEquals(4, Sdk.SidecarSecretLocked)
        // a store that sets nothing reads Failed
        assertEquals(Sdk.SidecarSecretFailed, SidecarSecretRead(0).status)
    }
}

package com.bringyour.network.sidecar

import com.bringyour.sdk.Sdk
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

/**
 * The VPN component's forwarding key store over the cipher seam that
 * AndroidSidecarKeyStoreTest uses, in a temporary directory (AndroidKeyStore
 * itself needs a device). Its answers are SidecarForwardKeyStore's: Present
 * for what it sealed, Absent only for an item a working store knows is not
 * there, Locked before the user's first unlock, Failed for anything it cannot
 * vouch for, and never an exception. And it is apart from the sidecar role's
 * store: neither reads what the other holds.
 */
class AndroidForwardKeyStoreTest {

    /**
     * A stand-in for AES-GCM under one AndroidKeyStore key, [keyName]'s: a tag
     * over the key, the associated data and the plaintext, then the plaintext
     * masked. It opens only what it sealed under the same key and associated
     * data, and fails as a lost key or a failing keystore would.
     */
    private class FakeCipher(private val keyName: String) : SidecarSecretCipher {
        var keyLost = false
        var sealFails = false
        var openThrowsError = false
        var sealCount = 0
        var openCount = 0

        override fun seal(plaintext: ByteArray, associatedData: ByteArray): ByteArray {
            sealCount += 1
            check(!sealFails) { "the keystore refused the key" }
            return tag(associatedData, plaintext) + mask(plaintext)
        }

        override fun open(sealed: ByteArray, associatedData: ByteArray): ByteArray {
            openCount += 1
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
            MessageDigest.getInstance("SHA-256")
                .digest(keyName.toByteArray() + associatedData + plaintext)
                .copyOf(TAG_SIZE)

        private fun mask(bytes: ByteArray): ByteArray =
            ByteArray(bytes.size) { i -> (bytes[i].toInt() xor 0x5a).toByte() }

        companion object {
            const val TAG_SIZE = 16
        }
    }

    // the app's noBackupFilesDir
    private val root: File = Files.createTempDirectory("forward-keys-test").toFile()
    private val forwardDirectory = File(root, AndroidForwardKeyStore.DIRECTORY_NAME)
    private val roleDirectory = File(root, AndroidSidecarKeyStore.DIRECTORY_NAME)

    private val forwardCipher = FakeCipher(AndroidForwardKeyStore.KEY_ALIAS)
    private val roleCipher = FakeCipher(AndroidSidecarKeyStore.KEY_ALIAS)
    private var unlocked = true

    private fun store(noBackupDirectory: () -> File = { root }) = forwardSecretFiles(
        noBackupDirectory = noBackupDirectory,
        cipher = forwardCipher,
        userUnlocked = { unlocked },
    )

    // the sidecar role's store, as SdkSidecarHost makes it
    private fun roleStore() = SidecarSecretFiles(
        directory = { roleDirectory },
        cipher = roleCipher,
        userUnlocked = { unlocked },
    )

    // the names the sdk makes (device_sidecar_forward_keys.go), for two networks
    private val rootName = "fwd.0123456789abcdef.root"
    private val signName = "fwd.0123456789abcdef.next.sign"
    private val otherNetworkSignName = "fwd.fedcba9876543210.next.sign"
    private val value = "c2VhbGVkIGluIHRoZSB0ZXN0IGFsb25l"
    private val newer = "bmV3ZXI="

    private val absent = ForwardSecretRead(Sdk.SidecarForwardSecretAbsent)
    private val locked = ForwardSecretRead(Sdk.SidecarForwardSecretLocked)
    private val failed = ForwardSecretRead(Sdk.SidecarForwardSecretFailed)

    private fun present(valueBase64: String) = ForwardSecretRead(Sdk.SidecarForwardSecretPresent, valueBase64)

    @After
    fun removeTheDirectory() {
        root.walkBottomUp().forEach { it.setWritable(true); it.setReadable(true); it.setExecutable(true) }
        root.deleteRecursively()
    }

    private fun sealedFiles(directory: File = forwardDirectory): List<File> =
        directory.listFiles()?.filter { it.name.endsWith(SidecarSecretFiles.SEALED_SUFFIX) }.orEmpty()

    @Test
    fun supplyingForwardingPartsCreatesNoKeyOrStateBeforeSetup() {
        val forwarding = DeviceForwarding(
            noBackupDirectory = { root },
            newKeyStore = { AndroidForwardKeyStore(store()) },
        )
        repeat(2) {
            val parts = forwarding.forNextDevice()
            assertFalse(File(parts.stateDirectoryPath).exists())
            assertFalse(forwardDirectory.exists())
            assertEquals(0, forwardCipher.sealCount)
            assertEquals(0, forwardCipher.openCount)
        }
    }

    @Test
    fun theNumbersAreTheSdks() {
        // sdk device_sidecar_forward_keystore.go: SidecarKeyStore's and
        // SidecarSecret's numbers, one for one
        assertEquals(0, Sdk.SidecarForwardKeyStoreFailed)
        assertEquals(1, Sdk.SidecarForwardKeyStoreOk)
        assertEquals(4, Sdk.SidecarForwardKeyStoreLocked)
        assertEquals(0, Sdk.SidecarForwardSecretFailed)
        assertEquals(2, Sdk.SidecarForwardSecretPresent)
        assertEquals(3, Sdk.SidecarForwardSecretAbsent)
        assertEquals(4, Sdk.SidecarForwardSecretLocked)
    }

    @Test
    fun eachWritesAnswerMapsByItsMeaning() {
        assertEquals(Sdk.SidecarForwardKeyStoreOk, forwardKeyStoreStatus(Sdk.SidecarKeyStoreOk))
        assertEquals(Sdk.SidecarForwardKeyStoreLocked, forwardKeyStoreStatus(Sdk.SidecarKeyStoreLocked))
        assertEquals(Sdk.SidecarForwardKeyStoreFailed, forwardKeyStoreStatus(Sdk.SidecarKeyStoreFailed))
        // a number no write answers is Failed, never Ok
        for (unknown in listOf(Sdk.SidecarSecretPresent, Sdk.SidecarSecretAbsent, -1, 5, Int.MAX_VALUE, Int.MIN_VALUE)) {
            assertEquals("$unknown", Sdk.SidecarForwardKeyStoreFailed, forwardKeyStoreStatus(unknown))
        }
    }

    @Test
    fun eachReadsStatusMapsByItsMeaning() {
        assertEquals(Sdk.SidecarForwardSecretPresent, forwardSecretStatus(Sdk.SidecarSecretPresent))
        assertEquals(Sdk.SidecarForwardSecretAbsent, forwardSecretStatus(Sdk.SidecarSecretAbsent))
        assertEquals(Sdk.SidecarForwardSecretLocked, forwardSecretStatus(Sdk.SidecarSecretLocked))
        assertEquals(Sdk.SidecarForwardSecretFailed, forwardSecretStatus(Sdk.SidecarSecretFailed))
        // a number no read answers is Failed, never Absent, which would have
        // the sdk make new keys over ones it still holds, and never Present
        for (unknown in listOf(Sdk.SidecarKeyStoreOk, -1, 5, Int.MAX_VALUE, Int.MIN_VALUE)) {
            assertEquals("$unknown", Sdk.SidecarForwardSecretFailed, forwardSecretStatus(unknown))
        }
    }

    @Test
    fun aWholeKeySetIsReadBackPresent() {
        val store = store()
        // a key set, its root key, its token and its floor, as a setup and its
        // hand-off write them
        val items = listOf(
            "current.sign", "current.reader", "current.client", "current.id",
            "next.sign", "next.reader", "next.client", "next.id",
            "root", "token", "floor", "promoting",
        ).associate { item -> "fwd.0123456789abcdef.$item" to "$value$item".filter { it.isLetterOrDigit() } }
        for ((name, itemValue) in items) {
            assertEquals(name, absent, store.get(name))
            assertEquals(name, Sdk.SidecarForwardKeyStoreOk, store.put(name, itemValue))
        }
        for ((name, itemValue) in items) {
            assertEquals(name, present(itemValue), store.get(name))
        }
        // one file for each item, in the forwarding directory, whose name and
        // bytes show neither the item's name nor its value
        val files = sealedFiles()
        assertEquals(items.size, files.size)
        for (file in files) {
            val bytes = String(file.readBytes(), Charsets.ISO_8859_1)
            for ((name, itemValue) in items) {
                assertFalse(file.name.contains(name))
                assertFalse(bytes.contains(name))
                assertFalse(bytes.contains(itemValue))
            }
        }
        // and they outlive the store: a later process reads them
        for ((name, itemValue) in items) {
            assertEquals(name, present(itemValue), store().get(name))
        }
    }

    @Test
    fun aSecondValueReplacesTheFirst() {
        val store = store()
        val token = "fwd.0123456789abcdef.token"
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.put(token, value))
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.put(token, newer))
        assertEquals(present(newer), store.get(token))
        assertEquals(1, sealedFiles().size)
    }

    @Test
    fun oneNetworksItemsAreNotAnothers() {
        val store = store()
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.put(signName, value))
        assertEquals(absent, store.get(otherNetworkSignName))
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.put(otherNetworkSignName, newer))

        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.delete(signName))
        assertEquals(absent, store.get(signName))
        assertEquals(present(newer), store.get(otherNetworkSignName))
    }

    @Test
    fun anItemNeverPutIsAbsentInAWorkingStore() {
        // before the directory exists
        assertEquals(absent, store().get(signName))
        // and beside another item
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store().put(rootName, value))
        assertEquals(absent, store().get(signName))
        // reading an item that is not there makes no key
        assertEquals(1, forwardCipher.sealCount)
    }

    @Test
    fun everyCallIsLockedBeforeTheUsersFirstUnlockAndChangesNothing() {
        val store = store()
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.put(signName, value))
        val before = sealedFiles().single().readBytes()
        val sealsBefore = forwardCipher.sealCount
        val opensBefore = forwardCipher.openCount

        unlocked = false
        assertEquals(locked, store.get(signName))
        // an item never put is Locked too, never Absent: the store cannot know
        assertEquals(locked, store.get(rootName))
        assertEquals(Sdk.SidecarForwardKeyStoreLocked, store.put(signName, newer))
        assertEquals(Sdk.SidecarForwardKeyStoreLocked, store.put(rootName, value))
        assertEquals(Sdk.SidecarForwardKeyStoreLocked, store.delete(signName))
        // the key was not touched either
        assertEquals(sealsBefore, forwardCipher.sealCount)
        assertEquals(opensBefore, forwardCipher.openCount)

        assertArrayEquals(before, sealedFiles().single().readBytes())
        unlocked = true
        assertEquals(present(value), store.get(signName))
    }

    @Test
    fun aValueTheKeyCannotOpenIsFailedNeverAbsent() {
        val store = store()
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.put(signName, value))

        forwardCipher.keyLost = true
        assertEquals(failed, store.get(signName))
        // an item never put is still known not to be there
        assertEquals(absent, store.get(rootName))
    }

    @Test
    fun aFileMovedUnderAnotherItemsNameIsFailed() {
        val store = store()
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.put(signName, value))
        val signFile = sealedFiles().single()
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.put(otherNetworkSignName, newer))
        val otherFile = sealedFiles().single { it != signFile }

        // one network's signing key put in the other's place
        otherFile.writeBytes(signFile.readBytes())
        assertEquals(failed, store.get(otherNetworkSignName))
        assertEquals(present(value), store.get(signName))
    }

    @Test
    fun aDamagedFileIsFailed() {
        val store = store()
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.put(signName, value))
        val file = sealedFiles().single()
        val sealed = file.readBytes()

        for (damaged in listOf(
            ByteArray(0),
            byteArrayOf(SidecarSecretFiles.FORMAT_VERSION),
            sealed.copyOf(sealed.size - 1),
            sealed.copyOf().also { it[0] = 7 },
            sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() },
            ByteArray(SidecarKeyStoreSettings.default().valueMaxByteCount * 2) { SidecarSecretFiles.FORMAT_VERSION },
        )) {
            file.writeBytes(damaged)
            assertEquals(damaged.size.toString(), failed, store.get(signName))
        }
        // and a directory in the file's place
        assertTrue(file.delete())
        assertTrue(file.mkdir())
        assertEquals(failed, store.get(signName))
    }

    @Test
    fun aPathTheStoreCannotStatIsFailedNeverAbsent() {
        // the directory is a file: nothing under it can be known to be absent
        forwardDirectory.writeText("not a directory")

        assertEquals(failed, store().get(signName))
        assertEquals(Sdk.SidecarForwardKeyStoreFailed, store().put(signName, value))
        assertEquals(Sdk.SidecarForwardKeyStoreFailed, store().delete(signName))
    }

    @Test
    fun aSealThatFailsIsFailedAndKeepsTheOldValue() {
        val store = store()
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.put(signName, value))

        forwardCipher.sealFails = true
        assertEquals(Sdk.SidecarForwardKeyStoreFailed, store.put(signName, newer))
        assertEquals(Sdk.SidecarForwardKeyStoreFailed, store.put(rootName, value))

        assertEquals(present(value), store.get(signName))
        assertEquals(absent, store.get(rootName))
    }

    @Test
    fun deleteIsOkWhetherOrNotTheItemWasThere() {
        val store = store()
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.delete(signName))
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.put(signName, value))
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.delete(signName))
        assertEquals(absent, store.get(signName))
        assertTrue(sealedFiles().isEmpty())
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.delete(signName))
    }

    @Test
    fun aCallWithNoNameOrNoValueIsFailedAndWritesNothing() {
        val store = store()
        for (name in listOf(null, "")) {
            assertEquals(failed, store.get(name))
            assertEquals(Sdk.SidecarForwardKeyStoreFailed, store.put(name, value))
            assertEquals(Sdk.SidecarForwardKeyStoreFailed, store.delete(name))
        }
        for (noValue in listOf(null, "")) {
            assertEquals(Sdk.SidecarForwardKeyStoreFailed, store.put(signName, noValue))
        }
        // a value too long to be one of forwarding's
        val tooLong = "A".repeat(SidecarKeyStoreSettings.default().valueMaxByteCount + 1)
        assertEquals(Sdk.SidecarForwardKeyStoreFailed, store.put(signName, tooLong))
        assertEquals(absent, store.get(signName))
        assertTrue(sealedFiles().isEmpty())
    }

    @Test
    fun theStoreNeverThrows() {
        val broken = store(noBackupDirectory = { throw IllegalStateException("no files directory") })
        assertEquals(failed, broken.get(signName))
        assertEquals(Sdk.SidecarForwardKeyStoreFailed, broken.put(signName, value))
        assertEquals(Sdk.SidecarForwardKeyStoreFailed, broken.delete(signName))

        val unlockUnknown = forwardSecretFiles(
            noBackupDirectory = { root },
            cipher = forwardCipher,
            userUnlocked = { throw SecurityException("no user manager") },
        )
        assertEquals(failed, unlockUnknown.get(signName))
        assertEquals(Sdk.SidecarForwardKeyStoreFailed, unlockUnknown.put(signName, value))
        assertEquals(Sdk.SidecarForwardKeyStoreFailed, unlockUnknown.delete(signName))

        val store = store()
        assertEquals(Sdk.SidecarForwardKeyStoreOk, store.put(signName, value))
        forwardCipher.openThrowsError = true
        assertEquals(failed, store.get(signName))
    }

    @Test
    fun makingTheStoreTouchesNothing() {
        // it is made with the application, which can be before the user unlocks
        var asked = 0
        forwardSecretFiles(
            noBackupDirectory = { asked += 1; root },
            cipher = forwardCipher,
            userUnlocked = { asked += 1; true },
        )
        assertEquals(0, asked)
        assertFalse(forwardDirectory.exists())
        assertEquals(0, forwardCipher.sealCount + forwardCipher.openCount)
    }

    @Test
    fun theForwardingStoreAndTheSidecarRolesAreApart() {
        // a key and a directory of its own
        assertNotEquals(AndroidSidecarKeyStore.KEY_ALIAS, AndroidForwardKeyStore.KEY_ALIAS)
        assertNotEquals(AndroidSidecarKeyStore.DIRECTORY_NAME, AndroidForwardKeyStore.DIRECTORY_NAME)
        assertNotEquals(SIDECAR_STATE_DIRECTORY_NAME, AndroidForwardKeyStore.DIRECTORY_NAME)
        assertNotEquals(FORWARD_STATE_DIRECTORY_NAME, AndroidForwardKeyStore.DIRECTORY_NAME)

        val forward = store()
        val role = roleStore()
        assertEquals(Sdk.SidecarForwardKeyStoreOk, forward.put(signName, value))
        assertEquals(Sdk.SidecarKeyStoreOk, role.put(rootName, newer))

        // each one's items are unknown to the other, under the same names too
        assertEquals(absent, forward.get(rootName))
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretAbsent), role.get(signName))

        // each one's file is in its own directory, and put in the other's it
        // opens for neither
        val forwardFile = sealedFiles(forwardDirectory).single()
        val roleFile = sealedFiles(roleDirectory).single()
        forwardFile.copyTo(File(roleDirectory, forwardFile.name))
        roleFile.copyTo(File(forwardDirectory, roleFile.name))
        assertEquals(failed, forward.get(rootName))
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretFailed), role.get(signName))

        // and what one deletes stays in the other
        assertEquals(Sdk.SidecarForwardKeyStoreOk, forward.delete(rootName))
        assertEquals(SidecarSecretRead(Sdk.SidecarSecretPresent, newer), role.get(rootName))
        assertEquals(Sdk.SidecarKeyStoreOk, role.delete(signName))
        assertEquals(present(value), forward.get(signName))
    }
}

package com.bringyour.network.sidecar

import com.bringyour.network.DeviceCreationResult
import com.bringyour.network.DeviceInitFailure
import com.bringyour.network.createDeviceWithStoredKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Which devices are built for forwarding, and with what, over a fake gate.
 */
class DeviceForwardingTest {
    companion object {
        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }

        private const val SOURCE_DIR = "src/main/java/com/bringyour/network"

        private fun source(path: String) = moduleFile("$SOURCE_DIR/$path").readText()

        // the text between two markers, failing when either is missing
        private fun between(source: String, start: String, end: String): String {
            val from = source.indexOf(start)
            assertTrue("missing: $start", 0 <= from)
            val to = source.indexOf(end, from + start.length)
            assertTrue("missing after $start: $end", 0 <= to)
            return source.substring(from, to)
        }
    }

    // a stand-in for the sdk's SidecarForwardKeyStore
    private class KeyStore

    private val noBackupDirectory = File("/data/user/0/network.test/no_backup")

    private var open = false
    private var directoriesAsked = 0
    private var keyStoresMade = 0
    private var directoryFails = false

    private val forwarding = DeviceForwarding(
        gateOpen = { open },
        noBackupDirectory = {
            directoriesAsked += 1
            check(!directoryFails) { "no files directory" }
            noBackupDirectory
        },
        newKeyStore = {
            keyStoresMade += 1
            KeyStore()
        },
    )

    @Test
    fun aClosedGateGivesNothingAndTouchesNothing() {
        assertNull(forwarding.forNextDevice())
        assertEquals(0, directoriesAsked)
        assertEquals(0, keyStoresMade)
    }

    @Test
    fun anOpenGateGivesTheKeyStoreAndAnAbsoluteDirectoryOfItsOwn() {
        open = true
        val parts = forwarding.forNextDevice()

        assertNotNull(parts)
        // noBackupFilesDir/forward, which the sdk takes only as an absolute path
        assertEquals("/data/user/0/network.test/no_backup/forward", parts!!.stateDirectoryPath)
        assertTrue(File(parts.stateDirectoryPath).isAbsolute)
        // neither the sidecar role's state nor either key directory
        for (other in listOf(
            SIDECAR_STATE_DIRECTORY_NAME,
            AndroidSidecarKeyStore.DIRECTORY_NAME,
            AndroidForwardKeyStore.DIRECTORY_NAME,
        )) {
            assertNotEquals(File(noBackupDirectory, other).path, parts.stateDirectoryPath)
        }
    }

    @Test
    fun aRelativeNoBackupDirectoryStillGivesAnAbsolutePath() {
        // the sdk sets no forwarding up on a path that is not absolute
        val relative = DeviceForwarding(
            gateOpen = { true },
            noBackupDirectory = { File("no_backup") },
            newKeyStore = { KeyStore() },
        )
        assertTrue(File(relative.forNextDevice()!!.stateDirectoryPath).isAbsolute)
    }

    @Test
    fun everyDeviceGetsTheOneKeyStore() {
        open = true
        val first = forwarding.forNextDevice()!!
        val second = forwarding.forNextDevice()!!

        assertSame(first.keyStore, second.keyStore)
        assertEquals(1, keyStoresMade)
        assertEquals(first.stateDirectoryPath, second.stateDirectoryPath)
    }

    @Test
    fun theGateIsReadForEachDevice() {
        assertNull(forwarding.forNextDevice())
        open = true
        val first = forwarding.forNextDevice()
        assertNotNull(first)
        // closed again, the next device is built as before forwarding
        open = false
        assertNull(forwarding.forNextDevice())
        // open again, it gets the same store back
        open = true
        assertSame(first!!.keyStore, forwarding.forNextDevice()!!.keyStore)
        assertEquals(1, keyStoresMade)
    }

    @Test
    fun partsThatCannotBeMadeBuildNoDevice() {
        // as DeviceManager makes them, inside the device's creation: a device
        // is never built without them instead
        val noKeyStore = DeviceForwarding<KeyStore>(
            gateOpen = { true },
            noBackupDirectory = { noBackupDirectory },
            newKeyStore = { throw IllegalStateException("no key store") },
        )
        open = true
        directoryFails = true
        for (failing in listOf(forwarding, noKeyStore)) {
            for (storedKey in listOf("key", null)) {
                var built = 0
                val result = createDeviceWithStoredKey(
                    storedKey = storedKey,
                    create = { _ ->
                        val parts = failing.forNextDevice()
                        built += 1
                        if (parts != null) "for forwarding" else "before forwarding"
                    },
                )
                assertEquals(DeviceCreationResult.Failed(DeviceInitFailure.DEVICE_LOCAL_CREATION_FAILED), result)
                assertEquals(0, built)
            }
        }
    }

    @Test
    fun theAppsForwardingFollowsTheGateOverAStoreOfItsOwn() {
        val forwarding = source("sidecar/DeviceForwarding.kt")
        val android = between(forwarding, "class AndroidDeviceForwarding @Inject constructor(", "\n)\n")
        assertTrue(android, android.contains("gateOpen = { gate.open.value },"))
        assertTrue(android, android.contains("noBackupDirectory = { context.noBackupFilesDir },"))
        assertTrue(android, android.contains("AndroidForwardKeyStore("))
        assertTrue(android, android.contains("cipher = AndroidKeyStoreSecretCipher(AndroidForwardKeyStore.KEY_ALIAS),"))
        assertTrue(android, android.contains("userUnlocked = { context.isCredentialStorageUnlocked() },"))
        // never the sidecar role's store
        for (source in listOf(forwarding, source("sidecar/AndroidForwardKeyStore.kt"))) {
            assertFalse(source.contains("AndroidSidecarKeyStore("))
            assertFalse(source.contains("AndroidSidecarKeyStore.KEY_ALIAS"))
            assertFalse(source.contains("AndroidSidecarKeyStore.DIRECTORY_NAME"))
        }
        // and the sidecar role's host never touches forwarding's
        val host = source("sidecar/SdkSidecarHost.kt")
        assertFalse(host.contains("AndroidForwardKeyStore"))
        assertFalse(host.contains("FORWARD_STATE_DIRECTORY_NAME"))
    }
}

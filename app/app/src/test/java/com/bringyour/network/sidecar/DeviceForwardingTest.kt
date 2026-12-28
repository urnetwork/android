package com.bringyour.network.sidecar

import com.bringyour.network.DeviceCreationResult
import com.bringyour.network.DeviceInitFailure
import com.bringyour.network.createDeviceWithStoredKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The VPN component keeps the same forwarding store under either app gate
 * state. Read the sdk calls in DeviceManager from source in this JVM test.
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

        // the text with each run of spaces and line ends as one space, so a
        // call reads the same however its arguments are laid out
        private fun flat(source: String) = source.replace(Regex("\\s+"), " ")

        // the text without the lines that are comments
        private fun withoutComments(source: String) =
            source.lines()
                .filterNot { line -> listOf("//", "/*", "*").any { line.trimStart().startsWith(it) } }
                .joinToString("\n")
    }

    // a stand-in for the sdk's SidecarForwardKeyStore
    private class KeyStore

    private val noBackupDirectory = File("/data/user/0/network.test/no_backup")

    private var directoriesAsked = 0
    private var keyStoresMade = 0
    private var directoryFails = false

    private val forwarding = DeviceForwarding(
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
    fun injectionBeforeUnlockTouchesNothing() {
        assertEquals(0, directoriesAsked)
        assertEquals(0, keyStoresMade)
    }

    @Test
    fun everyDeviceGetsTheKeyStoreAndAnAbsoluteDirectoryOfItsOwn() {
        val parts = forwarding.forNextDevice()

        assertNotNull(parts)
        // noBackupFilesDir/forward, which the sdk takes only as an absolute path
        assertEquals("/data/user/0/network.test/no_backup/forward", parts.stateDirectoryPath)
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
            noBackupDirectory = { File("no_backup") },
            newKeyStore = { KeyStore() },
        )
        assertTrue(File(relative.forNextDevice().stateDirectoryPath).isAbsolute)
    }

    @Test
    fun everyDeviceGetsTheOneKeyStore() {
        val first = forwarding.forNextDevice()
        val second = forwarding.forNextDevice()

        assertSame(first.keyStore, second.keyStore)
        assertEquals(1, keyStoresMade)
        assertEquals(first.stateDirectoryPath, second.stateDirectoryPath)
    }

    @Test
    fun closingTheShellCannotTakeAwayTheStoreOrDirectory() {
        lateinit var shell: FakeSidecarShell
        val gate = SidecarAppGate(
            developerSwitchAllowed = false,
            testChannel = false,
            store = object : SidecarGateStore {
                override fun readDeveloperShell() = false
                override fun writeDeveloperShell(open: Boolean) = Unit
            },
            openShell = { changed -> FakeSidecarShell(changed).also { shell = it } },
            post = { it() },
        )
        gate.follow()
        assertFalse(gate.open.value)
        val first = forwarding.forNextDevice()
        for (open in listOf(true, false, true)) {
            shell.turn(open)
            assertEquals(open, gate.open.value)
            val next = forwarding.forNextDevice()
            assertSame(first.keyStore, next.keyStore)
            assertEquals(first.stateDirectoryPath, next.stateDirectoryPath)
        }
        assertEquals(1, keyStoresMade)
    }

    @Test
    fun partsThatCannotBeMadeBuildNoDevice() {
        // as DeviceManager makes them, inside the device's creation: a device
        // is never built without them instead
        val noKeyStore = DeviceForwarding<KeyStore>(
            noBackupDirectory = { noBackupDirectory },
            newKeyStore = { throw IllegalStateException("no key store") },
        )
        directoryFails = true
        for (failing in listOf(forwarding, noKeyStore)) {
            for (storedKey in listOf("key", null)) {
                var built = 0
                val result = createDeviceWithStoredKey(
                    storedKey = storedKey,
                    create = { _ ->
                        failing.forNextDevice()
                        built += 1
                        "for forwarding"
                    },
                )
                assertEquals(DeviceCreationResult.Failed(DeviceInitFailure.DEVICE_LOCAL_CREATION_FAILED), result)
                assertEquals(0, built)
            }
        }
    }

    @Test
    fun theDeviceManagerAlwaysUsesTheInjectedParts() {
        val manager = source("DeviceManager.kt")
        val create = between(manager, "            create = { retainedKeyMaterial ->", "\n            },\n")
        // Ask for the parts once, inside the creation, before anything is built.
        assertEquals(1, Regex(Regex.escape("forNextDevice()")).findAll(manager).count())
        assertTrue(create, create.contains("val forwarding = deviceForwarding?.forNextDevice()"))
        val asked = create.indexOf("forNextDevice()")
        val branch = create.indexOf("if (forwarding != null) {")
        val built = create.indexOf("createDeviceLocalWithForwarding(")
        val elseToday = create.indexOf("} else if (retainedKeyMaterial == null) {")
        val todayNew = create.indexOf("createDeviceLocalWithDefaults(")
        val todayStored = create.indexOf("Sdk.newDeviceLocalWithMemoryTarget(")
        assertTrue(
            create,
            0 <= asked && asked < branch && branch < built && built < elseToday && elseToday < todayNew && todayNew < todayStored,
        )
        // nothing catches a failure and builds another way
        assertFalse(create, create.contains("runCatching"))
        assertFalse(create, create.contains("catch"))
    }

    @Test
    fun aFixtureWithoutAnAndroidStoreStillUsesTheSelectedMemoryTarget() {
        val manager = withoutComments(source("DeviceManager.kt"))
        // the two calls the app made before forwarding, one with the stored
        // identity and one with none, each on the app's memory target
        val create = between(manager, "            create = { retainedKeyMaterial ->", "\n            },\n")
        assertTrue(
            flat(create),
            flat(create).contains(
                "Sdk.newDeviceLocalWithMemoryTarget( networkSpace, byClientJwt, deviceDescription, deviceSpec, " +
                    "getAppVersion(), instanceId, false, retainedKeyMaterial, DEVICE_MEMORY_TARGET_BYTE_COUNT, )",
            ),
        )
        val defaults = between(manager, "    private fun createDeviceLocalWithDefaults(", "\n    }\n")
        assertTrue(
            flat(defaults),
            flat(defaults).contains(
                "Sdk.newDeviceLocalWithMemoryTarget( networkSpace, byClientJwt, deviceDescription, deviceSpec, " +
                    "getAppVersion(), instanceId, false, null, DEVICE_MEMORY_TARGET_BYTE_COUNT )",
            ),
        )
        assertEquals(2, Regex(Regex.escape("Sdk.newDeviceLocalWithMemoryTarget(")).findAll(manager).count())
    }

    @Test
    fun thePhoneBuildsTheSdksMemoryProfileBeforeSupplyingForwardingParts() {
        val manager = withoutComments(source("DeviceManager.kt"))
        val build = between(manager, "    private fun createDeviceLocalWithForwarding(", "\n    }\n")
        // on the app's memory target, with no rpc and the stored identity
        assertTrue(
            flat(build),
            flat(build).contains(
                "val settings = Sdk.defaultDeviceLocalSettingsWithMemoryTarget(DEVICE_MEMORY_TARGET_BYTE_COUNT).apply { " +
                    "enableRpc = false " +
                    "keyMaterial = retainedKeyMaterial " +
                    "forwardStateDir = forwarding.stateDirectoryPath }",
            ),
        )
        assertTrue(
            flat(build),
            flat(build).contains(
                "return Sdk.newDeviceLocalWithForwardKeyStore( networkSpace, byClientJwt, deviceDescription, deviceSpec, " +
                    "getAppVersion(), instanceId, settings, forwarding.keyStore, )",
            ),
        )
        assertEquals(1, Regex(Regex.escape("Sdk.newDeviceLocalWithForwardKeyStore(")).findAll(manager).count())
    }

    @Test
    fun theAppNeverSetsTheSdksOwnSwitchesForForwarding() {
        // EnableBridge, EnableBridgeHosting and EnableBridgeEgress: gomobile
        // binds their setters though the sdk means them for a release alone
        // (AN-37). Until a release opens them, no source of any flavor names one
        val sourceSets = moduleFile("src/main/AndroidManifest.xml").parentFile!!.parentFile!!
            .listFiles { file -> file.isDirectory && !file.name.startsWith("test") && !file.name.startsWith("androidTest") }
            .orEmpty()
        val sources = sourceSets
            .flatMap { sourceSet -> sourceSet.walkTopDown().filter { it.extension == "kt" || it.extension == "java" } }
        assertTrue("${sources.size} sources", 100 < sources.size)
        val naming = sources
            .filter { withoutComments(it.readText()).contains("enableBridge", ignoreCase = true) }
            .map { it.name }
        assertEquals(emptyList<String>(), naming)
    }

    @Test
    fun theAppsForwardingHasItsOwnStoreIndependentOfTheGate() {
        val forwarding = source("sidecar/DeviceForwarding.kt")
        val android = between(forwarding, "class AndroidDeviceForwarding @Inject constructor(", "\n)\n")
        assertFalse(forwarding.contains("SidecarAppGate"))
        assertFalse(forwarding.contains("gateOpen"))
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

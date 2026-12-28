package com.bringyour.network.ui.wallet

import com.bringyour.sdk.Sdk
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * The Top 200 spot key's store (AndroidSnFleetClaimStore): "" only when there
 * certainly is no key, since the sdk makes a new one on "" and a second key
 * would lose the first one's spot; a save true only once read back, and never
 * over an item; the item kept by network and gone with the account alone. The
 * seeds are made up.
 */
class SnFleetSeedFilesTest {

    /** A sealer whose keys the test can lose or break. The seal binds the associated data, as GCM does. */
    private class FakeSealer : SnFleetSeedSealer {
        val keys = mutableMapOf<String, Int>()
        var isAvailable = true
        var openFails = false
        var sealFails = false
        // sealed wrongly: what is read back differs
        var corrupts = false
        private var made = 0

        override fun available(): Boolean = isAvailable

        override fun seal(alias: String, plain: ByteArray, associatedData: ByteArray): SealedSeed {
            if (sealFails) {
                throw IOException("seal")
            }
            made += 1
            keys[alias] = made
            val body = plain.copyOf()
            if (corrupts) {
                body[0] = 'f'.code.toByte()
            }
            return SealedSeed(byteArrayOf(made.toByte()), associatedData + body.map { (it.toInt() xor 0x5a).toByte() })
        }

        override fun open(alias: String, seed: SealedSeed, associatedData: ByteArray): ByteArray {
            if (openFails || keys[alias]?.toByte() != seed.iv.single()) {
                throw IOException("open")
            }
            if (!seed.sealed.take(associatedData.size).toByteArray().contentEquals(associatedData)) {
                throw IOException("associated data")
            }
            return seed.sealed.drop(associatedData.size).map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
        }

        override fun forget(alias: String) {
            keys.remove(alias)
        }
    }

    @get:Rule
    val folder = TemporaryFolder()

    private val sealer = FakeSealer()
    private var unlocked = true
    private val directory by lazy { File(folder.root, "sn-fleet-hotkey") }
    private val seeds by lazy { store() }

    // a new process over the same files
    private fun store() = SnFleetSeedFiles(directory = directory, sealer = sealer, storageUnlocked = { unlocked })

    private val network = "019b2e10-0000-7000-8000-000000000001"
    private val otherNetwork = "019b2e10-0000-7000-8000-000000000002"
    private val seed = "11".repeat(32)
    private val otherSeed = "22".repeat(32)

    private fun items(): List<File> = directory.listFiles().orEmpty().toList()

    @Test
    fun noKeyIsSaidOnlyWhenThereCertainlyIsNone() {
        assertEquals("", seeds.load(network))
        assertTrue(seeds.save(network, seed))
        assertEquals(seed, seeds.load(network))
        // another network's key is not this one's
        assertEquals("", seeds.load(otherNetwork))
        // the next process reads it, as after a sign out and a restart
        assertEquals(seed, store().load(network))
    }

    @Test
    fun everyFailedReadIsUnavailableAndNeverNoKey() {
        assertTrue(seeds.save(network, seed))
        val file = items().single()
        val whole = file.readBytes()

        // before the first unlock the files look absent
        unlocked = false
        assertEquals(Sdk.BittensorLocalKeyStoreUnavailable, seeds.load(network))
        assertEquals(Sdk.BittensorLocalKeyStoreUnavailable, seeds.load(otherNetwork))
        unlocked = true

        sealer.openFails = true
        assertEquals(Sdk.BittensorLocalKeyStoreUnavailable, seeds.load(network))
        sealer.openFails = false

        // empty, cut short, of another format, or with bytes after its end
        for (bytes in listOf(ByteArray(0), whole.copyOf(whole.size - 1), byteArrayOf(9) + whole.drop(1), whole + byteArrayOf(0))) {
            file.writeBytes(bytes)
            assertEquals("${bytes.size}", Sdk.BittensorLocalKeyStoreUnavailable, seeds.load(network))
        }
        // something else in its place
        assertTrue(file.delete() && file.mkdirs())
        assertEquals(Sdk.BittensorLocalKeyStoreUnavailable, seeds.load(network))
        assertTrue(file.delete())
        file.writeBytes(whole)
        assertEquals(seed, seeds.load(network))

        // its Keystore key is gone, as after the device's lock screen was reset
        sealer.keys.clear()
        assertEquals(Sdk.BittensorLocalKeyStoreUnavailable, seeds.load(network))

        assertEquals(Sdk.BittensorLocalKeyStoreUnavailable, seeds.load(""))
        assertEquals(Sdk.BittensorLocalKeyStoreUnavailable, seeds.load(null))
    }

    @Test
    fun aDeviceWithNoSecureStorageSaysSo() {
        sealer.isAvailable = false
        assertEquals(Sdk.BittensorLocalKeyStoreAbsent, seeds.load(network))
    }

    @Test
    fun aFileMovedToAnotherNetworkDoesNotOpen() {
        assertTrue(seeds.save(network, seed))
        val mine = items().single()
        assertTrue(seeds.save(otherNetwork, otherSeed))
        val theirs = items().single { it != mine }
        mine.copyTo(theirs, overwrite = true)
        // with its own Keystore key too
        sealer.keys.keys.toList().forEach { sealer.keys[it] = 1 }
        assertEquals(seed, seeds.load(network))
        assertEquals(Sdk.BittensorLocalKeyStoreUnavailable, seeds.load(otherNetwork))
    }

    @Test
    fun aSaveNeverReplacesAnItem() {
        assertTrue(seeds.save(network, seed))
        val keys = sealer.keys.toMap()
        assertFalse(seeds.save(network, otherSeed))
        // the same seed is not saved again either: nothing touches the item or its Keystore key
        assertFalse(seeds.save(network, seed))
        assertEquals(keys, sealer.keys)
        assertEquals(seed, seeds.load(network))

        // one that can't be opened now may open later
        sealer.openFails = true
        assertFalse(seeds.save(network, otherSeed))
        sealer.openFails = false
        assertEquals(seed, seeds.load(network))
    }

    @Test
    fun aSaveIsTrueOnlyOnceReadBack() {
        for (broken in listOf<FakeSealer.() -> Unit>({ sealFails = true }, { corrupts = true }, { openFails = true })) {
            sealer.broken()
            assertFalse(seeds.save(network, seed))
            sealer.sealFails = false
            sealer.corrupts = false
            sealer.openFails = false
            // nothing half saved is left, so the sdk's next attempt starts clean
            assertEquals(listOf<File>(), items())
            assertEquals("", seeds.load(network))
        }
        unlocked = false
        assertFalse(seeds.save(network, seed))
        unlocked = true
        assertFalse(seeds.save("", seed))
        assertFalse(seeds.save(null, seed))
        assertFalse(seeds.save(network, ""))
        assertFalse(seeds.save(network, null))
        assertTrue(seeds.save(network, seed))
    }

    @Test
    fun theFileHoldsNoSeedAndItsNameNoNetwork() {
        assertTrue(seeds.save(network, seed))
        val file = items().single()
        assertFalse(file.readBytes().toString(Charsets.ISO_8859_1).contains(seed))
        assertFalse(file.name.contains(network))
        assertFalse(sealer.keys.keys.single().contains(network))
    }

    @Test
    fun anAccountDeletionTakesItsKeyAlone() {
        assertTrue(seeds.save(network, seed))
        assertTrue(seeds.save(otherNetwork, otherSeed))
        assertTrue(seeds.forget(network))
        assertEquals("", seeds.load(network))
        assertEquals(1, sealer.keys.size)
        assertEquals(otherSeed, seeds.load(otherNetwork))
        // a claim that was still running saves nothing after it
        assertFalse(seeds.save(network, seed))
        assertEquals("", seeds.load(network))
        // with none there is nothing left to go
        assertTrue(seeds.forget(network))
        assertFalse(seeds.forget(""))
        assertFalse(seeds.forget(null))
    }
}

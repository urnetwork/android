package com.bringyour.network.ui.wallet

import com.bringyour.sdk.BittensorLocalKeyStore
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PayoutKeyOwnerTest {
    private val network = "00000000-0000-0000-0000-000000000001"
    private val first = "00000000-0000-0000-0000-000000000002"
    private val second = "00000000-0000-0000-0000-000000000003"

    // No encrypted records or real keys. Each marker only identifies the caller that stored it.
    private class Items : BittensorLocalKeyStore {
        val markers = mutableMapOf<String, String>()
        val notes = mutableMapOf<Pair<String?, String?>, String>()
        var onRead: () -> Unit = {}
        override fun addKey(networkId: String?, mnemonic: String?, address: String?): Boolean {
            if (networkId == null || address == null || networkId in markers) return false
            markers[networkId] = address
            return true
        }
        override fun keyPhrase(networkId: String?): String = keyAddress(networkId)
        override fun keyAddress(networkId: String?): String {
            onRead()
            return markers[networkId].orEmpty()
        }
        override fun deleteKey(networkId: String?): Boolean = markers.remove(networkId) != null
        override fun readNote(networkId: String?, name: String?) = notes[networkId to name].orEmpty()
        override fun writeNote(networkId: String?, name: String?, value: String?) {
            notes[networkId to name] = value.orEmpty()
        }
    }

    @Test
    fun oneTeamTwoPeopleAndAnUnattributedLegacyItemRemainSeparate() {
        val items = Items()
        items.markers[network] = "unattributed"
        var signedIn = true
        val a = checkNotNull(PayoutKeyOwner.create(network, first) { signedIn })
        val b = checkNotNull(PayoutKeyOwner.create(network, second) { true })
        val old = OwnerPayoutKeyStore(a, items)
        assertEquals("", old.keyAddress(network))
        assertTrue(old.addKey(network, null, "first"))
        old.writeNote(network, "saved", "first note")
        signedIn = false
        val next = OwnerPayoutKeyStore(b, items)
        assertEquals("", next.keyPhrase(network))
        assertEquals("", next.readNote(network, "saved"))
        assertTrue(next.addKey(network, null, "second"))
        assertFalse(old.deleteKey(network))
        old.writeNote(network, "saved", "late note")
        assertEquals(Sdk.BittensorLocalKeyStoreUnavailable, old.keyAddress(network))
        assertEquals("second", next.keyAddress(network))
        assertTrue(next.deleteKey(network))
        val back = checkNotNull(PayoutKeyOwner.create(network, first) { true })
        assertEquals(a.storageId, back.storageId)
        assertNotEquals(a.storageId, b.storageId)
        assertNotEquals(a.storageId, network)
        val restored = OwnerPayoutKeyStore(back, items)
        assertEquals("first", restored.keyAddress(network))
        assertEquals("first note", restored.readNote(network, "saved"))
        assertEquals("unattributed", items.markers[network])
    }

    @Test
    fun aReadThatEndsAfterSignOutPublishesNothing() {
        val items = Items()
        var live = true
        val owner = checkNotNull(PayoutKeyOwner.create(network, first) { live })
        val store = OwnerPayoutKeyStore(owner, items)
        assertTrue(store.addKey(network, null, "marker"))
        assertFalse(store.deleteKey(second))
        items.onRead = { live = false }
        assertEquals(Sdk.BittensorLocalKeyStoreUnavailable, store.keyPhrase(network))
        assertNull(PayoutKeyOwner.create(network, null) { true })
        assertNull(PayoutKeyOwner.create("", first) { true })
        assertNull(PayoutKeyOwner.create(network, first) { false })
    }
}

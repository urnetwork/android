package com.bringyour.network.ui.bot.git

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import java.io.ByteArrayInputStream
import java.io.InputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Git and sign-ins: what is said of each refusal, when a form closes, and what becomes of a key the person brings. */
class GitWordsTest {

    // those a person can meet on this page
    private val refusalIds = listOf(
        Sdk.SidecarGitRefusedAddress, Sdk.SidecarGitRefusedAddressNotSsh, Sdk.SidecarGitRefusedCantRead, Sdk.SidecarGitRefusedDevice,
        Sdk.SidecarGitRefusedHostUnknown, Sdk.SidecarGitRefusedKeyNotPrivate, Sdk.SidecarGitRefusedKeyPassphrase, Sdk.SidecarGitRefusedKeyPublic,
        Sdk.SidecarGitRefusedKeyWaiting, Sdk.SidecarGitRefusedKeyWeak, Sdk.SidecarGitRefusedMaxCount, Sdk.SidecarGitRefusedName,
        Sdk.SidecarGitRefusedNetwork, Sdk.SidecarGitRefusedNoKey, Sdk.SidecarGitRefusedNotEnrolled, Sdk.SidecarGitRefusedNotFound,
        Sdk.SidecarGitRefusedOff, Sdk.SidecarGitRefusedOwnConnection, Sdk.SidecarGitRefusedOwnOff, Sdk.SidecarGitRefusedPolicyUnread,
        Sdk.SidecarGitRefusedUnavailable, Sdk.SidecarGitRefusedUnreachable, Sdk.SidecarGitRefusedWhichKey, Sdk.SidecarGitRefusedWrongPassphrase,
    )

    @Test
    fun eachRefusalHasWordsOfItsOwn() {
        val words = refusalIds.map(::gitRefusalWords)
        assertEquals(refusalIds.size, words.toSet().size)
        assertFalse(words.contains(R.string.something_went_wrong))
        // its words name the host
        assertEquals(0, gitRefusalWords(Sdk.SidecarGitRefusedHostChanged))
        for (id in listOf(Sdk.SidecarGitRefusedFailed, "a newer one")) assertEquals(R.string.something_went_wrong, gitRefusalWords(id))
    }

    @Test
    fun aFormClosesOnlyOnWhatWasDone() {
        for (id in listOf("", Sdk.SidecarGitNoticeRefused, Sdk.SidecarGitNoticeCheck)) assertFalse(id, gitNoticeIsDone(id))
        for (id in listOf(Sdk.SidecarGitNoticePersonSaved, Sdk.SidecarGitNoticePersonNoAddress, Sdk.SidecarGitNoticeKeySaved, Sdk.SidecarGitNoticeHostIsThere, Sdk.SidecarGitNoticeRepositoryAdded)) {
            assertTrue(id, gitNoticeIsDone(id))
        }
    }

    @Test
    fun aKeyIsReadWholeOrNotAtAll() {
        assertArrayEquals(byteArrayOf(1, 2, 3), gitKeyBytes(slowly(1, 2, 3), maxByteCount = 3))
        assertNull(gitKeyBytes(slowly(1, 2, 3, 4), maxByteCount = 3))
        assertNull(gitKeyBytes(ByteArrayInputStream(ByteArray(0)), maxByteCount = 3))
    }

    @Test
    fun aBroughtKeyStaysForAnotherTryAndIsOverwrittenAtTheEnd() {
        val held = byteArrayOf(1, 2, 3)
        val asked = mutableListOf<String>()
        val actions = object : GitActions {
            override fun makeKey(replacesKey: String, name: String) {
                asked += "make $replacesKey $name"
            }

            override fun bringKey(replacesKey: String, name: String, privateKey: ByteArray, passphrase: ByteArray) {
                asked += "bring $replacesKey $name ${privateKey.toList()} ${passphrase.size}"
                super.bringKey(replacesKey, name, privateKey, passphrase)
                assertArrayEquals(ByteArray(3), privateKey)
            }
        }
        val form = GitKeyForm("laptop")
        form.send("k1", actions)
        form.brings = true
        assertFalse(form.canSend)
        form.send("k1", actions)
        form.take(GitPrivateKey("id", held))
        assertTrue(form.canSend)
        form.send("k1", actions)
        // the passphrase was wrong: the same key goes again
        form.send("k1", actions)
        assertEquals(listOf("make k1 laptop", "bring k1 laptop [1, 2, 3] 0", "bring k1 laptop [1, 2, 3] 0"), asked)

        val next = byteArrayOf(4)
        form.take(GitPrivateKey("other", next))
        assertArrayEquals(ByteArray(3), held)
        form.clear()
        assertArrayEquals(ByteArray(1), next)
        assertFalse(form.canSend || form.unreadable)
        form.take(null)
        assertTrue(form.unreadable)
    }

    // one byte with each read, as a document may answer
    private fun slowly(vararg bytes: Byte): InputStream = object : InputStream() {
        private var at = 0
        override fun read(): Int = if (at < bytes.size) bytes[at++].toInt() else -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val next = read()
            if (next < 0) return -1
            b[off] = next.toByte()
            return 1
        }
    }
}

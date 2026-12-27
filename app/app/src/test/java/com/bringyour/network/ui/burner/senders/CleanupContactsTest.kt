package com.bringyour.network.ui.burner.senders

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CleanupContactsTest {
    @Test
    fun eachAddressIsHandedOverOnce() {
        assertEquals(
            listOf("Ana@Example.com", "ben@example.net"),
            contactAddresses(listOf(" Ana@Example.com ", null, "", "ana@example.com", "ben@example.net", "  ")),
        )
        assertEquals(emptyList<String>(), contactAddresses(emptyList()))
    }

    /** The permission is asked by a tap alone, and the contacts reach the core before a sender is counted or shown. */
    @Test
    fun contactsAreReadOnlyWhereThePersonAllowsItAndBeforeTheCount() {
        assertTrue(source("src/main/AndroidManifest.xml").contains("android.permission.READ_CONTACTS"))
        val tools = source("$BURNER/mailtools/MailToolsScreen.kt")
        assertEquals(1, Regex("contactsRequest\\.launch\\(").findAll(tools).count())
        assertTrue(tools.contains("override fun askContacts() = contactsRequest.launch(CleanupContacts.PERMISSION)"))
        assertEquals(1, Regex("actions::askContacts").findAll(tools).count())
        assertFalse(tools.contains("actions.askContacts"))
        val counted = tools.indexOf("controller.show(address, groupRepoId)")
        assertTrue(tools.indexOf("contacts.handOver()") in 0 until counted)
        // allowed just now: they are in the count that follows
        val again = tools.indexOf("contacts.handOver()", counted)
        assertTrue(again in 0 until tools.indexOf("countCleanup()", again))
        val wizard = source("$BURNER/senders/CleanupScreen.kt")
        assertTrue(wizard.indexOf("contacts.handOver()") in 0 until wizard.indexOf("controller.show(place)"))
        val contacts = source("$BURNER/senders/CleanupContacts.kt")
        assertTrue(contacts.indexOf("if (!allowed())") in 0 until contacts.indexOf("contentResolver.query("))
        assertFalse(contacts.contains("Log."))
    }

    private fun source(path: String): String =
        listOf(File(path), File("app/$path"), File("app/app/$path")).first { it.isFile }.readText()

    private companion object {
        const val BURNER = "src/main/java/com/bringyour/network/ui/burner"
    }
}

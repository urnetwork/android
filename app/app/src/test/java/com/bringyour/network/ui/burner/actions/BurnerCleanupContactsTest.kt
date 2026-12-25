package com.bringyour.network.ui.burner.actions

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BurnerCleanupContactsTest {
    @Test
    fun eachAddressIsHandedOverOnce() {
        assertEquals(
            listOf("Ana@Example.com", "ben@example.net"),
            contactAddresses(listOf(" Ana@Example.com ", null, "", "ana@example.com", "ben@example.net", "  ")),
        )
        assertEquals(emptyList<String>(), contactAddresses(emptyList()))
    }

    /** The permission is asked by a tap alone, and the contacts reach the core before a sender is counted. */
    @Test
    fun contactsAreReadOnlyWhereThePersonAllowsItAndBeforeTheCount() {
        assertTrue(source("src/main/AndroidManifest.xml").contains("android.permission.READ_CONTACTS"))
        val screen = source("src/main/java/com/bringyour/network/ui/burner/actions/BurnerCleanupScreen.kt")
        assertEquals(1, Regex("askContacts\\.launch\\(").findAll(screen).count())
        assertTrue(screen.contains("onClick = { askContacts.launch(PhoneContacts.PERMISSION) }"))
        val handed = screen.indexOf("cleanup.contacts(it)")
        assertTrue(handed in 0 until screen.indexOf("cleanup.count()"))
        val contacts = source("src/main/java/com/bringyour/network/ui/burner/actions/BurnerCleanupContacts.kt")
        assertTrue(contacts.indexOf("if (!allowed())") in 0 until contacts.indexOf("contentResolver.query("))
        assertFalse(contacts.contains("Log."))
    }

    private fun source(path: String): String =
        listOf(File(path), File("app/$path"), File("app/app/$path")).first { it.isFile }.readText()
}

package com.bringyour.network.ui.bot.balance

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the app keeps of the plan sheets beside the sdk goes with a network that was deleted, and with what is left of everybody (owner decisions 1170, 1471). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class PlansKeptTest {
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val kept = PlansKept(application)
    private val mine = PlansKept.rowOf("network-a", "member-a")
    private val mate = PlansKept.rowOf("network-a", "member-b")
    private val other = PlansKept.rowOf("network-b", "member-a")

    private fun keep() = listOf(mine, mate, other).forEach {
        kept.keepState(it, "a payment")
        kept.keepSuggestion(it, 2)
    }

    private fun files() = listOf("compute_plans", "first_suggestions").map { application.getSharedPreferences(it, Context.MODE_PRIVATE).all }

    @Test
    fun aRowIsOneMembersAndNamesNobody() {
        keep()
        assertEquals(3, setOf(mine, mate, other).size)
        assertEquals("a payment", PlansKept(application).state(mine))
        assertEquals(2, PlansKept(application).suggestion(mine))
        for (row in files().flatMap { it.keys }) assertFalse(row, row.contains("network-") || row.contains("member-"))
    }

    @Test
    fun aDeletedNetworkTakesItsRowsAndNoOthers() {
        keep()
        kept.eraseNetwork("network-a")
        for (row in listOf(mine, mate)) {
            assertEquals("", kept.state(row))
            assertEquals(0, kept.suggestion(row))
        }
        assertEquals("a payment", kept.state(other))
        assertEquals(2, kept.suggestion(other))
    }

    @Test
    fun aNetworkThatNobodyKnowsTakesNothing() {
        keep()
        kept.eraseNetwork("")
        assertEquals(listOf(3, 3), files().map { it.size })
    }

    @Test
    fun theEraseOfWhatIsLeftTakesEveryRow() {
        keep()
        kept.eraseAll()
        assertEquals(listOf(0, 0), files().map { it.size })
    }
}

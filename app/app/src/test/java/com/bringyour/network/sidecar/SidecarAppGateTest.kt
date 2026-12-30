package com.bringyour.network.sidecar

import com.bringyour.network.ui.shell.ShellLanding
import com.bringyour.network.ui.shell.ShellTab
import com.bringyour.network.ui.shell.ShellUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sdk's shell as a test sets it, with what the gate asked of it. */
internal class FakeSidecarShell(private val changed: () -> Unit = {}) : SidecarShell {
    override var isOpen = false
    override var isCurrent = true
    var working = false
    val calls = mutableListOf<String>()
    var closed = false
    var version = 1L
    var reads = 0

    override fun read() = ShellUi(
        version = version.also { reads += 1 },
        open = isOpen,
        titled = isOpen,
        tabs = if (isOpen) listOf(ShellTab("burner", "burner", working = working)) else ShellUi.CLOSED.tabs,
    )

    override fun setDeveloperShell(on: Boolean) {
        calls += "developer $on"
    }

    override fun setForeground(foreground: Boolean) {
        calls += "foreground $foreground"
    }

    override fun refreshAvailability() {
        calls += "refresh"
    }

    override fun tap(selectedTabId: String, tappedTabId: String, atRoot: Boolean) = "open"

    override fun tabAfterChange(selectedTabId: String) = "connect"

    override fun land(link: String) = ShellLanding("connect", true, emptyList(), false)

    override fun landSurvey() = ShellLanding("account", false, listOf("survey"), false)

    override fun close() {
        closed = true
    }

    /** The sdk's shell opens or closes, and tells it. */
    fun turn(open: Boolean) {
        isOpen = open
        changed()
    }
}

/**
 * The app's side of the shell over a fake of the sdk's: closed until the sdk
 * says otherwise and at once when a sign-in ends, one shell for each Api, and
 * the developer switch, kept across a restart and read by no release build.
 * The rules are the sdk's (sidecar_shell_rules_test.go).
 */
class SidecarAppGateTest {

    /** The preferences, outliving each gate as they outlive the process. */
    private class Store(
        var stored: Boolean = false,
        var failReads: Boolean = false,
    ) : SidecarGateStore {
        var reads = 0
        var writes = 0

        override fun readDeveloperShell(): Boolean {
            reads += 1
            if (failReads) {
                throw IllegalStateException("credential storage is locked")
            }
            return stored
        }

        override fun writeDeveloperShell(open: Boolean) {
            writes += 1
            stored = open
        }
    }

    private val shells = mutableListOf<FakeSidecarShell>()

    private fun gate(allowed: Boolean = false, store: SidecarGateStore = Store()) = SidecarAppGate(
        developerSwitchAllowed = allowed,
        testChannel = false,
        store = store,
        openShell = { changed -> FakeSidecarShell(changed).also { shells += it } },
        post = { it() },
    )

    @Test
    fun closedWithTheAppsOwnTabsUntilTheSdkSaysOtherwise() {
        val gate = gate()
        assertFalse(gate.open.value)
        assertEquals(ShellUi.CLOSED, gate.ui.value)
        assertEquals("a tab stays while nothing says", "burner", gate.tabAfterChange("burner"))

        gate.follow()
        assertFalse(gate.open.value)
        shells.single().turn(open = true)
        assertTrue(gate.open.value)
        assertEquals(listOf("burner"), gate.ui.value.tabs.map { it.id })
        shells.single().turn(open = false)
        assertFalse(gate.open.value)
    }

    @Test
    fun anEndedSignInClosesItBeforeTheSnapshotFollows() {
        val gate = gate()
        gate.follow()
        shells.single().turn(open = true)
        // another sign-in took over, and the sdk has not told it yet
        shells.single().isOpen = false
        assertFalse(gate.opensNow)
        gate.follow()
        assertFalse(gate.open.value)
        assertEquals(1, shells.single().calls.count { it == "refresh" })
    }

    @Test
    fun anotherApiHasItsOwnShell() {
        val gate = gate()
        gate.follow()
        val first = shells.single()
        first.turn(open = true)
        first.isCurrent = false
        gate.follow()

        assertTrue(first.closed)
        assertEquals(2, shells.size)
        assertFalse(gate.open.value)
        // what the first still tells is not the app's
        first.turn(open = true)
        assertFalse(gate.open.value)
        shells.last().turn(open = true)
        assertTrue(gate.open.value)
    }

    @Test
    fun theHostHasEachShellBeforeTheOneBeforeItCloses() {
        val gate = gate()
        val handed = mutableListOf<Pair<SidecarShell?, Boolean>>()
        gate.handShells { handed += it to (shells.firstOrNull()?.closed == true) }
        gate.follow()
        shells.single().isCurrent = false
        gate.follow()
        // null before there is an Api, then each, the first still open as the second is handed over
        assertEquals(listOf(null to false, shells[0] to false, shells[1] to false), handed)
        assertTrue(shells[0].closed)
    }

    @Test
    fun eachShellHearsWhetherTheAppShows() {
        val gate = gate()
        // a push started the process: its shell opens behind, where no icon may move
        gate.follow()
        val first = shells.single()
        assertEquals(listOf("foreground false"), first.calls.filter { it.startsWith("foreground") })
        gate.setForeground(true)
        gate.setForeground(false)
        assertEquals(listOf("foreground false", "foreground true", "foreground false"), first.calls.filter { it.startsWith("foreground") })

        // another Api's shell, opened while the app shows, is not left behind
        gate.setForeground(true)
        first.isCurrent = false
        gate.follow()
        assertEquals(listOf("foreground true"), shells.last().calls.filter { it.startsWith("foreground") })
    }

    @Test
    fun aTabWorksWhileTheSdkSaysSo() {
        val gate = gate()
        gate.follow()
        val shell = shells.single()
        shell.turn(open = true)
        assertFalse(gate.ui.value.tabs.single().working)
        shell.working = true
        shell.turn(open = true)
        assertTrue(gate.ui.value.tabs.single().working)
        shell.working = false
        shell.turn(open = true)
        assertFalse(gate.ui.value.tabs.single().working)
    }

    /** What the sdk tells is read on its thread, and can come after a newer one that a sign-in's change read here. */
    @Test
    fun anOlderSnapshotIsNotShownAfterANewerOne() {
        val posted = mutableListOf<() -> Unit>()
        val gate = SidecarAppGate(
            developerSwitchAllowed = false,
            testChannel = false,
            store = Store(),
            openShell = { changed -> FakeSidecarShell(changed).also { shells += it } },
            post = { posted += it },
        )
        gate.follow()
        val shell = shells.single()
        shell.working = true
        shell.turn(open = true)
        shell.working = false
        shell.version = 2
        gate.follow()
        posted.forEach { it() }
        assertTrue(gate.open.value)
        assertFalse(gate.ui.value.tabs.single().working)
    }

    @Test
    fun aChangeIsReadWhereItIsToldAndTheNewestShows() {
        val posted = mutableListOf<() -> Unit>()
        lateinit var shell: FakeSidecarShell
        val gate = SidecarAppGate(
            developerSwitchAllowed = false,
            testChannel = false,
            store = Store(),
            openShell = { changed -> FakeSidecarShell(changed).also { shell = it } },
            post = { posted += it },
        )
        gate.follow()
        val atOpen = shell.reads
        shell.version = 2
        shell.turn(open = true)
        shell.version = 3
        shell.working = true
        shell.turn(open = true)
        assertEquals("each on the thread that tells it", atOpen + 2, shell.reads)
        // the two posts change places
        posted.reversed().forEach { it() }
        assertEquals("and none on the main thread", atOpen + 2, shell.reads)
        assertEquals(3L, gate.ui.value.version)
        assertTrue(gate.ui.value.tabs.single().working)
        assertTrue(gate.open.value)
    }

    @Test
    fun theSwitchIsKeptAcrossARestart() {
        val store = Store()
        val gate = gate(allowed = true, store = store)
        gate.follow()
        gate.setDeveloperShell(true)
        gate.setDeveloperShell(true)
        assertTrue(gate.developerShell.value)
        assertEquals(1, store.writes)
        assertEquals("developer true", shells.single().calls.last())

        val restarted = gate(allowed = true, store = store)
        assertTrue(restarted.developerShell.value)
        restarted.follow()
        assertTrue("developer true" in shells.last().calls)
    }

    @Test
    fun aStoreThatCannotBeReadKeepsItClosed() {
        assertFalse(gate(allowed = true, store = Store(stored = true, failReads = true)).developerShell.value)
    }

    @Test
    fun theStoreIsReadAtTheFirstUse() {
        val store = Store(stored = true)
        val gate = gate(allowed = true, store = store)
        assertEquals(0, store.reads)
        gate.follow()
        gate.follow()
        assertEquals(1, store.reads)
    }

    @Test
    fun aReleaseBuildNeitherReadsNorWritesTheSwitch() {
        val store = Store(stored = true)
        val gate = gate(allowed = false, store = store)
        gate.follow()
        gate.setDeveloperShell(true)
        assertFalse(gate.developerShell.value)
        assertEquals(0, store.reads)
        assertEquals(0, store.writes)
    }
}

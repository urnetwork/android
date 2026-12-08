package com.bringyour.network.ui.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The always use extenders switch of the connect drawer's extender section
 * (sdk EXTENDER-ALWAYS.md): what it shows as the device's answer, taps and
 * statuses arrive, when the "No extender reachable" line shows, and, read
 * from the source since the drawer needs a device, that the view model and
 * the drawer use those rules and that the section and its switch show with
 * no extender found (owner, 2026-12-04).
 */
class AlwaysUseExtendersTest {

    @Test
    fun theSwitchIsOffUntilTheDeviceAnswers() {
        assertFalse(AlwaysUseExtendersUi().on)
    }

    @Test
    fun theDevicesAnswerIsShownWhenTheSectionAppears() {
        assertTrue(AlwaysUseExtendersUi().seeded(true).on)
        assertFalse(AlwaysUseExtendersUi().seeded(true).seeded(false).on)
    }

    @Test
    fun withNothingHeldEachStatusIsShown() {
        val shown = AlwaysUseExtendersUi()
            .withStatus(true)
        assertTrue(shown.on)
        assertFalse(shown.withStatus(false).on)
    }

    @Test
    fun aStatusFromBeforeATapDoesNotTurnTheSwitchBack() {
        // the status in flight when the user turned the switch on still says off
        val tapped = AlwaysUseExtendersUi().withStatus(false).tapped(true)
        assertTrue(tapped.on)
        val stale = tapped.withStatus(false)
        assertTrue(stale.on)
        // the device's next status agrees, and statuses are followed again
        val agreed = stale.withStatus(true)
        assertTrue(agreed.on)
        assertEquals(null, agreed.held)
        assertFalse(agreed.withStatus(false).on)
    }

    @Test
    fun aQueuedWriteHoldsOverTheLastKnownStatus() {
        // a remote device out of contact answers with the queued write while
        // its status is the last one it knew
        val seeded = AlwaysUseExtendersUi().seeded(true)
        assertTrue(seeded.withStatus(false).on)
        assertTrue(seeded.withStatus(false).withStatus(true).on)
    }

    @Test
    fun theLatestTapWins() {
        val ui = AlwaysUseExtendersUi().tapped(true).tapped(false)
        assertFalse(ui.on)
        // the status of the first tap is older than the second
        assertFalse(ui.withStatus(true).on)
        assertFalse(ui.withStatus(true).withStatus(false).on)
    }

    @Test
    fun noExtenderReachableShowsOnlyWithTheSwitchOn() {
        assertTrue(AlwaysUseExtendersUi().seeded(true).noExtenderReachableShown(true))
        assertFalse(AlwaysUseExtendersUi().seeded(true).noExtenderReachableShown(false))
        // turned off: the line goes at once, before the next status
        assertFalse(AlwaysUseExtendersUi().seeded(true).tapped(false).noExtenderReachableShown(true))
    }

    private fun source(name: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/$name") }
            .firstOrNull { it.isFile }
        assertNotNull(name, file)
        return file!!.readText()
    }

    private fun between(source: String, start: String, end: String): String {
        val from = source.indexOf(start)
        assertTrue("missing $start", 0 <= from)
        val to = source.indexOf(end, from)
        assertTrue("missing after $start: $end", 0 <= to)
        return source.substring(from, to)
    }

    @Test
    fun theViewModelSeedsFollowsAndWrites() {
        val viewModel = source("ui/stats/ExtenderStatusViewModel.kt")
        val open = between(viewModel, "private fun openDeviceSubscription", "\n    }")
        assertTrue(open, open.contains("device.alwaysUseExtenders"))
        // the seed is read with the first status, off the main thread, and
        // published before it
        assertTrue(open, open.indexOf("device.alwaysUseExtenders") < open.indexOf("device.extenderStatus"))
        val publish = between(viewModel, "private fun publish(reading: ExtenderStatusReading)", "\n    }")
        assertTrue(publish, publish.contains("alwaysUseExtenders.seeded("))
        assertTrue(publish, publish.indexOf("seeded(") < publish.indexOf("applyStatus("))
        val apply = between(viewModel, "private fun applyStatus(next: ExtenderPanelUi)", "\n    }")
        assertTrue(apply, apply.contains("alwaysUseExtenders.withStatus(next.alwaysUseExtenders)"))
        val write = between(viewModel, "val setAlwaysUseExtenders", "\n    }")
        assertTrue(write, write.contains("alwaysUseExtenders.tapped(on)"))
        assertTrue(write, write.contains("deviceManager.alwaysUseExtenders = on"))
        val mapping = between(viewModel, "private fun extenderPanelUi(", "\n}")
        assertTrue(mapping, mapping.contains("alwaysUseExtenders = status.alwaysUseExtenders"))
        assertTrue(mapping, mapping.contains("noExtenderReachable = status.noExtenderReachable"))
    }

    @Test
    fun withNoDeviceTheSettingIsSavedForTheNextDevice() {
        // with a device the device takes it; with none the account's saved
        // setting does, under deviceLock; the getter reads it as it is
        val manager = source("DeviceManager.kt")
        val setting = between(manager, "var alwaysUseExtenders: Boolean", "\n\n")
        assertTrue(setting, setting.contains("device?.alwaysUseExtenders ?: asyncLocalState?.localState?.alwaysUseExtenders ?: false"))
        val write = between(setting, "set(it) = synchronized(deviceLock) {", "\n        }")
        val onDevice = write.indexOf("liveDevice.alwaysUseExtenders = it")
        val saved = write.indexOf("localState.setAlwaysUseExtenders(it)")
        assertTrue(write, 0 <= onDevice && onDevice < saved)
        assertTrue(write, write.contains("if (liveDevice != null) {"))
        // the device a write goes to is the device, or a built device (a
        // restore's or a sign-in's) configured and waiting for its
        // publication on the main thread
        assertTrue(write, write.contains("val liveDevice = writableDeviceLocked()"))
        assertTrue(manager.contains("private fun writableDeviceLocked(): DeviceLocal? = device ?: builtDevice"))
        // and the saved setting reaches the next device: it is built on the
        // same network space, and its configuration, under deviceLock as the
        // write is, loads the saved preferences and waits for its publication
        // (a restore's and a sign-in's alike), so a write with no device lands
        // before that load or on the device after
        assertTrue(manager.contains("val asyncLocalState get() = networkSpace?.asyncLocalState"))
        assertTrue(manager.contains("createDeviceLocalWithDefaults(\n                        networkSpace = networkSpace,"))
        val configure = between(manager, "configure = {", "addLocalStateChangeSubscriptionsLocked(localState, newDevice")
        val locked = configure.indexOf("synchronized(deviceLock) {")
        val load = configure.indexOf("newDevice.load()")
        assertTrue(configure, 0 <= locked && locked < load)
        assertFalse(configure, configure.contains("device = newDevice"))
        // a sign-in builds as a restore does, after the device it replaces
        // is gone (it saves to the preferences the new one loads)
        assertFalse(manager.contains("    fun initDevice("))
        val signIn = between(manager, "    internal fun beginSignInDevice(): Long {", "\n    }\n")
        assertTrue(signIn, signIn.contains("if (device != null) {\n            clearDevice()"))
        val restore = between(manager, "    internal fun buildDevice(", "\n    }\n")
        assertTrue(restore, restore.indexOf("val subs = configure()") < restore.indexOf("builtDevice = newDevice"))
    }

    @Test
    fun theViewModelShowsTheSavedSettingWithNoDevice() {
        val viewModel = source("ui/stats/ExtenderStatusViewModel.kt")
        val init = between(viewModel, "    init {", "\n    }")
        assertTrue(init, init.contains("alwaysUseExtenders = alwaysUseExtenders.seeded(deviceManager.alwaysUseExtenders)"))
        val change = between(viewModel, "deviceManager.addDeviceChangeListener { device ->", "subscriptionOwner.setDevice(device)")
        assertTrue(change, change.contains("alwaysUseExtenders = AlwaysUseExtendersUi().seeded(deviceManager.alwaysUseExtenders)"))
    }

    @Test
    fun theSwitchShowsWithZeroExtenders() {
        // the client statistics card draws the extender section between the
        // families and the blocked plot whatever the status, with no
        // condition on an extender network or on the switch
        val sections = source("ui/stats/ConnectStatsSections.kt")
        val card = between(sections, "IpFamilyStatusRow(", "route = ThroughputRoute.BLOCK")
        assertTrue(card, card.contains("ExtenderPanel("))
        assertFalse(card, card.contains("if ("))
        assertFalse(card, card.contains("present"))
        assertTrue(card, card.contains("setAlwaysUseExtenders = extenderStatusViewModel.setAlwaysUseExtenders"))
        // and the panel draws the switch row first, under no condition: with
        // zero extenders it shows 0 of 0, the gossip network and the switch
        val panel = source("ui/stats/ExtenderPanel.kt")
        val body = between(panel, "fun ExtenderPanel(", "fun ExtenderRing(")
        val beforeSwitch = body.substring(0, body.indexOf("URSwitch("))
        assertTrue(body, body.contains("URSwitch("))
        assertFalse(beforeSwitch, beforeSwitch.contains("if ("))
        assertTrue(panel.contains("R.string.always_use_extenders)"))
        assertTrue(panel.contains("R.string.always_use_extenders_help"))
        assertTrue(panel.contains("R.string.no_extender_reachable"))
        assertTrue(panel.contains("alwaysUseExtenders.noExtenderReachableShown(panel.noExtenderReachable)"))
        assertTrue(panel.contains("setAlwaysUseExtenders(!alwaysUseExtenders.on)"))
    }
}

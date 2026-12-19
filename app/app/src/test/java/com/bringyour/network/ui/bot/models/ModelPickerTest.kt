package com.bringyour.network.ui.bot.models

import com.bringyour.network.ui.bot.BotRead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Control answers separately from requests, including late answers from an old host. */
internal class PickerTestHost : ModelPickerController {
    val reads = ArrayDeque<(BotRead<Map<ModelTask, PickerListing>>) -> Unit>()
    val writes = mutableListOf<Triple<ModelTask, String, Boolean>>()
    var resetChoices = emptyMap<String, String>()
    var resets = 0
    val programs = mutableListOf<Pair<ModelPickerProgram, Triple<ModelTask, String, Boolean>>>()

    override fun setProgramPick(
        program: ModelPickerProgram,
        task: ModelTask,
        id: String,
        acknowledged: Boolean,
        answer: (BotRead<Unit>) -> Unit,
    ) {
        programs += program to Triple(task, id, acknowledged)
        answer(BotRead.Ok(Unit))
    }

    override fun picker(answer: (BotRead<Map<ModelTask, PickerListing>>) -> Unit) {
        reads.addLast(answer)
    }

    override fun setPick(task: ModelTask, id: String, acknowledged: Boolean, answer: (BotRead<Unit>) -> Unit) {
        writes += Triple(task, id, acknowledged)
        answer(BotRead.Ok(Unit))
    }

    override fun resetPicks(reviewed: Map<String, String>, answer: (BotRead<Unit>) -> Unit) {
        resetChoices = reviewed
        resets++
        answer(BotRead.Ok(Unit))
    }

    fun deliver(listing: PickerListing) {
        val result = ModelTask.entries.associateWith { task -> listing.copy(task = task.id) }
        reads.removeFirst()(BotRead.Ok(result))
    }
}

class ModelPickerTest {
    private val own = PickerRow(
        id = "local", name = "Gemma", price = "Local · free", privacy = "on this device", group = "On this device",
        local = true, free = true, own = true, tag = PickerTag(status = "No tag yet"),
        worker = PickerMember("local", "local", true),
    )
    private val pair = own.copy(
        id = "local+mentor:expert", free = false, own = false, acknowledge = true,
        mentor = PickerMember("expert", "none", true, disclosure = "OpenAI sees what it reviews"),
        tag = PickerTag(display = "3.2× · projected", projected = true, recommended = true),
    )
    private val listing = PickerListing(
        task = "files", title = "Recommended for Files and data", recommendations = listOf(pair.id),
        rows = listOf(own, pair, own.copy(id = "other", own = false, disabled = "Not allowed")),
    )

    @Test
    fun onlyDeclaredPairRolesAreSelectable() {
        assertTrue(pair.enabled)
        assertTrue(pair.copy(id = "local+fallback:expert").enabled)
        assertFalse(pair.copy(id = "local+review:expert").enabled)
        assertFalse(pair.copy(id = "local+reviewer:expert").enabled)
        assertFalse(pair.copy(id = "local+mentor:other").enabled)
        assertFalse(pair.copy(mentor = null).enabled)
        assertFalse(pair.copy(wholeTask = true).enabled)
        val managed = own.copy(id = "google-agent", worker = PickerMember("google-agent", "none", true), wholeTask = true)
        assertTrue(managed.enabled)
        assertFalse(managed.copy(id = "google-agent+review:expert").enabled)
        val missingOffer = own.copy(wholeTask = true, id = "attached+" + "a".repeat(64))
        assertFalse(missingOffer.enabled)
        assertNull(missingOffer.taskOffer(0))
    }

    @Test
    fun everyProjectedBadgeUsesTheDeviceLanguage() {
        val qualified = "3.2× · prognostiziert"
        assertEquals(qualified, pair.badgeText("prognostiziert"))
        val number = pair.copy(tag = pair.tag.copy(display = "3.2×"))
        assertEquals(qualified, number.badgeText("prognostiziert"))
        val measured = number.copy(tag = number.tag.copy(projected = false))
        assertEquals("3.2×", measured.badgeText("prognostiziert"))
        assertEquals("Unavailable", pair.copy(disabled = "Unavailable").badgeText("prognostiziert"))
    }

    @Test
    fun onlyTheCurrentExpandedPersonalListCanOpenGooglePlans() {
        val host = PickerTestHost()
        val model = ModelPickerModel { it() }
        var opened = 0
        model.bind(host)
        model.show(true)
        host.deliver(listing)
        val first = checkNotNull(model.ui.listing)
        val at = model.generation
        val press = { model.googlePlans(first, at) { opened++ } }
        press()
        assertEquals(0, opened)
        model.all()
        press()
        assertEquals(1, opened)
        model.refresh()
        press()
        host.deliver(listing.copy(pick = own.id))
        press()
        model.bind(null)
        press()
        model.bind(host)
        host.deliver(listing)
        model.all()
        model.googlePlans(checkNotNull(model.ui.listing), at) { opened++ }
        model.target(null, { error("not a model choice") }) {}
        host.deliver(listing)
        model.all()
        model.googlePlans(checkNotNull(model.ui.listing), model.generation) { opened++ }
        model.target(ModelPickerProgram("project", "version", "files", own.id)) {}
        host.deliver(listing)
        model.all()
        model.googlePlans(checkNotNull(model.ui.listing), model.generation) { opened++ }
        assertEquals(1, opened)
        assertTrue(host.writes.isEmpty() && host.programs.isEmpty() && host.resets == 0)
    }

    @Test
    fun refusedRowsAndLostChoicesNeverSend() {
        val host = PickerTestHost()
        val model = ModelPickerModel { it() }
        model.bind(host)
        model.show(true)
        host.deliver(listing)
        model.task(ModelTask.FILES)
        assertEquals(listOf(own, pair), model.ui.listing?.visible(false))
        model.all()
        model.pick(listing.rows.last())
        model.pick(pair)
        assertEquals(pair.id, model.ui.confirm)
        assertTrue(host.writes.isEmpty())
        model.refresh()
        host.deliver(listing.copy(rows = listOf(own), recommendations = emptyList()))
        assertNull(model.ui.confirm)
        model.pick(pair)
        assertTrue(host.writes.isEmpty())
        model.pick(own)
        assertEquals(listOf(Triple(ModelTask.FILES, own.id, false)), host.writes)
    }

    @Test
    fun oneConfirmedPairAndOneConfirmedReset() {
        val host = PickerTestHost()
        val model = ModelPickerModel { it() }
        model.bind(host)
        model.show(true)
        host.deliver(listing)
        model.task(ModelTask.FILES)
        model.pick(pair)
        model.pick(pair)
        assertEquals(listOf(Triple(ModelTask.FILES, pair.id, true)), host.writes)
        host.deliver(listing.copy(pick = pair.id))
        model.reset()
        assertTrue(model.ui.reset)
        assertEquals(0, host.resets)
        model.reset()
        assertFalse(model.ui.reset)
        assertEquals(1, host.resets)
        assertEquals(ModelTask.entries.associate { it.id to pair.id }, host.resetChoices)
    }

    @Test
    fun earlierHostCannotInstallAChoice() {
        val first = PickerTestHost()
        val current = PickerTestHost()
        val model = ModelPickerModel { it() }
        model.show(true)
        model.bind(first)
        model.bind(current)
        first.deliver(listing)
        assertNull(model.ui.listing)
        current.deliver(listing)
        model.task(ModelTask.FILES)
        model.pick(pair)
        model.bind(null)
        assertNull(model.ui.confirm)
        assertTrue(model.ui.lists.isEmpty())
    }

    @Test
    fun selectingOneRefinerKeepsItsEffortAndWritesNoDefaults() {
        val host = PickerTestHost()
        val model = ModelPickerModel { it() }
        val chosen = mutableListOf<String>()
        val names = listOf("engy-worker-low", "engy-worker-high")
        val worker = PickerMember(names.last(), "a1", true, names = names)
        val low = own.copy(id = names.first(), worker = worker, acknowledge = true)
        val invalid = low.copy(id = "engy-worker")
        val managed = own.copy(id = "google-agent", worker = PickerMember("google-agent", "none", true), wholeTask = true)
        val rows = listing.copy(pick = pair.id, rows = listOf(low, invalid, pair, managed))
        model.bind(host)
        model.target(null, choose = { chosen += it }) {}
        model.show(true)
        host.deliver(rows)
        model.task(ModelTask.FILES) { error("saved personal task") }
        model.settings(true)
        model.reset()
        assertFalse(model.ui.settings)
        assertFalse(model.ui.reset)
        assertEquals(listOf(low), model.ui.listing?.rows)
        assertTrue(model.ui.listing?.recommendations.orEmpty().isEmpty())
        assertEquals("", model.ui.listing?.pick)
        model.pick(invalid)
        model.pick(managed)
        model.pick(pair)
        assertNull(model.ui.confirm)
        model.pick(low)
        assertTrue(chosen.isEmpty())
        assertEquals(low.id, model.ui.confirm)
        model.pick(low)
        model.pick(low)
        assertEquals(listOf(names.first()), chosen)
        assertTrue(host.writes.isEmpty())
        assertTrue(host.programs.isEmpty())
        assertEquals(0, host.resets)
    }

    @Test
    fun selectingAcrossHostsRefusesTheOldChoice() {
        val host = PickerTestHost()
        val model = ModelPickerModel { it() }
        model.target(null, choose = { error("used a stale choice") }) {}
        model.bind(host)
        model.show(true)
        model.bind(PickerTestHost())
        host.deliver(listing)
        model.pick(own)
        assertTrue(model.ui.lists.isEmpty())
        assertTrue(model.ui.failed)
        assertTrue(host.writes.isEmpty())
    }

    @Test
    fun programEditsCannotChangeMemberDefaults() {
        val host = PickerTestHost()
        val model = ModelPickerModel { it() }
        val target = ModelPickerProgram("project", "version", "files", own.id)
        var saved = false
        model.bind(host)
        model.target(target) { saved = true }
        model.show(true)
        host.deliver(listing.copy(pick = pair.id))
        assertEquals(own.id, model.ui.listing?.pick)
        model.settings(true)
        model.reset()
        assertFalse(model.ui.settings)
        assertFalse(model.ui.reset)
        model.pick(pair)
        assertFalse(saved)
        model.pick(pair)
        assertTrue(saved)
        assertTrue(host.writes.isEmpty())
        assertEquals(listOf(target to Triple(ModelTask.FILES, pair.id, true)), host.programs)
        val replacement = PickerTestHost()
        model.bind(replacement)
        assertTrue(model.ui.lists.isEmpty())
        model.pick(own)
        assertTrue(replacement.writes.isEmpty())
        assertTrue(replacement.programs.isEmpty())
    }
}

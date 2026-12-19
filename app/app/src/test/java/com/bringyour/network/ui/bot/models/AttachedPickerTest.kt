package com.bringyour.network.ui.bot.models

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.attached.HarnessOffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachedPickerTest {
    private val id = "ab".repeat(32)
    private val settings = ModelsSettings("", null, false, false)
    private val now = 1_800_000_000_000L
    private val rawRow = """
        {
          "id":"attached+$id","name":"Opus · Claude Code · work on laptop","group":"Attached sessions",
          "price":"Your plan","privacy":"The harness provider sees the task","local":false,"free":false,
          "whole_task":true,"tag":{},"worker":{
            "kind":"attached","name":"harness/claude/opus","label":"none","provider":"harness:claude",
            "signed":false,"efforts":["low","max"],
            "attached":{
              "id":"$id","name":"harness/claude/opus","binary":"claude","harness":"Claude Code",
              "model":"Opus","device":"laptop","project":"work","session":"session","permission":"read",
              "effort":"max","path":"hook","updated_ms":$now,"closed":false,"busy":false,
              "disclosure":{"id":"harness:claude","version":1,"text":"Current review"}
            }
          }
        }
    """.trimIndent()

    private fun read(rows: String) = PickerListing.read(
        """{"task":"chat","title":"Chat","recommendations":[],"rows":[$rows]}""",
        ModelTask.CHAT,
    )

    @Test
    fun onlyTheVisibleCurrentPersonalOfferOpensAReviewAndNeverWrites() {
        val one = read(rawRow)
        val row = one.rows.single()
        assertEquals(row, SidecarJson.decodeFromString(PickerRow.serializer(), rawRow))
        val host = PickerTestHost()
        val model = ModelPickerModel { it() }
        val reviews = mutableListOf<String>()
        model.bind(host)
        model.show(true)
        host.deliver(one)
        assertEquals(listOf(row), model.ui.listing?.visible(false))
        assertTrue(one.singleModels().rows.isEmpty())
        assertFalse(row.enabled)
        model.pick(row)
        model.openTask(row, settings, now) { reviews.add(it) }
        assertEquals(listOf(id), reviews)
        model.openTask(row, settings, now + HarnessOffer.OFFER_LIFETIME) { reviews.add(it) }
        model.show(false)
        model.openTask(row, settings, now) { reviews.add(it) }
        model.show(true)
        model.openTask(row, settings, now) { reviews.add(it) }
        val fresh = PickerTestHost()
        model.bind(fresh)
        host.deliver(one)
        fresh.deliver(read(rawRow))
        model.openTask(row, settings, now) { reviews.add(it) }
        assertEquals(listOf(id), reviews)
        assertTrue(host.writes.isEmpty() && fresh.writes.isEmpty())
        assertTrue(host.programs.isEmpty() && fresh.programs.isEmpty())
    }

    @Test
    fun defaultProgramAndSelectionOnlyNeverAdoptTheSession() {
        val one = read(rawRow)
        val row = one.rows.single()
        val host = PickerTestHost()
        val model = ModelPickerModel { it() }
        model.target(ModelPickerProgram("program", "version", "chat", row.id)) { error("changed program") }
        model.bind(host)
        model.show(true)
        host.deliver(one)
        assertTrue(model.ui.listing!!.rows.isEmpty())
        assertEquals("", model.ui.listing!!.pick)
        model.pick(row)
        model.openTask(row, settings, now) { error("opened by a program") }
        model.target(null, { error("chose a session as a model") }) {}
        host.deliver(one)
        assertTrue(model.ui.listing!!.rows.isEmpty())
        model.pick(row)
        model.openTask(row, settings, now) { error("opened by a single-model chooser") }
        assertTrue(host.writes.isEmpty() && host.programs.isEmpty())
        val catalog = ModelsJson.catalog(
            """{"entries":[{"kind":"attached","name":"harness/claude/opus","provider":"harness:claude"}]}""",
        )
        assertTrue(catalog.entries.isEmpty())
    }

    @Test
    fun refusedAndAmbiguousRowsStayInert() {
        val one = read(rawRow)
        val row = one.rows.single()
        val member = requireNotNull(row.worker)
        val offer = requireNotNull(member.attached)
        assertTrue(runCatching { read("$rawRow,$rawRow") }.isFailure)
        assertTrue(row.taskAllowed(settings.copy(allow = listOf("harness:*"))))
        assertTrue(row.taskAllowed(settings.copy(allow = listOf("harness:claude"))))
        assertTrue(row.taskAllowed(settings.copy(allow = listOf("*"))))
        assertFalse(row.taskAllowed(settings.copy(allow = listOf("claude"))))
        assertFalse(row.taskAllowed(settings.copy(allow = emptyList())))
        assertFalse(row.taskAllowed(settings.copy(teeOnly = true)))
        assertFalse(row.taskAllowed(settings.copy(readRule = ModelsReadRule.TEAM)))
        assertFalse(row.taskAllowed(settings.copy(unreadable = true)))
        assertNull(row.taskOffer(now - 1))
        assertNull(row.copy(id = "attached+" + "cd".repeat(32)).taskOffer(now))
        assertNull(row.copy(worker = member.copy(signed = true)).taskOffer(now))
        assertNull(row.copy(worker = member.copy(attached = offer.copy(disclosure = null))).taskOffer(now))
        val closed = row.copy(worker = member.copy(attached = offer.copy(closed = true)), disabled = "Session closed")
        assertEquals(listOf(closed), one.copy(rows = listOf(closed)).visible(false))
        assertNull(closed.taskOffer(now))
        for (rule in listOf("tee_only", "floor", "provider", "allow", "unknown")) {
            val refused = row.copy(worker = member.copy(unavailable = "model_refused", refusedBy = rule), disabled = "Unavailable")
            val full = one.copy(rows = listOf(refused))
            assertTrue(full.visible(false).isEmpty())
            assertEquals(listOf(refused), full.visible(true))
            assertNull(refused.taskOffer(now))
            assertFalse(refused.taskAllowed(settings))
            val stale = refused.copy(worker = requireNotNull(refused.worker).copy(attached = offer.copy(closed = true)))
            val staleListing = one.copy(rows = listOf(stale))
            assertTrue(staleListing.visible(false).isEmpty())
            assertEquals(listOf(stale), staleListing.visible(true))
            assertFalse(stale.taskAllowed(settings))
            assertNull(stale.taskOffer(now))
        }
        val unknownRule = closed.copy(worker = requireNotNull(closed.worker).copy(unavailable = "model_refused"))
        assertTrue(one.copy(rows = listOf(unknownRule)).visible(false).isEmpty())
    }
}

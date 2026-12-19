package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A fabricated local quote carries no grant. These controls cover only its presentation. */
class ProgramReviewTermsTest {
    private fun read(value: String) = SidecarJson.parseToJsonElement(value) as JsonObject
    private val id = "00000000-0000-4000-8000-000000000101"
    private val quote = """{"timing_offer":{"window_seconds":1800,"saving_nano_usd":400000000}}"""
    private val card = """{"choice":"auto","model":"editor","label":"A1","worst_case_nano_usd":3}"""
    private val approval = """{"run_budget":{"amount":12},"month_budget":{"amount":30},
        "agents":[{"name":"writer","reviewer":$card},{"name":"reader","reviewer":$card}]}"""

    @Test
    fun aChoiceAlwaysRequiresAnotherReviewOfTheSameDraft() {
        val original = read("""{"trigger":"daily 07:00 due 07:30","zone":"UTC","runner":"$id"}""")
        val offer = read(quote)
        assertNull(programTimingDraft(original, read("{}"), true))
        val waiting = requireNotNull(programTimingDraft(original, offer, true))
        assertEquals(true, waiting.flag("cheapest_by"))
        assertNull(programTimingDraft(waiting, offer, true))
        assertEquals(original, programTimingDraft(waiting, offer, false))
        assertNull(original["cheapest_by"])
        checkProgramTerms(original, offer, read(approval), original)
        checkProgramTerms(waiting, offer, read(approval), waiting)
        for (case in listOf(
            { checkProgramTerms(original, offer, read(approval), waiting) },
            { checkProgramTerms(waiting, offer, read(approval), original) },
            { checkProgramTerms(waiting, read("{}"), read(approval), waiting) },
            { checkProgramTerms(waiting, read(quote.replace("1800", "0")), read(approval), waiting) },
            { checkProgramTerms(waiting, read(quote.replace("400000000", "-1")), read(approval), waiting) },
        )) assertTrue(runCatching { case() }.isFailure)
    }

    @Test
    fun pricingBothChecksOfEveryAgentPrecedesAnyDecision() {
        val blank = read("{}")
        for (bad in listOf(
            approval.replace(":12", ":11"),
            approval.replace(":30", ":11"),
            approval.replace("reader", "writer"),
            approval.replace(card, "{}"),
            approval.replace("A1", "none"),
            approval.replace("A1", "unknown"),
            approval.replace("auto", "replaced"),
            approval.replace(":3}", ":9223372036854775807}"),
            approval.replace(":3}", ":null}"),
        )) assertTrue(runCatching { checkProgramTerms(blank, blank, read(bad), blank) }.isFailure)
        val none = """{"choice":"none"}"""
        checkProgramTerms(blank, blank, read(approval.replace(card, none)), blank)
        val disclosed = """{"choice":"named","model":"external","label":"none","worst_case_nano_usd":3,
            "disclosure_id":"inference:synthetic","disclosure_version":1}"""
        checkProgramTerms(blank, blank, read(approval.replace(card, disclosed)), blank)
        assertTrue(runCatching { ProgramReviewer.read(read(disclosed.replace("version\":1", "version\":0"))) }.isFailure)
    }

    @Test
    fun theOwnerCanInspectAnUnscheduledEntryWithoutAnySpendRead() {
        val page = """{"program":{"id":"$id","name":"Report","kind":"imported","trusted":true,
            "agents_running":1,"agents_total":1,"favorite":false},"actions":["favorite","schedule"],
            "entry":"writer","delivery_reviewer":$card}"""
        val entry = requireNotNull(ProgramDetail.read(id, page).deliveryReviewer)
        assertEquals("auto", entry.key)
        assertEquals(6L, entry.hold)
        assertTrue(!entry.fallback)
        assertTrue(entry.copy(sameFamily = true).fallback)
        assertTrue(!entry.copy(choice = "named", sameFamily = true).fallback)
        assertNull(ProgramDetail.read(id, page.replace("favorite\",\"", "share\",\"")).deliveryReviewer)
        assertNull(ProgramDetail.read(id, page.replace("true", "false")).deliveryReviewer)
        assertNull(ProgramDetail.read(id, page.replace("delivery_reviewer", "other")).deliveryReviewer)
        for (kind in listOf("template", "unknown", "Template")) {
            assertNull(runCatching { ProgramDetail.read(id, page.replace("imported", kind)).deliveryReviewer }.getOrNull())
        }
        for (key in listOf("template", "template_update", "template_drafts")) {
            val forged = """{"$key":{},${page.drop(1)}"""
            assertNull(ProgramDetail.read(id, forged).deliveryReviewer)
        }
        val origin = page.replace(""""kind":"imported"""", """"kind":"imported","template_origin":"personal"""")
        assertNull(ProgramDetail.read(id, origin).deliveryReviewer)
    }
}

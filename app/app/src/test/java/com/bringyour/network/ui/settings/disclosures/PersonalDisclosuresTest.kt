package com.bringyour.network.ui.settings.disclosures

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The registry as a review outside its page reads it; the page's own rules are the sdk's to test. */
class PersonalDisclosuresTest {
    private val first = PersonalDisclosure("harness:one", 2, 4, "en", "person", true, "Before use", "",
        "Signed summary", listOf("Data sent"), listOf("Kept private"), 0, false, true)
    private fun localizedReply() = checkNotNull(javaClass.getResourceAsStream("/sdk/testdata/app/disclosures/localized.json"))
        .bufferedReader().use { it.readText() }

    @Test
    fun onlyTheSupportedReplyVersionAndTheLegacyEnvelopeCanShowSignedText() {
        val reply = localizedReply()
        val expected = personalDisclosures(reply, "de-AT")
        assertEquals(listOf("de", "en"), expected.rows.map { it.locale })
        assertEquals(expected, personalDisclosures(reply.replaceFirst("\"v\": 1,", ""), "de-AT"))
        for (version in listOf("2", "\"1\"", "1, \"v\": 1")) {
            assertThrows(IllegalArgumentException::class.java) {
                personalDisclosures(reply.replaceFirst("\"v\": 1", "\"v\": $version"), "de-AT")
            }
        }
    }

    @Test
    fun aSignedLocaleMustUseThePolicyGrammarEvenWhenTheLanguageMatches() {
        val original = localizedReply()
        for (invalid in listOf("de-!", "de-", "de-a", "de--AT", "DE", "EN")) {
            val modified = original.replaceFirst("\"locale\": \"de\"", "\"locale\": \"$invalid\"")
            assertThrows(IllegalArgumentException::class.java) { personalDisclosures(modified, "de-AT") }
        }
    }

    @Test
    fun anEarlierVersionRemainsRecordedAfterItsGraceExpires() {
        val withinGrace = first.copy(version = 5, acknowledged = 4, covered = true)
        assertEquals(PersonalDisclosure.Coverage.EarlierInGrace, withinGrace.coverage)
        val expired = withinGrace.copy(covered = false)
        assertEquals(4L, expired.acknowledged)
        assertEquals(PersonalDisclosure.Coverage.CurrentRequired, expired.coverage)
        assertTrue(expired.canAcknowledge)
        assertEquals(PersonalDisclosure.Coverage.Current, withinGrace.copy(acknowledged = 5).coverage)
    }

    @Test
    fun theSignedRegistryDistinguishesMissingPolicyUnknownScopeAndPersonalRecords() {
        val item = """{"id":"harness:one","version":2,"revision":4,"locale":"en","scope":"person","asks":true,"asks_text":"Before use","summary":"Signed summary","exposed":[],"private":[],"acknowledged":0,"covered":false,"changed":true}"""
        fun list(rows: String, policy: Int = 7, locale: String = "de-DE") =
            """{"policy_version":$policy,"locale":"$locale","disclosures":[$rows]}"""
        val network = item.replace("harness:one", "compute:two").replace("person", "network")
        val unknown = item.replace("harness:one", "compute:three").replace("person", "")
        val catalogue = personalDisclosures(list("$network,$item,$unknown"), "de-DE")
        assertEquals(listOf("harness:one"), catalogue.rows.map { it.id })
        assertTrue(catalogue.scopeUnavailable)
        val missingScope = personalDisclosures(list(item.replace("\"scope\":\"person\",", "")), "de-DE")
        assertTrue(missingScope.rows.isEmpty())
        assertTrue(missingScope.scopeUnavailable)
        assertEquals("pt-BR", personalDisclosures(list(item.replace("\"en\"", "\"pt-BR\""), locale = "pt-PT"), "pt-PT").rows.single().locale)
        assertTrue(personalDisclosures(list(""), "de-DE").rows.isEmpty())
        for (invalid in listOf(list("", policy = 0), list("$item,$item"), list(item, locale = "ja"),
            list(item.replace("\"en\"", "\"fr\"")), list(item.replace("\"en\"", "\"de--DE\"")),
            list(item.replace("Signed summary", "")))) {
            assertTrue(runCatching { personalDisclosures(invalid, "de-DE") }.isFailure)
        }
        assertTrue(first.copy(asks = false).canAcknowledge)
        assertFalse(first.copy(scope = "network").canAcknowledge)
    }
}

package com.bringyour.network.ui.bot.intent

import java.io.File
import java.nio.file.Files
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPreferencesTest {
    private val vault = "ae37e6b4-e2c9-4dce-b055-53f1818bc4dc"
    private val source = """{
        "text":" first\n", "changed_at":"2026-10-22T20:47:11Z", "max_byte_count":8192, "vault":"$vault",
        "deadline":{"default_minutes":60,"proposal_cap_minutes":240,"notify_first_pass":true},
        "parallel":{"hedge":"on","when_busy":"auto"},
        "future":false
    }"""
    private val prefs = AgentPreferences.read(source)
    private val sent = mutableListOf<List<String>>()
    private val writer = object : PreferenceWriter {
        override fun edit(vault: String, before: String, text: String) {
            sent += listOf(vault, before, text)
        }

        override fun limit(vault: String, beforeJson: String, nextJson: String) {
            sent += listOf(vault, beforeJson, nextJson)
        }

        override fun timing(vault: String, beforeJson: String, nextJson: String) {
            sent += listOf(vault, beforeJson, nextJson)
        }
    }

    @Test
    fun diagnosticsDoNotPrintCurrentOrDraftInstructions() {
        assertFalse(prefs.toString().contains("first"))
        assertFalse(prefs.toString().contains(vault))
        assertFalse(PreferenceChange.Edit("private draft").toString().contains("private draft"))
        val privatePath = "/workspace/private"
        val open = OpenWorkPreferences(null, null, listOf(privatePath))
        assertFalse(open.toString().contains(privatePath))
        assertFalse(SettingsChange.Open(OpenWorkChange.Remove(privatePath)).toString().contains(privatePath))
    }

    @Test
    fun enforcesUtf8BytesAndExactBeforeTextEvenOnClear() {
        val text = prefs.instructions
        assertFalse(text.accepts(" first\n"))
        assertTrue(text.accepts("🌎".repeat(2048)))
        assertFalse(text.accepts("🌎".repeat(2048) + " "))
        assertFalse(text.accepts("\uD800"))
        assertFalse(text.copy(limit = 4).accepts("aa語"))
        assertFalse(text.copy(limit = 10000).accepts("x".repeat(8193)))
        assertFalse(text.copy(vault = "00000000-0000-0000-0000-000000000000").accepts("a"))
        prefs.applyConfirmed(prefs, PreferenceChange.Edit(""), writer)
        assertEquals(listOf(vault, " first\n", ""), sent.single())
    }

    @Test
    fun noSilentFallbackForUnknownDefaultsOrUnverifiedChanges() {
        assertNull(AgentPreferences.read(source.replace("auto", "always")).parallel)
        assertNull(AgentPreferences.read(source.replace("240", "0")).deadlines)
        assertNull(AgentPreferences.read(source.replace("240", "153722868")).deadlines)
        assertNull(AgentPreferences.read(source.replace("true", "null")).deadlines)
        assertNull(AgentPreferences.read(source.replace(""""hedge":""", """"other":3,"hedge":""")).parallel)
        val next = PreferenceChange.Timing(Parallel("off", "queue"))
        for (fresh in listOf(
            source.replace("first", "First"),
            source.replace("on\"", "off\""),
            source.replace("ae37", "af37"),
        )) {
            assertTrue(runCatching { prefs.applyConfirmed(AgentPreferences.read(fresh), next, writer) }.isFailure)
        }
        assertTrue(sent.isEmpty())
    }

    @Test
    fun confirmedEditsKeepPairedSettingsAndExplicitFalse() {
        prefs.applyConfirmed(prefs, PreferenceChange.Timing(Parallel("auto", "new_session")), writer)
        assertEquals(
            listOf(vault, """{"hedge":"on","when_busy":"auto"}""", """{"hedge":"auto","when_busy":"new_session"}"""),
            sent.single(),
        )
        val requested = Deadlines(90, 240, false)
        prefs.applyConfirmed(prefs, PreferenceChange.Limit(requested), writer)
        assertEquals(
            listOf(
                vault,
                """{"default_minutes":60,"proposal_cap_minutes":240,"notify_first_pass":true}""",
                """{"default_minutes":90,"proposal_cap_minutes":240,"notify_first_pass":false}""",
            ),
            sent.last(),
        )
        val (_, before, after) = sent.last()
        assertEquals(prefs.deadlines, Json.decodeFromString(Deadlines.serializer(), before))
        assertEquals(requested, Json.decodeFromString(Deadlines.serializer(), after))
    }

    private val policy = """{"repository":"pkg","target":"main","remote":"origin","destination":"e/p","practice":"merge","standing":true}"""
    private val open = OpenWorkPreferences(
        OpenWorkPreferences.readDigest("""{"weekly":{"day":0,"hour":8,"minute":0}}"""),
        OpenWorkPreferences.readPolicies("[$policy]"),
        OpenWorkPreferences.readFolders("""["/app/work"]"""),
    )
    private val actions = object : OpenWorkWriter {
        override fun weekly(scheduleJson: String) { sent += listOf("weekly", scheduleJson) }
        override fun revoke(policyJson: String) { sent += listOf("revoke", policyJson) }
        override fun add(path: String) { sent += listOf("add", path) }
        override fun remove(path: String) { sent += listOf("remove", path) }
    }

    @Test
    fun digestRequiresAValidLocalTimeAndDisablesOnlyWithExplicitEmptyValue() {
        assertEquals(Digest(null), OpenWorkPreferences.readDigest("{}"))
        assertTrue(runCatching { OpenWorkPreferences.readDigest("""{"weekly":{"day":0,"hour":24,"minute":1}}""") }.isFailure)
        open.applyConfirmed(open, OpenWorkChange.Schedule(null), { false }, actions)
        assertEquals(listOf("weekly", ""), sent.single())
        open.applyConfirmed(open, OpenWorkChange.Schedule(Weekly(6, 23, 59)), { false }, actions)
        assertEquals(listOf("weekly", """{"day":6,"hour":23,"minute":59}"""), sent.last())
    }

    @Test
    fun revokesOnlyTheExactCurrentStandingPolicy() {
        val selected = requireNotNull(open.policies).single()
        val change = OpenWorkChange.Revoke(selected)
        for (other in listOf(selected.copy(target = "other"), selected.copy(standing = false))) {
            val stale = open.copy(policies = listOf(other))
            assertTrue(runCatching { open.applyConfirmed(stale, change, { false }, actions) }.isFailure)
        }
        assertTrue(sent.isEmpty())
        open.applyConfirmed(open, change, { false }, actions)
        assertEquals(listOf("revoke", policy), sent.single())
    }

    @Test
    fun addsOnlyAnExistingDirectoryUnderTheAppWorkspaceAndRemovesOnlyAnObservedEntry() {
        val root = Files.createTempDirectory("agent-workspace").toFile().canonicalFile
        try {
            val work = File(root, "work").also { require(it.mkdir()) }
            val allowed: (String) -> Boolean = { accessibleDirectory(it, listOf(root)) }
            for (bad in listOf(root.path, "/app", "content://example/tree/5", work.path + "/../work", root.path + "/absent")) {
                assertFalse(allowed(bad))
                assertTrue(runCatching { open.applyConfirmed(open, OpenWorkChange.Add(bad), allowed, actions) }.isFailure)
            }
            open.applyConfirmed(open, OpenWorkChange.Add(work.path), allowed, actions)
            assertEquals(listOf("add", work.path), sent.single())
            open.applyConfirmed(open, OpenWorkChange.Remove("/app/work"), allowed, actions)
            assertEquals(listOf("remove", "/app/work"), sent.last())
        } finally {
            root.deleteRecursively()
        }
    }
}

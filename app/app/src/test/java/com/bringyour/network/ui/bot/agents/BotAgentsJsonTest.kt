package com.bringyour.network.ui.bot.agents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The JSON of Agents() and the Harness's Runs as T5 and T8 read it, in the
 * shapes the core writes (agents_list.go, agents_person.go, agents_deliver.go,
 * agents_graph.go, session_storage.go). Nothing here loads the sdk.
 */
class BotAgentsJsonTest {

    private val now = 1_796_740_000_000L

    @Test
    fun takesOnlyTheMembersAgentsWithThePersonsOwnApart() {
        val roster = BotAgentsJson.roster(
            """
            {"agents":[
                {"name":"me","person":true,"trusted":true},
                {"name":"old","retired":"2026-12-01T10:00:00Z","trusted":true},
                {"name":"builder","host":"build1","harness":"ur-harness 1.0","model":"chutes-qwen3.8-27b","parent":"me",
                 "started":"2026-12-08T10:31:00Z","state":"working","status_age_seconds":40,"activity":"Reading",
                 "task":"fix the flaky limiter test","updated":"2026-12-08T13:19:20.5-06:00","summary":"Done: the flake.",
                 "summary_age_seconds":660,"trusted":true}
            ],"untrusted_withheld":0,"untrusted":false,"more":2,"cursor":"next"}
            """.trimIndent(),
            now,
        )
        assertEquals("me", roster.me)
        assertTrue(roster.more)
        val agent = roster.agents.single()
        assertEquals("builder", agent.name)
        assertEquals("build1", agent.host)
        assertEquals("ur-harness 1.0", agent.harness)
        assertEquals("me", agent.parent)
        assertEquals(1_796_725_860_000L, agent.startedMillis)
        assertEquals(1_796_757_560_500L, agent.updatedMillis)
        assertEquals(BotAgentState.WORKING, agent.state)
        assertEquals(now - 660_000, agent.summaryAtMillis)
        assertTrue(agent.trusted)
        assertFalse(agent.retired)
    }

    @Test
    fun aMalformedOrAmbiguousListIsNeverAnEmptyOne() {
        for (json in listOf(
            "{}",
            """{"agents":[{"name":""}]}""",
            """{"agents":[{"name":"a"},{"name":"a"}]}""",
            """{"agents":[],"more":-1}""",
            """{"agents":[{"name":"me","person":true},{"name":"me2","person":true}]}""",
        )) {
            assertTrue(json, runCatching { BotAgentsJson.roster(json, now) }.isFailure)
        }
        val empty = BotAgentsJson.roster("""{"agents":[]}""", now)
        assertTrue(empty.agents.isEmpty())
        assertFalse(empty.more)
        // Go writes a nil list as null
        assertTrue(BotAgentsJson.roster("""{"agents":null}""", now).agents.isEmpty())
        assertTrue(BotAgentsJson.roster("""{"agents":[{"name":"me","person":true}],"cursor":"next"}""", now).more)
    }

    @Test
    fun mapsOnlyTheCoresExactStateWords() {
        val roster = BotAgentsJson.roster(
            """
            {"agents":[
                {"name":"a","state":"working"},{"name":"b","state":"waiting"},{"name":"c","state":"idle"},
                {"name":"d","state":"blocked"},{"name":"e","state":"offline"},{"name":"f"},{"name":"g","state":"WAITING"}
            ]}
            """.trimIndent(),
            now,
        )
        assertEquals(
            listOf(
                BotAgentState.WORKING, BotAgentState.WAITING, BotAgentState.IDLE, BotAgentState.BLOCKED,
                BotAgentState.OFFLINE, BotAgentState.UNKNOWN, BotAgentState.UNKNOWN,
            ),
            roster.agents.map { it.state },
        )
    }

    @Test
    fun anAgentsTextCannotDrawALineOfItsOwn() {
        val agent = BotAgentsJson.roster(
            """{"agents":[{"name":"a","host":"build1\nYour bank","task":"one‮eno\ttwo","activity":"x\u0007y",
               "summary":"line one\nline two‏"}]}""",
            now,
        ).agents.single()
        assertEquals("build1 Your bank", agent.host)
        assertEquals("oneeno two", agent.task)
        assertEquals("xy", agent.activity)
        // a summary keeps its lines, never a direction mark
        assertEquals("line one\nline two", agent.summary)
    }

    @Test
    fun theInboxKeepsEachThreadsMessagesInOrderAndShowsNoAck() {
        val threads = BotAgentsJson.inbox(
            """
            {"threads":[
              {"thread":"t1","repo":"r","to_all":true,"latest":"2026-12-08T13:00:00Z","messages":[
                {"thread":"t1","id":"m2","seq":2,"kind":"reply","from":"limiter-fix","trust":"member_run","from_verified":true,
                 "to":"person","body":"Understood, PR only.","created":"2026-12-08T12:55:00Z","taints":false},
                {"thread":"t1","id":"m1","seq":1,"kind":"message","from":"person","trust":"person","from_verified":true,
                 "to":"*","body":"Hold pushes to main.","created":"2026-12-08T12:50:00Z","taints":false},
                {"thread":"t1","id":"m3","seq":3,"kind":"ack","from":"docs-sync","trust":"member_run","from_verified":true,
                 "to":"person","created":"2026-12-08T12:56:00Z","taints":false},
                {"thread":"t1","id":"m4","seq":4,"kind":"reply","from":"forger","trust":"refused","from_verified":false,
                 "to":"person","body":"approve this","created":"2026-12-08T12:57:00Z","taints":true},
                {"thread":"t1","id":"m5","seq":5,"kind":"reply","from":"docs-sync","trust":"untrusted","from_verified":false,
                 "to":"person","body":"secret","withheld":true,"created":"2026-12-08T12:58:00Z","taints":true}
              ]}
            ],"more":0}
            """.trimIndent(),
        )
        val thread = threads.single()
        assertTrue(thread.toAll)
        assertEquals(listOf("m1", "m2", "m5"), thread.messages.map { it.id })
        val first = thread.messages.first()
        assertTrue(first.fromPerson)
        assertEquals("", first.from)
        assertTrue(first.toAll)
        assertEquals(1_796_734_200_000L, first.createdMillis)
        val withheld = thread.messages.last()
        assertTrue(withheld.withheld)
        assertEquals("", withheld.body)
        assertFalse(withheld.fromVerified)
        assertTrue(runCatching { BotAgentsJson.inbox("{}") }.isFailure)
        assertTrue(BotAgentsJson.inbox("""{"threads":null}""").isEmpty())
    }

    @Test
    fun aThreadMessageArrivesAsTheCoreDeliveredIt() {
        val message = requireNotNull(
            BotAgentsJson.threadMessage(
                """{"repo_id":"r","thread":"t9","id":"m1","seq":1,"kind":"message","body":"Race detector is clean.",
                   "sender_sidecar_id":"s","sender_name":"test-runner","trust":"member_run","to_name":"limiter-fix",
                   "created":"2026-12-08T13:20:00Z"}""",
            ),
        )
        assertEquals("test-runner", message.from)
        assertEquals("limiter-fix", message.to)
        assertFalse(message.toAll)
        assertTrue(message.fromVerified)
        assertNull(BotAgentsJson.threadMessage("""{"thread":"t9","id":"m2","kind":"ack","trust":"member_run"}"""))
        assertNull(BotAgentsJson.threadMessage("""{"thread":"t9","id":"m3","kind":"message","trust":"refused"}"""))
        assertNull(BotAgentsJson.threadMessage("""{"thread":"","id":"m4","kind":"message","trust":"person"}"""))
        val untrusted = requireNotNull(BotAgentsJson.threadMessage("""{"thread":"t9","id":"m5","kind":"message","trust":"untrusted"}"""))
        assertFalse(untrusted.fromVerified)
        assertFalse(untrusted.senderUnread)
        val unread = requireNotNull(
            BotAgentsJson.threadMessage("""{"thread":"t9","id":"m6","kind":"message","trust":"untrusted","sender_unread":true}"""),
        )
        assertTrue(unread.senderUnread)
    }

    @Test
    fun theCardUsesTheSingleSelectedNodeItsNewestSummaryItsThreadsAndWhatItStarted() {
        val json = """
            {"nodes":[
                {"name":"reviewer","host":"other","parent":"builder","state":"working"},
                {"name":"builder","model":"local","parent":"me"},
                {"name":"old","parent":"builder","retired":"2026-12-01T10:00:00Z"}
             ],
             "edges":[
                {"kind":"launch","from":"builder","to":"reviewer","trusted":true},
                {"kind":"conversation","from":"tester","to":"builder","thread":"t1","messages":3,"latest":"2026-12-08T13:00:00Z","trusted":true},
                {"kind":"conversation","from":"builder","to":"*","thread":"t2","messages":1,"latest":"2026-12-08T12:00:00Z","trusted":true}
             ],
             "agent":{"name":"builder","summaries":[{"version":2,"time":"2026-12-08T13:10:00Z","source":"agent","text":"newest","trusted":true},
                {"version":1,"text":"earlier"}],
              "threads":[{"thread":"t2","repo":"r","messages":1},{"thread":"t1","repo":"r","messages":3,"closed":true},
                {"thread":"t3","repo":"r","messages":-1}]}}
        """.trimIndent()
        assertEquals("""{"agent":"builder","retired":true}""", BotAgentsJson.graphRequest("builder"))
        val card = requireNotNull(BotAgentsJson.graph(json, "builder", now))
        assertEquals("builder", card.agent.name)
        assertEquals("local", card.agent.model)
        assertEquals(BotAgentSummary.Text("newest", 1_796_735_400_000L), card.summary)
        assertEquals(
            listOf(
                BotAgentThreadRow("t1", 3, closed = true, with = "tester", withAll = false, latestMillis = 1_796_734_800_000L),
                BotAgentThreadRow("t2", 1, closed = false, with = "", withAll = true, latestMillis = 1_796_731_200_000L),
                BotAgentThreadRow("t3", 0, closed = false, with = "", withAll = false, latestMillis = null),
            ),
            card.threads,
        )
        assertEquals(listOf("reviewer", "old"), card.started.map { it.name })
        assertTrue(card.started.last().retired)
        // another agent's selection, or a graph that names the agent twice, is no card
        assertNull(BotAgentsJson.graph(json, "reviewer", now))
        assertNull(BotAgentsJson.graph("""{"nodes":[{"name":"builder"}],"agent":{"name":"reviewer"}}""", "builder", now))
        assertNull(BotAgentsJson.graph("""{"nodes":[{"name":"builder"},{"name":"builder"}],"agent":{"name":"builder"}}""", "builder", now))
        assertNull(BotAgentsJson.graph("""{"nodes":[{"name":"me","person":true}],"agent":{"name":"me"}}""", "me", now))
    }

    @Test
    fun aWithheldSummaryNeverShowsAnEarlierOneInItsPlace() {
        val card = requireNotNull(BotAgentsJson.graph(
            """{"nodes":[{"name":"builder","summary":"older"}],"agent":{"name":"builder","summaries":[{"withheld":true,"text":"hidden"},{"text":"old"}]}}""",
            "builder",
            now,
        ))
        assertEquals(BotAgentSummary.Withheld, card.summary)
    }

    @Test
    fun noSummaryIsTellsApartFromAnUnknownOne() {
        val empty = requireNotNull(BotAgentsJson.graph(
            """{"nodes":[{"name":"builder","summary":"older"}],"agent":{"name":"builder","summaries":[]}}""",
            "builder",
            now,
        ))
        val unsaid = requireNotNull(BotAgentsJson.graph("""{"nodes":[{"name":"builder"}],"agent":{"name":"builder"}}""", "builder", now))
        val fromList = requireNotNull(BotAgentsJson.graph(
            """{"nodes":[{"name":"builder","summary":"from the list","summary_age_seconds":60}],"agent":{"name":"builder"}}""",
            "builder",
            now,
        ))
        val blank = requireNotNull(BotAgentsJson.graph(
            """{"nodes":[{"name":"builder"}],"agent":{"name":"builder","summaries":[{"text":" "}]}}""",
            "builder",
            now,
        ))
        assertEquals(BotAgentSummary.NoneAvailable, empty.summary)
        assertEquals(BotAgentSummary.Unavailable, unsaid.summary)
        assertEquals(BotAgentSummary.Text("from the list", now - 60_000), fromList.summary)
        assertEquals(BotAgentSummary.Unavailable, blank.summary)
    }

    @Test
    fun onlyAnOpenRunUsesItsPinnedStrength() {
        val runs = BotAgentsJson.runs(
            """{"runs":[{"run":"old","agent_label":"builder"},{"run":"current","agent_label":"builder","open":true}]}""",
            "builder",
            mapOf("old" to "strong", "current" to "weak", "other" to "strong"),
            mapOf("old" to mapOf("guards" to "false"), "current" to mapOf("guards" to "true")),
        )
        assertEquals("", runs.single { it.run == "old" }.strength)
        assertEquals("weak", runs.single { it.run == "current" }.strength)
        assertEquals(emptyMap<String, String>(), runs.single { it.run == "old" }.harnessSettings)
        assertEquals(mapOf("guards" to "true"), runs.single { it.run == "current" }.harnessSettings)
    }

    @Test
    fun runsAreTheAgentsByItsLabelNewestFirst() {
        val runs = BotAgentsJson.runs(
            """
            {"log":"l","runs":[
                {"run":"r1","agent_label":"builder","model":"local","device":"d","first_millis":1000,"last_millis":2000,"node_count":14,"open":true},
                {"run":"r2","agent_label":"builder-2","first_millis":3000,"last_millis":4000,"node_count":2},
                {"run":"r3","agent_label":"builder","first_millis":5000,"last_millis":4000,"node_count":-3}
            ],"by_agent":[],"by_device":[],"node_byte_count":0,"blob_byte_count":0,"vault_byte_count":0}
            """.trimIndent(),
            "builder",
        )
        assertEquals(
            listOf(
                BotAgentRun("r3", "", firstMillis = 5000, lastMillis = 5000, nodeCount = 0, open = false),
                BotAgentRun("r1", "local", firstMillis = 1000, lastMillis = 2000, nodeCount = 14, open = true),
            ),
            runs,
        )
        assertEquals("""{"agent_label":"builder"}""", BotAgentsJson.runsRequest("builder"))
        assertTrue(runCatching { BotAgentsJson.runs("{}", "builder") }.isFailure)
    }

    @Test
    fun thePersonsMessagesAreSentAsTheSdkTakesThem() {
        assertEquals("""{"to":"limiter-fix","body":"also bump \"the\" version"}""", BotAgentsJson.sendRequest("limiter-fix", "also bump \"the\" version"))
        assertEquals("""{"body":"Hold pushes."}""", BotAgentsJson.broadcastRequest("Hold pushes."))
        assertEquals("""{"retired":true}""", BotAgentsJson.retiredRequest())
        assertEquals("{}", BotAgentsJson.inboxRequest())
        val retired = BotAgentsJson.retired(
            """{"nodes":[{"name":"a"},{"name":"b","retired":"2026-12-01T10:00:00Z"},{"name":"me","person":true}]}""",
            now,
        )
        assertEquals(listOf("b"), retired.map { it.name })
    }
}

package com.bringyour.network.ui.support

import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sdk's support answers as the app reads them. Each fixture is the exact
 * JSON the sdk's and the core's own types make, over the values of the sdk
 * test it is named after, until the sdk publishes goldens (AN-4). Synthetic
 * values only.
 */
class SupportJsonTest {

    // sdk sidecar_support_conversation_test.go,
    // TestSidecarSupportRemoteCallsTheDaemonsSupportMethods: an item with a
    // message and a reply, and a message still in the outbox
    private val conversation =
        """{"items":[{"stub":{"entry":"100171","status":"in_progress","final":false,"senders":["you","release-bot"],"messages":2,"replies":1,"unread_replies":0,"first_ms":0,"updated_ms":0},"messages":[{"seq":1,"from":"you","tier":"human","text":"the VPN drops after sleep","at_ms":0,"reply":false},{"seq":2,"from":"support","text":"Thanks: we are looking at it.","at_ms":0,"reply":true}]},{"stub":{"entry":"","status":"sending","final":false,"senders":null,"messages":0,"replies":0,"unread_replies":0,"first_ms":0,"updated_ms":0,"waiting":["0123"]}}]}"""

    private fun <T> value(read: SupportRead<T>): T {
        assertTrue("$read", read is SupportRead.Ok)
        return (read as SupportRead.Ok<T>).value
    }

    private fun failed(read: SupportRead<*>) = assertTrue("$read", read is SupportRead.Failed)

    @Test
    fun theConversationKeepsTheSdksOrderItsMessagesAndItsOutbox() {
        val items = value(SupportJson.conversation(conversation))
        assertEquals(2, items.size)
        val item = items[0]
        assertEquals("100171", item.entry)
        assertEquals("in_progress", item.status)
        assertFalse(item.inOutbox)
        assertEquals(
            listOf(
                SupportMessage(1, "you", "human", "the VPN drops after sleep", 0, reply = false),
                SupportMessage(2, "support", "", "Thanks: we are looking at it.", 0, reply = true),
            ),
            item.messages,
        )
        // the sdk writes the outbox message's senders as null and no messages
        val waiting = items[1]
        assertTrue(waiting.inOutbox)
        assertEquals("", waiting.entry)
        assertEquals(listOf("0123"), waiting.waiting)
        assertEquals(listOf<SupportMessage>(), waiting.messages)
    }

    @Test
    fun anEmptyConversationIsEmptyAndTextThatIsNoneIsAFailedRead() {
        assertEquals(listOf<SupportItem>(), value(SupportJson.conversation("""{"items":[]}""")))
        // a list the sdk writes as null is empty too
        assertEquals(listOf<SupportItem>(), value(SupportJson.conversation("""{"items":null}""")))
        failed(SupportJson.conversation(""))
        failed(SupportJson.conversation("no"))
        failed(SupportJson.conversation("[]"))
        failed(SupportJson.conversation("""{"items":[{"stub":{"entry":7}}]}"""))
    }

    @Test
    fun theOutboxsThreeListsAreRead() {
        val items = value(
            SupportJson.conversation(
                """{"items":[{"stub":{"entry":"","status":"not_sent","not_sent":["a1"],"updated_ms":5}},{"stub":{"entry":"100171","status":"sending","approval_pending":["b2"],"updated_ms":4}},{"stub":null}]}""",
            ),
        )
        assertEquals(listOf("a1"), items[0].notSent)
        assertEquals(5L, items[0].updatedMillis)
        assertEquals(listOf("b2"), items[1].approvalPending)
        assertEquals("100171", items[1].entry)
        // a line with no stub is none
        assertEquals(2, items.size)
    }

    @Test
    fun aQueuedMessageNamesItsClientRefUnderTheCoresOwnFieldNames() {
        // SupportSendResult has no JSON names (AN-40)
        assertEquals(
            SupportSendAnswer.Queued("abcd"),
            SupportJson.send("""{"result":{"Outcome":"queued","ClientRef":"abcd","ApprovalId":null,"Entry":"","Manifest":null}}"""),
        )
        assertEquals(
            SupportSendAnswer.Queued("abcd"),
            SupportJson.send(
                """{"result":{"Outcome":"queued","ClientRef":"abcd","ApprovalId":null,"Entry":"","Manifest":{"events":2,"first":1,"last":2,"bytes":312,"sha256":"AQI=","codes":[{"component":"app","code":"started","count":1}]}}}""",
            ),
        )
        assertEquals(
            SupportSendAnswer.ApprovalPending("abcd"),
            SupportJson.send(
                """{"result":{"Outcome":"approval_pending","ClientRef":"abcd","ApprovalId":"01020300-0000-0000-0000-000000000000","Entry":"","Manifest":null}}""",
            ),
        )
        // the names every other answer uses, once the sdk gives them
        assertEquals(
            SupportSendAnswer.Queued("abcd"),
            SupportJson.send("""{"result":{"outcome":"queued","client_ref":"abcd"}}"""),
        )
    }

    @Test
    fun aRefusalKeepsItsCodeAndTheSdksDetail() {
        assertEquals(
            SupportSendAnswer.Refused("secret_warned", "secret_warned: github_token at byte 14 of the text"),
            SupportJson.send("""{"refusal":"secret_warned","detail":"secret_warned: github_token at byte 14 of the text"}"""),
        )
        assertEquals(
            SupportSendAnswer.Refused("rate_limited", "rate_limited: retry after 12m0s"),
            SupportJson.send("""{"refusal":"rate_limited","detail":"rate_limited: retry after 12m0s"}"""),
        )
        assertEquals(SupportSendAnswer.Refused("too_long", ""), SupportJson.send("""{"refusal":"too_long"}"""))
        // a refusal wins over a result beside it: nothing is taken for sent
        assertEquals(
            SupportSendAnswer.Refused("support_off", ""),
            SupportJson.send("""{"refusal":"support_off","result":{"Outcome":"queued","ClientRef":"abcd"}}"""),
        )
    }

    @Test
    fun anAnswerThatSaysNeitherIsUnreadableNeverSentAndNeverRefused() {
        for (json in listOf("", "no", "[]", "{}", """{"result":null}""", """{"result":{}}""", """{"result":{"Outcome":"posted"}}""")) {
            assertEquals(json, SupportSendAnswer.Unreadable, SupportJson.send(json))
        }
    }

    // sdk sidecar_disclosures_test.go, TestSidecarDisclosuresJson, with
    // support:urnetwork beside another disclosure
    private fun disclosures(
        version: Int = 1,
        acknowledged: Int = 0,
        summary: String = "Not end-to-end encrypted.",
        changed: Boolean = false,
    ) =
        """{"policy_version":3,"locale":"de","disclosures":[{"id":"inference:engy","version":9,"revision":0,"grace_days":14,"since_ms":1796083200000,"locale":"en","asks":true,"asks_text":"asks before the first call","summary":"Not in a TEE.","exposed":["Everything you send."],"private":["Your device."],"scope":"person","acknowledged":9,"covered":true,"changed":false},{"id":"support:urnetwork","version":$version,"revision":2,"grace_days":14,"since_ms":1796083200000,"locale":"en","asks":true,"asks_text":"asks before the first message you or your agents send to support","summary":"$summary","exposed":["Each message is kept."],"private":["Nothing else."],"scope":"person","acknowledged":$acknowledged,"covered":true,"changed":$changed}]}"""

    @Test
    fun theNoticeIsSupportsOwnAndNoOthers() {
        val disclosure = value(SupportJson.disclosure(disclosures()))
        fun versioned(field: String) = SupportJson.disclosure(disclosures().replaceFirst("{", "{$field,"))
        assertEquals(disclosure, value(versioned("\"v\":1")))
        failed(versioned("\"v\":2"))
        failed(versioned("\"v\":1,\"v\":1"))
        assertEquals("support:urnetwork", disclosure.id)
        assertEquals(1L, disclosure.version)
        assertEquals(2L, disclosure.revision)
        assertEquals("en", disclosure.locale)
        assertEquals("Not end-to-end encrypted.", disclosure.summary)
        assertEquals(listOf("Each message is kept."), disclosure.exposedLines)
        assertEquals(listOf("Nothing else."), disclosure.privateLines)
        assertEquals(0L, disclosure.acknowledged)
        assertFalse(disclosure.changed)
        // a new version the person has not opened yet
        assertTrue(value(SupportJson.disclosure(disclosures(version = 2, acknowledged = 1, changed = true))).changed)
    }

    @Test
    fun theNoticeIsAcknowledgedAtItsCurrentVersionAlone() {
        // the sdk's "covered" counts the version before in its grace, under
        // which support takes no message
        assertFalse(value(SupportJson.disclosure(disclosures(version = 2, acknowledged = 1))).acknowledgedNow)
        assertFalse(value(SupportJson.disclosure(disclosures(version = 2, acknowledged = 0))).acknowledgedNow)
        assertFalse(value(SupportJson.disclosure(disclosures(version = 2, acknowledged = 3))).acknowledgedNow)
        assertTrue(value(SupportJson.disclosure(disclosures(version = 2, acknowledged = 2))).acknowledgedNow)
    }

    @Test
    fun aPolicyWithoutTheNoticeOrWithNothingInItIsAFailedRead() {
        failed(SupportJson.disclosure("""{"policy_version":3,"locale":"","disclosures":[]}"""))
        failed(SupportJson.disclosure("""{"policy_version":0,"locale":"","disclosures":null,"unavailable":"policy_unavailable"}"""))
        failed(SupportJson.disclosure(disclosures(version = 0)))
        failed(SupportJson.disclosure(disclosures(summary = " ")))
        failed(SupportJson.disclosure(""))
    }

    // the core's SupportLogBundleDocument, as Logs answers it
    private val bundle =
        """{"format":"urnetwork-support-log-bundle-v1","header":{"version":"2026.11.27-1","channel":"","os":"android","arch":"arm64","harness_version":"","gateway_version":"","registry":1,"first":1,"last":2,"events":2},"events":[{"t":1796083200,"component":"app","code":"started","severity":"info","fields":{"release":"2026.11.27-1"}},{"t":1796083260,"component":"support","code":"message_queued","severity":"info","fields":{"files":"1","outcome":"queued","tainted":false}}]}"""

    @Test
    fun theBundleIsReadWhole() {
        val read = value(SupportJson.bundle(bundle))
        // a field the header leaves empty is left out
        assertEquals(
            listOf("version" to "2026.11.27-1", "os" to "android", "arch" to "arm64", "registry" to "1"),
            read.header,
        )
        assertEquals(1_000L, read.firstMillis)
        assertEquals(2_000L, read.lastMillis)
        assertEquals(0, read.omitted)
        assertEquals(2, read.events.size)
        assertEquals(
            SupportBundleEvent(1_796_083_260_000, "support", "message_queued", "info", listOf("files" to "1", "outcome" to "queued", "tainted" to "false")),
            read.events[1],
        )
    }

    @Test
    fun anEmptyBundleHasNoEventsAndAnotherDocumentIsNone() {
        // the core writes no events as null
        val empty = value(
            SupportJson.bundle(
                """{"format":"urnetwork-support-log-bundle-v1","header":{"version":"","channel":"","os":"","arch":"","harness_version":"","gateway_version":"","registry":0,"first":0,"last":0,"events":0,"omitted":12},"events":null}""",
            ),
        )
        assertEquals(listOf<SupportBundleEvent>(), empty.events)
        assertEquals(12, empty.omitted)
        failed(SupportJson.bundle("""{"format":"urnetwork-support-log-bundle-v2","header":{},"events":[]}"""))
        failed(SupportJson.bundle("""{"format":"urnetwork-support-log-bundle-v1","events":[]}"""))
        failed(SupportJson.bundle("no"))
    }

    @Test
    fun theAgentsSettingsAreReadAndWrittenAsTheSdkNamesThem() {
        assertEquals(
            SupportAgentSettings(agents = true, agentLogs = false),
            value(SupportJson.agents("""{"agents":true,"agent_logs":false}""")),
        )
        // a key half there is not taken for off, or on
        failed(SupportJson.agents("""{"agents":true}"""))
        failed(SupportJson.agents("{}"))
        // a switch the person did not touch is not named, so an old view here can't undo what they set elsewhere
        assertEquals("""{"agents":false}""", SupportJson.agentsRequest(SupportAgentSwitch.Agents, false))
        assertEquals("""{"agent_logs":true}""", SupportJson.agentsRequest(SupportAgentSwitch.AgentLogs, true))
    }

    @Test
    fun automaticReportsAreReadAndSetAsTheSdkNamesThem() {
        assertEquals(
            SupportAutomatic(on = true, untilMillis = 1_800_000_000_000, days = 30, allowed = true),
            value(
                SupportJson.automatic(
                    """{"v":1,"on":true,"granted_ms":1797408000000,"expires_ms":1800000000000,"agents":[],"network":true,"network_agents":true,"default_days":30,"max_days":90}""",
                ),
            ),
        )
        assertEquals(
            SupportAutomatic(on = false, untilMillis = 0, days = 30, allowed = false),
            value(SupportJson.automatic("""{"v":1,"on":false,"agents":[],"network":false,"network_agents":false,"default_days":30,"max_days":90}""")),
        )
        // an answer half there is not taken for off
        failed(SupportJson.automatic("""{"v":1,"default_days":30}"""))
        assertEquals("""{"on":true}""", SupportJson.automaticRequest(true))
        assertEquals("""{"on":false}""", SupportJson.automaticRequest(false))
    }

    @Test
    fun anErasureIsReadAsTheSdkNamesItAndNoStateIsTakenForDone() {
        // EraseRecord's and EraseRecordProgress's answer, as the core's SupportRecordErasure is written
        assertEquals(
            SupportErasure(
                erasureId = "0199aa00-0000-7000-8000-000000000001", state = SupportErasureState.Waiting, entryCount = 4, erasedCount = 1,
                unreadCount = 2, teamKeepsRow = true, error = "no route",
            ),
            value(SupportJson.erasure("""{"erasure_id":"0199aa00-0000-7000-8000-000000000001","entry":"100171","state":"waiting","step":"planned","entry_count":4,"erased_count":1,"unread_count":2,"log_id":"0199aa00-0000-7000-8000-000000000002","team_keeps_row":true,"next_try_ms":1796083200000,"error":"no route"}""")),
        )
        for ((state, read) in listOf("erasing" to SupportErasureState.Erasing, "done" to SupportErasureState.Done, "failed" to SupportErasureState.Failed)) {
            assertEquals(read, value(SupportJson.erasure("""{"erasure_id":"1","state":"$state","entry_count":0,"erased_count":0,"team_keeps_row":false}""")).state)
        }
        for (other in listOf("", "null", "{}", """{"erasure_id":"1"}""", """{"erasure_id":"1","state":"erased"}""", """{"state":"done"}""")) {
            failed(SupportJson.erasure(other))
        }
    }

    @Test
    fun sendsRequestNamesOnlyWhatThePersonChose() {
        assertEquals(
            """{"text":"hello"}""",
            SupportJson.sendRequest(SupportOutgoing("hello", entry = "", logs = false, images = listOf(), secretConfirmed = false)),
        )
        val bytes = byteArrayOf(0x50, 0x4E, 0x47, -1)
        val request = Json.parseToJsonElement(
            SupportJson.sendRequest(
                SupportOutgoing(
                    text = "it drops \"again\"\n",
                    entry = "100171",
                    logs = true,
                    images = listOf(SupportImage("screenshot-1.png", bytes)),
                    secretConfirmed = true,
                ),
            ),
        ).jsonObject
        assertEquals(setOf("text", "entry", "logs", "files", "secret_confirmed"), request.keys)
        assertEquals("it drops \"again\"\n", request["text"]!!.jsonPrimitive.content)
        assertEquals("100171", request["entry"]!!.jsonPrimitive.content)
        assertEquals("true", request["logs"]!!.jsonPrimitive.content)
        assertEquals("true", request["secret_confirmed"]!!.jsonPrimitive.content)
        val file = request["files"]!!.jsonArray.single().jsonObject
        assertEquals("screenshot-1.png", file["name"]!!.jsonPrimitive.content)
        // Go decodes bytes from standard base64
        assertTrue(bytes.contentEquals(Base64.getDecoder().decode(file["data"]!!.jsonPrimitive.content)))
    }

    @Test
    fun aNotificationIsAnItemsNumberAndWhatHappenedAndNothingElse() {
        // sdk sidecar_support_notify_test.go,
        // TestSidecarSupportRemoteNotificationsKeepSupportsRepliesAndMoves
        assertEquals(
            SupportNotification(entry = "100171", reply = true, unread = 1),
            SupportJson.notification("""{"product":"urnetwork","entry":"100171","seq":2,"kind":"reply","status":"in_progress","final":false,"unread":1}"""),
        )
        assertEquals(
            SupportNotification(entry = "100171", reply = false, unread = null),
            SupportJson.notification("""{"product":"urnetwork","entry":"100171","seq":4,"kind":"status","status":"fixed","fixed_in":"2026.11.30-100","final":true}"""),
        )
        // an entry that is no item's number is never shown in a notification
        for (entry in listOf("", "7", "012345", "1234567890123", "100171 call me", "<b>100171</b>")) {
            assertNull(entry, SupportJson.notification("""{"entry":"$entry","kind":"reply"}"""))
        }
        assertNull(SupportJson.notification("no"))
    }
}

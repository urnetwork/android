package com.bringyour.network.ui.account.plans

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalPlanJsonTest {
    private val terms = """{"v":1,"disclosures":[
        {"id":"plan:chatgpt","version":1,"locale":"en","summary":"Plan one","exposed":["All turns"]},
        {"id":"plan:grok","version":3,"revision":1,"locale":"en","summary":"Plan two","private":["Login"]}
    ]}"""
    private val device = "00000000-0000-4000-8000-000000000001"
    private val login = """{"id":"chatgpt","account":"Personal","state":"limited",
        "reports":[{"device_id":"$device","harnesses":["claude"]}],
        "limit":{"plan":"chatgpt","reset_at_ms":12345}}"""

    @Test
    fun onlyPersonalLoginsAppearAndEveryReportedSwitchIsReadOnly() {
        val managed = """{"id":"google","state":"active","account":"Machine"}"""
        val rows = personalPlans("[$login,$managed,$managed]", terms, "xAI notice") {
            if (it == device) "My desktop" else null
        }.plans
        val chat = rows.single { it.provider == PlanProvider.CHATGPT }
        assertEquals(PlanStatus.Limited(12345), chat.status)
        assertEquals("Personal", chat.account)
        assertEquals(listOf("All turns"), chat.disclosure.exposed)
        assertEquals(
            listOf(PlanGatewaySwitch("My desktop", "Codex", false), PlanGatewaySwitch("My desktop", "Claude Code", true)),
            chat.gateway,
        )
        assertTrue(planGatewayWarns(chat))
        val grok = rows.single { it.provider == PlanProvider.GROK }
        assertEquals(PlanStatus.NotConnected, grok.status)
        assertEquals("xAI notice", grok.grokNotice)
        assertEquals(listOf("Login"), grok.disclosure.privateLines)
        assertEquals(2, rows.size)
    }

    @Test
    fun missingCopyAndUnavailableAliasDoNotExposeADirectoryOrEnableManagement() {
        val copy = login.replace("{\"id\"", "{\"waiting\":\"Waiting for another of your devices\",\"id\"")
        val chat = personalPlans("[$copy]", terms, "xAI notice") { null }.plans.first()
        assertEquals(PlanStatus.WaitingForCopy, chat.status)
        assertTrue(chat.gateway.all { it.device.isEmpty() })
        assertFalse(planShowsGateway(chat))
        assertEquals(listOf(PlanAct.CONNECT), planActs(chat))
    }

    @Test
    fun aMissingReturnHostHoldsBothLoginsWithoutBlockingAConfirmedSignOut() {
        val plans = personalPlans("[$login]", terms, "Notice") { null }.plans
            .map { it.copy(signInAvailable = false) }
        val connected = plans.single { it.provider == PlanProvider.CHATGPT }
        assertEquals(listOf(PlanAct.REPLACE, PlanAct.DISCONNECT), planButtons(connected))
        assertEquals(listOf(PlanAct.DISCONNECT), planActs(connected))
        val empty = plans.single { it.provider == PlanProvider.GROK }
        assertEquals(listOf(PlanAct.CONNECT), planButtons(empty))
        assertTrue(planActs(empty).isEmpty())
    }

    @Test
    fun rejectIncompleteOrMismatchedLoginProof() {
        for (bad in listOf(
            "$login,$login",
            login.replace("limited", "unknown"),
            login.replace("12345", "-1"),
            login.replace("\"plan\":\"chatgpt\"", "\"plan\":\"grok\""),
            login.replace("claude", "unknown"),
            login.replace(device, "unverified"),
        )) {
            assertTrue(runCatching { personalPlans("[$bad]", terms, "Notice") { null } }.isFailure)
        }
        assertTrue(runCatching { personalPlans("[]", "{}", "Notice") { null } }.isFailure)
        assertTrue(runCatching { personalPlans("[]", terms, "") { null } }.isFailure)
    }
}

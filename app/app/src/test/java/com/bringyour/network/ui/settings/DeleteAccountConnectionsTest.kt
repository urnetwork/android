package com.bringyour.network.ui.settings

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeleteAccountConnectionsTest {
    private val google = DeletionSignIn("g", "google", "dana@oauth.example", null)
    private val outlook = DeletionSignIn("m", "outlook", "dana@office.example", "https://login.example/consent/manage")
    private val plan = DeletionSignIn("p", "ChatGPT", "dana@plan.example", null)

    private fun connection(signIn: DeletionSignIn) =
        """{"repo_id":"${signIn.repoId}","label":"${signIn.name}","service":"x","account":"${signIn.account}","links":[],"tokens":[]""" +
            (signIn.page?.let { ""","pages":[{"accounts":"any","url":"$it"}]""" } ?: "") + "}"

    private fun planOf(vararg signIns: DeletionSignIn) =
        """{"connections":[${signIns.joinToString(",") { connection(it) }}],"links":[]}"""

    /** The sdk as one device answers it: each read and each leave in turn. */
    private class Device(
        val plans: MutableList<() -> String?>,
        val answers: MutableList<() -> String> = mutableListOf(),
    ) {
        val shown = mutableListOf<DeleteAccountConnections>()
        val left = mutableListOf<Pair<String, Boolean>>()
        val connections = AccountDeletionConnections(
            readPlan = { plans.removeAt(0)() },
            leave = { plan, anyway ->
                left += plan to anyway
                answers.removeAt(0)()
            },
            publish = { shown += it },
        )
    }

    private val ended = """{"connections":[],"links":[]}"""
    private val notRevoked = """{"refusal":{"code":"not_revoked"},"left":{"connections":[],"links":[]}}"""

    @Test
    fun aPlanListsConnectionsThenPlanLoginsWithThePagesThePersonVisits() {
        val json = """{"plans":[{"plan_id":"chatgpt","repo_id":"p","account":"dana@plan.example","how":"revoked"}],""" +
            """"connections":[${connection(google)},${connection(outlook)}],"links":[]}"""
        assertEquals(listOf(google, outlook, plan), decodeDeletionSignIns(json))
        val unsafe = planOf(outlook.copy(page = "javascript:alert(1)"))
        assertNull(decodeDeletionSignIns(unsafe)!!.single().page)
        for (text in listOf("", "null", "[]", "{}", """{"connections":null}""", """{"connections":[{"label":"google"}]}""")) {
            assertNull(text, decodeDeletionSignIns(text))
        }
    }

    @Test
    fun theDeletionEndsExactlyWhatWasShownFirst() = runBlocking {
        val device = Device(mutableListOf({ planOf(google, outlook) }), mutableListOf({ ended }))
        assertFalse("ended before it was read", device.connections.end(anyway = false))
        device.connections.check()
        assertEquals(
            listOf(DeleteAccountConnections.Checking, DeleteAccountConnections.Listed(listOf(google, outlook))),
            device.shown,
        )
        assertTrue(device.left.isEmpty())
        assertTrue(device.connections.end(anyway = false))
        assertEquals(listOf(planOf(google, outlook) to false), device.left)
        assertEquals(DeleteAccountConnections.None, device.shown.last())
    }

    @Test
    fun aSignInItsCompanyDidNotEndHoldsTheDeletion() = runBlocking {
        val device = Device(
            mutableListOf({ planOf(google, outlook) }, { planOf(google) }, { planOf(google) }),
            mutableListOf({ notRevoked }, { notRevoked }, { ended }),
        )
        device.connections.check()
        assertFalse(device.connections.end(anyway = false))
        assertEquals(DeleteAccountConnections.NotEnded(listOf(google)), device.shown.last())
        assertFalse(device.connections.end(anyway = false))
        // the person goes on without it
        assertTrue(device.connections.end(anyway = true))
        assertEquals(listOf(planOf(google, outlook) to false, planOf(google) to false, planOf(google) to true), device.left)
    }

    @Test
    fun aSignInMadeSinceIsShownBeforeItEnds() = runBlocking {
        val device = Device(
            mutableListOf({ planOf(google) }, { planOf(google, outlook) }),
            mutableListOf({ throw IOException("connections: refused: changed") }, { ended }),
        )
        device.connections.check()
        assertFalse(device.connections.end(anyway = false))
        assertEquals(DeleteAccountConnections.Listed(listOf(google, outlook)), device.shown.last())
        assertTrue(device.connections.end(anyway = false))
        assertEquals(planOf(google, outlook) to false, device.left.last())
    }

    @Test
    fun anAnswerNobodyCanReadCountsAsNotEnded() = runBlocking {
        for (answer in listOf("", "{}", "null", "[]", """{"connections":null}""")) {
            val device = Device(mutableListOf({ planOf(google) }, { throw IOException("offline") }), mutableListOf({ answer }))
            device.connections.check()
            assertFalse(answer, device.connections.end(anyway = false))
            assertEquals(DeleteAccountConnections.NotEnded(listOf(google)), device.shown.last())
        }
    }

    @Test
    fun aFailedCheckSaysSoAndReadsAgain() = runBlocking {
        val device = Device(
            mutableListOf({ throw IOException("offline") }, { planOf(google) }),
            mutableListOf({ ended }),
        )
        device.connections.check()
        assertEquals(DeleteAccountConnections.CheckFailed, device.shown.last())
        assertFalse("ended what was never shown", device.connections.end(anyway = false))
        assertTrue(device.left.isEmpty())
        assertEquals(DeleteAccountConnections.Listed(listOf(google)), device.shown.last())
        assertTrue(device.connections.end(anyway = false))

        val blind = Device(mutableListOf({ "not a plan" }))
        blind.connections.check()
        assertEquals(DeleteAccountConnections.CheckFailed, blind.shown.last())
        assertTrue("the person may go on without the list", blind.connections.end(anyway = true))
        assertTrue(blind.left.isEmpty())
    }

    @Test
    fun aDeviceWithNothingConnectedAsksNothing() = runBlocking {
        for (plan in listOf<() -> String?>({ null }, { planOf() })) {
            val device = Device(mutableListOf(plan))
            device.connections.check()
            assertEquals(DeleteAccountConnections.None, device.shown.last())
            assertTrue(device.connections.end(anyway = false))
            assertTrue(device.left.isEmpty())
        }
    }
}

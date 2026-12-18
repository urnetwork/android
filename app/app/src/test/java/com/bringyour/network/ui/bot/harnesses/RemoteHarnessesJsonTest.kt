package com.bringyour.network.ui.bot.harnesses

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The sdk's ListForMember answers, from its own tests'
 * (sdk/sidecar_remote_harnesses_member_test.go's testRemoteHarnessesEmptyList
 * and testRemoteHarnessesRefused; a row as the root's
 * TestRemoteHarnessesForMemberViewsTheRoster marshals it), and every answer
 * the screen can't place failing the whole read.
 */
class RemoteHarnessesJsonTest {
    @Test
    fun theSdksEmptyListLoadsWithEnclavesStillComing() {
        val read = decodeRemoteHarnesses("""{"harnesses":[],"not_built":["enclaves","probe","reach","agents"]}""")
        assertEquals(RemoteHarnessesRead.Loaded(emptyList(), enclavesListed = false), read)
    }

    @Test
    fun theSdksRefusalIsRefused() {
        assertEquals(RemoteHarnessesRead.Refused, decodeRemoteHarnesses("""{"refusal":{"code":"refused"}}"""))
    }

    @Test
    fun aDeviceRowKeepsItsIdAndOneLineOfItsName() {
        val read = decodeRemoteHarnesses(
            """{"harnesses":[""" +
                """{"id":"device:$DESKTOP","name":"","kind":"device","state":"unknown","reach":"unknown"},""" +
                """{"id":"device:$LAPTOP","name":"sam‮-lap\ntop ","kind":"device","state":"not answering","reach":"unknown"}""" +
                """],"not_built":["probe","reach","agents"],"extra":true}""",
        )
        assertEquals(
            RemoteHarnessesRead.Loaded(
                listOf(
                    RemoteHarnessRow("device:$DESKTOP", "", RemoteHarnessKind.DEVICE, RemoteHarnessState.UNKNOWN),
                    RemoteHarnessRow("device:$LAPTOP", "sam-lap top", RemoteHarnessKind.DEVICE, RemoteHarnessState.NOT_ANSWERING),
                ),
                enclavesListed = true,
            ),
            read,
        )
    }

    @Test
    fun anAnswerTheScreenCantPlaceFailsTheWholeRead() {
        val row = """{"id":"device:$DESKTOP","name":"desk","kind":"device","state":"unknown","reach":"unknown"}"""
        for (answer in listOf(
            "",
            "[]",
            "null",
            """{"refusal":{"code":"busy"}}""",
            """{"harnesses":[$row]}""",
            """{"harnesses":[$row],"not_built":"enclaves"}""",
            """{"harnesses":[$row,$row],"not_built":[]}""",
            """{"harnesses":[${row.replace("\"kind\":\"device\"", "\"kind\":\"phone\"")}],"not_built":[]}""",
            """{"harnesses":[${row.replace("\"state\":\"unknown\"", "\"state\":\"busy\"")}],"not_built":[]}""",
            // allowed still needs the observed state
            """{"harnesses":[${row.replace("\"reach\":\"unknown\"", "\"reach\":\"allowed\"")}],"not_built":[]}""",
            """{"harnesses":[${row.replace("device:$DESKTOP", "enclave:$DESKTOP")}],"not_built":[]}""",
            """{"harnesses":[${row.replace("device:$DESKTOP", "device:")}],"not_built":[]}""",
            """{"harnesses":[${row.replace("device:$DESKTOP", "device:a b")}],"not_built":[]}""",
            """{"harnesses":[${row.replace(",\"reach\":\"unknown\"", "")}],"not_built":[]}""",
            """{"harnesses":["device:$DESKTOP"],"not_built":[]}""",
            """{"harnesses":[$row],"not_built":[1]}""",
        )) {
            assertEquals(answer, RemoteHarnessesRead.Failed, decodeRemoteHarnesses(answer))
        }
    }

    @Test
    fun verifiedObservationShowsOnlyCurrentEligibleAgents() {
        val card = """{"id":"$LAPTOP","name":"review","model":"local","run":"$DESKTOP","status":"working"}"""
        val row = """{"id":"device:$DESKTOP","name":"desk","kind":"device","state":"reachable","reach":"allowed","agents":[$card]}"""
        val other = """{"id":"enclave:desk","name":"desk","kind":"enclave","state":"running","reach":"allowed"}"""
        fun decode(rows: String) = decodeRemoteHarnesses("""{"harnesses":[$rows],"not_built":[]}""")
        val result = decode("$row,$other") as RemoteHarnessesRead.Loaded
        assertEquals(RemoteAgentRow("review", "local", RemoteAgentStatus.WORKING), result.rows.first().agents.single())
        assertEquals(RemoteHarnessState.RUNNING, result.rows.last().state)
        for (invalid in listOf(
            row.replace("allowed", "denied"),
            row.replace("reachable", "not answering"),
            row.replace("working", "invalid"),
            row.replace(card, "$card,$card"),
            row.replace(LAPTOP, "bad"),
            row.replace("reachable", "running"),
        )) assertEquals(RemoteHarnessesRead.Failed, decode(invalid))
    }

    private companion object {
        const val DESKTOP = "0190d6b2-0d6f-7000-8000-000000000001"
        const val LAPTOP = "0190d6b2-0d6f-7000-8000-000000000002"
    }
}

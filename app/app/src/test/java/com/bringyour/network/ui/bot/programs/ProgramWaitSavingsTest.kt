package com.bringyour.network.ui.bot.programs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The shared list row and signed schedule carry no private charge. */
class ProgramWaitSavingsTest {
    private val id = "00000000-0000-4000-8000-000000000101"
    private val schedule = "00000000-0000-4000-8000-000000000102"
    private val device = "00000000-0000-4000-8000-000000000103"
    private val fields = """"program_id":"$id","schedule_id":"$schedule","runner":"$device",
        "zone":"UTC","trigger":"daily 13:42","state":"active","paused":false"""
    private val card = """{"program":{"id":"$id","name":"Report","kind":"imported","trusted":true,
        "agents_running":1,"agents_total":1,"favorite":false,"spend_today_nano_usd":1,"schedule":{$fields}},
        "actions":["favorite","schedule"],"schedule":{$fields,"saved_by_waiting_nano_usd":4100000000}}"""

    @Test
    fun showsOnlyAnActiveMatchingOwnedSchedule() {
        assertEquals(4_100_000_000L, ProgramDetail.read(id, card).monthSavingNanoUsd)
        for (bad in listOf(
            card.replace(""""favorite","schedule"""", """"schedule""""),
            card.replace(""""favorite","schedule"""", """"favorite""""),
            card.replace(""""trusted":true""", """"trusted":false"""),
            card.replace(""""paused":false""", """"paused":true"""),
            card.replace("active", "off"),
            card.replaceFirst(schedule, device),
            card.replaceFirst(device, schedule),
            card.replace(""""program_id":"$id"""", """"program_id":"$device""""),
            card.replace(""""spend_today_nano_usd":1,""", ""),
            card.replace(""","saved_by_waiting_nano_usd":4100000000""", ""),
        )) assertNull(ProgramDetail.read(id, bad).monthSavingNanoUsd)
    }

    @Test
    fun omitsUnsupportedAmounts() {
        for (value in listOf("0", "-1", "1.0", "1e8", "null", "false", "\"1\"", "9223372036854775808")) {
            assertNull(ProgramDetail.read(id, card.replace("4100000000", value)).monthSavingNanoUsd)
        }
    }
}

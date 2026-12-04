package com.bringyour.network.ui.burner.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarLinksJsonTest {
    @Test
    fun sdkLinksNoSecretKeepsTheOrderAndTheVerifiedReadWriteAndDefaultFlags() {
        // The two view records in sdk/sidecar_calendar_test.go TestSidecarCalendarLinksNoSecret.
        val rows = (decodeCalendarLinks("[$holidays,$personal]") as CalendarLinksRead.Loaded).rows
        assertEquals(listOf("holidays", "personal"), rows.map { it.label })
        assertEquals(listOf(holidayId, personalId), rows.map { it.repoId })
        assertEquals("ics.calendar.example", rows[0].host)
        assertEquals("caldav.calendar.example", rows[1].host)
        assertFalse(rows[0].writable)
        assertFalse(rows[0].isDefault)
        assertTrue(rows[1].writable)
        assertTrue(rows[1].isDefault)
        assertNull(rows[0].calendar)
        assertNull(rows[1].calendar)
    }

    @Test
    fun onlyPublishedDisplayMetadataEntersTheRow() {
        val unsafe = personal.replace("caldav.calendar.example", "https://calendar.example/private.ics?value=fixture")
            .replace("\"Personal\"", "\"My schedule\"")
            .replace("\"egress\":\"auto\"", "\"egress\":\"auto\",\"pin\":\"fixture\",\"username\":\"fixture\",\"secret\":\"fixture\"")
        val row = (decodeCalendarLinks("[$unsafe]") as CalendarLinksRead.Loaded).rows.single()
        assertEquals("My schedule", row.calendar)
        assertNull(row.host)
        assertFalse(row.toString().contains("fixture"))
    }

    @Test
    fun onlyAnArrayOfValidRowsOrAValidEmptyArrayIsASuccess() {
        assertEquals(CalendarLinksRead.Loaded(emptyList()), decodeCalendarLinks("[]"))
        assertEquals(CalendarLinksRead.Refused, decodeCalendarLinks("""{"refusal":{"code":"refused"}}"""))
        val absentHost = personal.replace("\"host\":\"caldav.calendar.example\",", "")
        val withoutHost = (decodeCalendarLinks("[$absentHost]") as CalendarLinksRead.Loaded).rows.single()
        assertNull(withoutHost.host)

        val invalid = listOf(
            "",
            "null",
            "{}",
            """{"refusal":{"code":"unbuilt"}}""",
            """[{"label":"personal"}]""",
            listContaining(personal.replace(personalId, "")),
            listContaining(personal.replace(personalId, "00000000-0000-0000-0000-000000000000")),
            listContaining(personal.replace("\"writable\":true,", "")),
            listContaining(personal.replace("\"default\":true,", "")),
            listContaining(personal.replace("\"default\":true", "\"default\":\"true\"")),
            listContaining(personal.replace("\"label\":\"personal\"", "\"label\":123")),
            listContaining(personal.replace("\"calendar\":\"Personal\",", "")),
            listContaining(personal.replace("\"calendar\":\"Personal\"", "\"calendar\":\"\"")),
            listContaining(personal.replace(",\"egress\":\"auto\"", "")),
            listContaining(holidays.replace("\"writable\":false", "\"writable\":true")),
            "[$personal,$personal]",
        )
        invalid.forEach { assertEquals(CalendarLinksRead.Failed, decodeCalendarLinks(it)) }
    }

    private fun listContaining(row: String): String = "[$row]"

    private companion object {
        const val holidayId = "10000000-0000-4000-8000-000000000001"
        const val personalId = "10000000-0000-4000-8000-000000000002"
        const val holidays = """{"repo_id":"$holidayId","label":"holidays","form":"ics","host":"ics.calendar.example","calendar":"Holidays","writable":false,"default":false,"egress":"auto"}"""
        const val personal = """{"repo_id":"$personalId","label":"personal","form":"caldav","host":"caldav.calendar.example","calendar":"Personal","writable":true,"default":true,"egress":"auto"}"""
    }
}

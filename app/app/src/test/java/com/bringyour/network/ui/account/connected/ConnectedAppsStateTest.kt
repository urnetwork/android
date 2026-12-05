package com.bringyour.network.ui.account.connected

import java.util.UUID
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class ConnectedAppsStateTest {
    @Test
    fun canonicalDnsOriginsAndTypedClientIdsKeepServerOrder() {
        val clientId = "00000001-0002-0003-0004-000000000005"
        val state = decodeConnectedApps(snapshot(
            site("shop.example", port = 8443, clientId = JsonPrimitive(clientId)),
            site("xn--bcher-kva.example"),
        )) as ConnectedAppsState.Loaded

        assertEquals(listOf("shop.example:8443", "xn--bcher-kva.example"), state.sites.map { it.authority })
        assertEquals(UUID.fromString(clientId), state.sites.first().clientId)
        assertNull(state.sites.last().clientId)
    }

    @Test
    fun noncanonicalOriginsCannotEnterTheDisplayedList() {
        val malformed = listOf(
            site("site\u202e.example"),
            site("site\u0000.example"),
            site("site\\.example"),
            site("site%2e.example"),
            site("site。example"),
            site("site..example"),
            site("-site.example"),
            site("Site.example"),
            site("site.example."),
            site("[2001:db8::1]"),
            site("[2001:db8:::1]"),
            site("127.0.0.1"),
            site("site.example", origin = "http://site.example"),
            site("site.example", origin = "https://site.example:443"),
            site("site.example", port = 8443, origin = "https://site.example:08443"),
            site("site.example", origin = "https://site.example/"),
            site("site.example", origin = "https://user@site.example"),
            site("site.example", port = 65536),
        )
        malformed.forEach { row ->
            assertEquals(row.toString(), ConnectedAppsState.Failed, decodeConnectedApps(snapshot(site("good.example"), row)))
        }
    }

    @Test
    fun unusableOptionalIdsLeaveTheirSitesVisibleWithoutAnId() {
        val malformed = listOf(
            JsonPrimitive("1-2-3-4-5"),
            JsonPrimitive("FFFFFFFF-FFFF-FFFF-FFFF-FFFFFFFFFFFF"),
            JsonPrimitive("00000000-0000-0000-0000-000000000000"),
            JsonPrimitive("opaque-value"),
            JsonPrimitive(123),
            JsonNull,
        )
        malformed.forEach { id ->
            val state = decodeConnectedApps(snapshot(site("shop.example", clientId = id))) as ConnectedAppsState.Loaded
            assertEquals("shop.example", state.sites.single().authority)
            assertNull(id.toString(), state.sites.single().clientId)
        }
    }

    @Test
    fun activeGrantAndRememberedChoiceCanEachPermitPaymentWhileUsageStaysHistorical() {
        val now = 2_000_000L
        val rows = decodeConnectedApps(snapshot(
            site("active.example", billing = charge(expiry = now + 1)),
            site("expired.example", billing = charge(expiry = now)),
            site("revoked.example", billing = charge(expiry = now + 1, revoked = true)),
            site("remembered.example", acceptsCharge = true),
            site("refreshing.example", acceptsCharge = true, billing = charge(expiry = now + 1), refreshing = true),
        )) as ConnectedAppsState.Loaded
        assertEquals(listOf(true, false, false, true, false), rows.sites.map { it.showsPaymentDisclosure(now) })
        assertFalse(rows.sites.first().showsPaymentDisclosure(now + 1))
        assertEquals("2026-11", rows.sites[1].charge?.month.toString())
        assertEquals(0L, rows.sites[1].charge?.bytes)
        assertNull(rows.sites[3].charge)
        assertNull(rows.sites[4].charge)
    }

    private fun snapshot(vararg sites: JsonObject): String = buildJsonObject {
        put("signed_in", true)
        put("sites", JsonArray(sites.toList()))
    }.toString()

    private fun site(
        host: String,
        port: Int = 443,
        origin: String = "https://$host" + if (port == 443) "" else ":$port",
        clientId: JsonElement? = null,
        acceptsCharge: Boolean = false,
        billing: JsonObject? = null,
        refreshing: Boolean = false,
    ): JsonObject = buildJsonObject {
        put("origin", origin)
        put("host", host)
        put("port", port)
        put("accept_charge", acceptsCharge)
        put("charge_refreshing", refreshing)
        clientId?.let { put("client_id", it) }
        billing?.let { put("charge", it) }
    }

    private fun charge(expiry: Long, revoked: Boolean = false): JsonObject = buildJsonObject {
        put("month_start", "2026-11-01")
        put("month_byte_count", 0)
        put("expire_ms", expiry)
        put("revoked", revoked)
    }
}

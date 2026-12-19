package com.bringyour.network.ui.bot.balance

import com.bringyour.network.sidecar.SidecarHostState
import java.time.Instant
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ComputeBalanceStateTest {
    @Test
    fun readsBothAmountsFromTheNativeReply() {
        val response = """{
            "balance_nano_usd":12400000000,"available_nano_usd":-500000000,"held_nano_usd":12900000000,
            "state":"grace","version":9,"auto_renew":null,"may_buy":false,"sales_open":true
        }"""
        assertEquals(ComputeBalanceAmounts(12_400_000_000L, -500_000_000L), readComputeBalance(response))
        assertEquals(ComputeBalanceAmounts(0L, 0L), readComputeBalance(reply(0L, 0L)))
        assertEquals(
            ComputeBalanceAmounts(Long.MIN_VALUE, Long.MAX_VALUE),
            readComputeBalance(reply(Long.MIN_VALUE, Long.MAX_VALUE)),
        )
    }

    @Test
    fun accountUsesTheLedgersCreditExpiryWhenPresent() {
        val expiry = "2027-12-17T09:00:00Z"
        val source = """{"balance_nano_usd":20,"available_nano_usd":10,"credit_expire_time":"$expiry"}"""
        assertEquals(Instant.parse(expiry), readComputeBalance(source)?.creditExpiry)
        assertNull(readComputeBalance(source.replace(expiry, ""))?.creditExpiry)
        assertNull(readComputeBalance(source.replace(expiry, "invalid"))?.creditExpiry)
    }

    @Test
    fun refusesMissingOrInvalidFiguresAndAnExplicitRefusal() {
        val invalid = listOf(
            "",
            "[]",
            """{"balance_nano_usd":10}""",
            """{"available_nano_usd":20}""",
            """{"balance_nano_usd":"10","available_nano_usd":20}""",
            """{"balance_nano_usd":10.5,"available_nano_usd":20}""",
            """{"balance_nano_usd":10,"available_nano_usd":false}""",
            """{"balance_nano_usd":10,"available_nano_usd":null}""",
            """{"balance_nano_usd":10,"available_nano_usd":9223372036854775808}""",
            """{"refusal":{"code":"forbidden"},"balance_nano_usd":10,"available_nano_usd":20}""",
        )
        invalid.forEach { assertNull(it, readComputeBalance(it)) }
    }

    @Test
    fun roundsUsdToCentsAndKeepsNonzeroSubCentAmountsVisible() {
        val amounts = mapOf(
            12_400_000_000L to "\$12.40",
            -500_000_000L to "-\$0.50",
            0L to "\$0.00",
            4_999_999L to "< \$0.01",
            -4_999_999L to "> -\$0.01",
            5_000_000L to "\$0.01",
            -5_000_000L to "-\$0.01",
            Long.MAX_VALUE to "\$9,223,372,036.85",
            Long.MIN_VALUE to "-\$9,223,372,036.85",
        )
        amounts.forEach { (amount, text) -> assertEquals(text, computeBalanceMoney(amount, Locale.US)) }
    }

    @Test
    fun checksTheEnrollmentBeforeDispatchAndAgainAfterTheReply() {
        val events = mutableListOf<String>()
        var current = false
        val verified = {
            events.add("verified")
            current
        }

        assertNull(loadComputeBalance(verified) { error("read after lost enrollment") })
        assertEquals(listOf("verified"), events)

        events.clear()
        current = true
        assertNull(loadComputeBalance(verified) {
            events.add("read")
            current = false
            reply(10L, 20L)
        })
        assertEquals(listOf("verified", "read", "verified"), events)

        current = true
        assertEquals(ComputeBalanceAmounts(30L, 40L), loadComputeBalance(verified) { reply(30L, 40L) })
    }

    @Test
    fun retryShowsLoadingAndOnlyAcceptsTheNewReply() {
        val model = ComputeBalanceModel(SidecarHostState.Online)
        val initial = model.beginRead()
        assertEquals(ComputeBalanceState.Loading, model.state)
        model.finishRead(initial, loadComputeBalance({ true }) { error("network unreachable") })
        assertEquals(ComputeBalanceState.Failed, model.state)

        val retry = model.beginRead()
        model.finishRead(initial, ComputeBalanceAmounts(10L, 20L))
        assertEquals(ComputeBalanceState.Loading, model.state)
        val amounts = loadComputeBalance({ true }) { reply(30L, 40L) }
        model.finishRead(retry, amounts)
        model.finishRead(retry, null)
        assertEquals(ComputeBalanceState.Ready(ComputeBalanceAmounts(30L, 40L)), model.state)
    }

    @Test
    fun hidingTheScreenClearsAmountsAndDropsAnInFlightReply() {
        val model = ComputeBalanceModel(SidecarHostState.Online)
        val amounts = ComputeBalanceAmounts(30L, 40L)
        model.finishRead(model.beginRead(), amounts)
        model.showHost(SidecarHostState.Paused)
        assertEquals(ComputeBalanceState.Host(SidecarHostState.Paused), model.state)

        val pending = model.beginRead()
        model.showHost(SidecarHostState.NotSignedIn)
        model.finishRead(pending, amounts)
        assertEquals(ComputeBalanceState.Host(SidecarHostState.NotSignedIn), model.state)
    }

    private fun reply(balance: Long, available: Long): String =
        """{"balance_nano_usd":$balance,"available_nano_usd":$available}"""
}

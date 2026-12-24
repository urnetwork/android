package com.bringyour.network.ui.wallet

import org.junit.Assert.assertEquals
import org.junit.Test

/** What an error's text keeps when it goes to the log ([walletLogText]). */
class WalletLogTextTest {
    // the well-known development account, nobody's wallet
    private val address = "5GrwvaEF5zXb26Fz9rcQpDWS57CtERHpNehXCPcNoHGKutQY"

    @Test
    fun `an address, a key and a signature are left out`() {
        assertEquals(
            "invalid_challenge: the network consent names another coldkey than …",
            walletLogText("invalid_challenge: the network consent names another coldkey than $address"),
        )
        assertEquals("invalid_address: …", walletLogText("invalid_address: 0x" + "ab".repeat(20)))
        assertEquals("signature …, wallet ….", walletLogText("signature 0x" + "0f".repeat(64) + ", wallet $address."))
    }

    @Test
    fun `any other text stays as it is`() {
        for (text in listOf(
            "challenge_expired: the network consent challenge expired",
            "Post \"https://api.bringyour.com/sn/wallet/validate\": context deadline exceeded",
            "",
        )) {
            assertEquals(text, walletLogText(text))
        }
        assertEquals("", walletLogText(null))
    }
}

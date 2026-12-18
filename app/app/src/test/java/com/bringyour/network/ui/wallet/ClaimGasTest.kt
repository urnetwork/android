package com.bringyour.network.ui.wallet

import com.bringyour.sdk.Sdk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The gas the claim dialogs ask for, the sdk's rule (sdk sn_claim_gas.go;
 * owner, 2026-12-08: "Hold only if one claim can't be paid"). Both dialogs
 * open on the gas top-up only when the sdk says one claim can't be paid: a
 * known balance under one claim's 0.02 TAO. A balance that could not be read
 * never holds Claim: the sdk's preflight refuses each claim it cannot pay
 * for, so the epochs go out one at a time until the gas runs out. The top-up
 * asks for one claim's gas for each claim still to send. Before, the app held
 * Claim under a known 0.015 TAO and always asked for 0.02.
 *
 * The rule and its tests are the sdk's; these pin that the app asks it and
 * keeps no threshold of its own. Plain JVM: the v1 dialog's view model needs
 * the device, so its wiring is read from the sources; the v2 dialog is
 * snLedgerClaimDialog's, given the sdk's answer.
 */
class ClaimGasTest {

    private val gasKey = SnGasKeyState(SampleProtocolSource.SAMPLE_GAS_ADDRESS, SampleProtocolSource.SAMPLE_GAS_MIRROR)

    private fun source(name: String): String =
        File("src/main/java/com/bringyour/network/ui/wallet/$name").readText()

    @Test
    fun `the app asks the sdk and keeps no threshold of its own`() {
        val models = source("EarningsModels.kt")
        assertTrue(models.contains("Sdk.snClaimNeedsGas(claimNeededGas, gasTao != null, gasTao ?: 0.0)"))
        assertTrue(models.contains("Sdk.snClaimGasTopUpTao(pendingClaimCount.toLong())"))
        for (name in listOf("EarningsViewModel.kt", "SnLedger.kt", "ClaimDialog.kt", "SnLedgerTile.kt")) {
            val text = source(name)
            assertFalse(name, text.contains("MIN_GAS_TAO"))
            assertFalse(name, text.contains("SUGGESTED_GAS_TAO"))
        }
    }

    @Test
    fun `the v1 dialog opens on the top-up when the sdk says so`() {
        // a known balance that pays for no claim; one that could not be read holds nothing
        val model = source("EarningsViewModel.kt")
        assertTrue(
            model.contains(
                "_claimDialog.value = if (claimable.isNotEmpty() && SdkClaimGasRules.needsGas(false, gasTao)) {\n" +
                    "            ClaimDialogState.NeedsGas(_gasKey.value, gasTao ?: 0.0, total, claimable.size)\n"
            )
        )
        // the top-up asks for each epoch still to send
        assertTrue(model.contains("fun claimGasTopUpTao(pendingClaimCount: Int): Double = SdkClaimGasRules.topUpTao(pendingClaimCount)"))
        assertTrue(source("ClaimDialog.kt").contains("EarningsFormat.tao(gasTopUpTao(state.pendingClaimCount)),"))
        val screen = source("EarningsScreen.kt")
        assertEquals(2, Regex("gasTopUpTao = earningsViewModel::claimGasTopUpTao,").findAll(screen).count())
    }

    @Test
    fun `the v2 dialog opens on the top-up when the sdk says so, a claim for each account`() {
        val pool = SnLedgerAccountState(1, 42, 5_120_000_000, 4_120_000_000, 1_000_000_000, false, 0)
        val ctf = SnLedgerAccountState(Sdk.SnLedgerCtfPoolIdBase + 1, 3, 96_051_320, 96_051_320, 0, false, 0, kind = Sdk.SnLedgerPoolKindCtf)
        val one = SnLedgerLoad.Loaded(listOf(pool))
        assertEquals(
            SnLedgerClaimDialogState.NeedsGas(gasKey, 0.018, pool.claimableRao, 1),
            snLedgerClaimDialog(one, gasKey, 0.018, needsGas = true)
        )
        assertEquals(
            SnLedgerClaimDialogState.Ready(listOf(pool), pool.claimableRao, gasKey, 0.02),
            snLedgerClaimDialog(one, gasKey, 0.02, needsGas = false)
        )
        // the pool's account and capture the flag's: two claims to top up for, as a gas key that
        // cannot pay for their batch sends them one at a time
        val both = SnLedgerLoad.Loaded(listOf(pool, ctf))
        assertEquals(
            SnLedgerClaimDialogState.NeedsGas(gasKey, 0.018, pool.claimableRao + ctf.claimableRao, 2),
            snLedgerClaimDialog(both, gasKey, 0.018, needsGas = true)
        )
        // the flow asks the sdk with the balance as read, a failed read too
        assertTrue(source("SnLedger.kt").contains("snLedgerClaimDialog(_load.value, s.gasKey(), gasTao, claimGas.needsGas(false, gasTao), transferFloorRao())"))
    }

    @Test
    fun `an account under the transfer floor asks for no gas`() {
        // the runtime refuses its claim, so no top-up is asked for it, alone or beside another
        val pool = SnLedgerAccountState(1, 42, 5_120_000_000, 48_025_660, 1_000_000_000, false, 0)
        val ctf = SnLedgerAccountState(Sdk.SnLedgerCtfPoolIdBase + 1, 3, 96_051_320, 96_051_320, 0, false, 0, kind = Sdk.SnLedgerPoolKindCtf)
        val floor = 100_000_000L
        assertEquals(
            SnLedgerClaimDialogState.Ready(listOf(pool), 0, gasKey, 0.0, transferFloorRao = floor),
            snLedgerClaimDialog(SnLedgerLoad.Loaded(listOf(pool)), gasKey, 0.0, needsGas = true, transferFloorRao = floor)
        )
        assertEquals(
            SnLedgerClaimDialogState.Ready(listOf(pool, ctf), 0, gasKey, 0.0, transferFloorRao = floor),
            snLedgerClaimDialog(SnLedgerLoad.Loaded(listOf(pool, ctf)), gasKey, 0.0, needsGas = true, transferFloorRao = floor)
        )
    }
}

/**
 * The sdk's gas rules for the plain JVM tests, which cannot load the sdk
 * (SdkClaimGasRules calls Sdk.snClaimNeedsGas and Sdk.snClaimGasTopUpTao): the
 * sdk's answers at one claim's 0.02 TAO. The rule's own tests are the sdk's
 * (sn_claim_gas_test.go).
 */
internal object TestClaimGasRules : ClaimGasRules {
    override fun needsGas(claimNeededGas: Boolean, gasTao: Double?): Boolean =
        claimNeededGas || (gasTao != null && gasTao < 0.02)

    override fun topUpTao(pendingClaimCount: Int): Double = 0.02 * maxOf(pendingClaimCount, 1)
}

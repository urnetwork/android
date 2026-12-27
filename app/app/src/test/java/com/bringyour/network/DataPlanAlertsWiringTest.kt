package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The alerts and the out-of-data actions are where the owner's decisions
 * put them (D3, D4, 2026-12-15), and never ask for the notification
 * permission. Reads the sources; no device.
 */
class DataPlanAlertsWiringTest {

    private fun source(path: String): String {
        val file = listOf("", "app/", "app/app/")
            .map { File(it + "src/main/java/com/bringyour/network/" + path) }
            .firstOrNull { it.exists() }
        assertNotNull(path, file)
        return file!!.readText()
    }

    @Test
    fun `both connect layouts show the alert banners`() {
        val call = "DataPlanAlertNotices(navController = navController, openManageSubscription = openManageSubscription)"
        assertTrue(source("ui/connect/ConnectActions.kt").contains(call))
        val screen = source("ui/connect/ConnectScreen.kt")
        assertTrue(screen.contains(call))
        // the drawer layout gets the same Manage subscription
        assertTrue(screen.contains("openManageSubscription = openManageSubscription,"))
        assertTrue(screen.contains("val openManageSubscription = rememberUpdatePaymentAction(subscriptionBalanceViewModel)"))
    }

    @Test
    fun `renew goes to the store's manage subscription, never a new purchase`() {
        // parity P9
        val notices = source("ui/connect/DataPlanAlertNotices.kt")
        assertTrue(notices.contains("RenewDestination.GOOGLE_PLAY_SUBSCRIPTIONS -> {\n                { openGooglePlaySubscriptions(context) }"))
        assertTrue(notices.contains("RenewDestination.MANAGE_SUBSCRIPTION -> openManageSubscription\n"))
        // the plans only for the rest
        val plans = notices.substring(notices.indexOf("RenewDestination.PLANS ->"), notices.indexOf("RenewDestination.GOOGLE_PLAY_SUBSCRIPTIONS ->"))
        assertTrue(plans.contains("navController.navigateToUpgrade(Sdk.PaywallEntryPointGetPro)"))
        // no action rather than a purchase where Manage subscription can't open (Play)
        assertTrue(notices.contains("action = renew?.let { stringResource(id = R.string.pro_ending_renew) },"))
        assertTrue(
            com.bringyour.network.ui.connect.googlePlaySubscriptionsUrl("com.bringyour.network") ==
                "https://play.google.com/store/account/subscriptions?package=com.bringyour.network"
        )
    }

    @Test
    fun `low data get pro sends no out of data upsell events`() {
        // parity P1: the same entry point and offer, but not the out-of-data moment
        assertTrue(source("ui/connect/DataPlanAlertNotices.kt").contains("navController.navigateToUpgradeForLowData()"))
        val host = source("ui/MainNavHost.kt")
        assertTrue(host.contains("val outOfDataMoment = outOfDataFree &&\n                    backStackEntry.savedStateHandle.get<Boolean>(UPGRADE_OPENED_BY_LOW_DATA) != true"))
        // shown waits on the moment; the offer is still issued for both
        val issue = host.substring(host.indexOf("subscriptionBalanceViewModel.issueOutOfDataOffer(isPro = false) {"))
        assertTrue(issue.substringBefore("ClientEvents.upsellOutOfDataShown(").contains("if (outOfDataMoment) {"))
        assertTrue(host.contains("val outOfDataTapped: (() -> Unit)? = if (outOfDataMoment) {"))
        assertTrue(
            source("ui/MainNavViewModel.kt")
                .contains("currentBackStackEntry?.savedStateHandle?.set(UPGRADE_OPENED_BY_LOW_DATA, true)")
        )
    }

    @Test
    fun `the switch off withdraws the shown notifications and sign out keeps it`() {
        val alerts = source("DataPlanAlerts.kt")
        // parity P13: off withdraws pending and shown
        val setEnabled = alerts.substring(alerts.indexOf("fun setEnabled("), alerts.indexOf("fun balanceRead("))
        assertTrue(setEnabled.contains("withdrawLowDataNotice()"))
        assertTrue(setEnabled.contains("planProEndingNotice("))
        val plan = alerts.substring(alerts.indexOf("private fun planProEndingNotice("))
        assertTrue(plan.substringBefore("LocalNotificationScheduler.schedule(").contains("} else if (!_enabled.value) {"))
        // sign-out keeps the switch as the user set it
        val signedOut = alerts.substring(alerts.indexOf("fun signedOut()"), alerts.indexOf("private fun storedProEnd()"))
        assertTrue(signedOut.contains("putBoolean(KEY_ENABLED, enabled)"))
        assertFalse(signedOut.contains("ENABLED_DEFAULT\n"))
        assertFalse(alerts.contains("_enabled.value = ENABLED_DEFAULT"))
        // and withdraws both notifications, pending and shown (P12)
        assertTrue(signedOut.contains("LocalNotificationScheduler.cancelKey(context, PRO_ENDING_KEY)"))
        assertTrue(signedOut.contains("manager.cancel(PRO_ENDING_NOTIFICATION_ID)"))
        assertTrue(signedOut.contains("manager.cancel(LOW_DATA_NOTIFICATION_ID)"))
    }

    @Test
    fun `the out of data titles never say insufficient balance`() {
        // parity P17: notification and status titles
        assertTrue(
            source("MainApplication.kt")
                .contains("if (dataLimit) R.string.data_limit_reached else R.string.out_of_data_free_title")
        )
        assertFalse(source("ui/connect/ConnectStatusIndicator.kt").contains("R.string.insufficient_balance)"))
        assertFalse(source("ui/connect/ConnectButtonDescription.kt").contains("R.string.insufficient_balance\n"))
        // and buttons: the drawer's upgrade button, a plan that is not Pro's only, says Get Pro
        val actions = source("ui/connect/ConnectActions.kt")
        val upgrade = actions.substring(actions.indexOf("navController.navigateToUpgradeForBalanceBlock()"))
            .substringBefore("disconnectButton(Modifier.weight(1f))")
        assertTrue(upgrade.contains("stringResource(id = R.string.get_pro),"))
        assertFalse(actions.contains("R.string.insufficient_balance)"))
        assertFalse(actions.contains("R.string.insufficient_balance,"))
    }

    @Test
    fun `the pro ending banner says Renew on every flavor`() {
        // pro_ending_renew: a neutral key, so Play (no crypto copy) says Renew too
        val notices = source("ui/connect/DataPlanAlertNotices.kt")
        // the Pro-ending banner, from its title to its action (the low-data
        // banner above it keeps Get Pro)
        val proEnding = notices.substring(notices.indexOf("R.string.pro_ending_title"))
        val action = proEnding.substring(proEnding.indexOf("action = ")).lineSequence().first()
        assertTrue(action, action.endsWith("action = renew?.let { stringResource(id = R.string.pro_ending_renew) },"))
        assertFalse(notices.contains("R.string.crypto_term_renew"))
        assertFalse(notices.contains("PRO_ENDING_ACTION_LABEL"))
    }

    @Test
    fun `the data limit notice offers data`() {
        val actions = source("ui/connect/ConnectActions.kt")
        val limit = actions.indexOf("if (dataLimitReached) {")
        assertTrue(0 <= limit)
        val offer = actions.indexOf("ProOutOfDataActions(", limit)
        assertTrue("the data limit notice offers no data", 0 <= offer)
        // Buy data knows whether a connection is requested, and can disconnect it (D3 addendum)
        val call = actions.substring(offer, actions.indexOf(")\n", offer))
        assertTrue(call, call.contains("connectionRequested = actionButtons.disconnect"))
        assertTrue(call, call.contains("disconnect = disconnect"))
        // both layouts hand the notices the screen's Disconnect
        assertTrue(actions.contains("refreshBalance = refreshBalance,\n                    disconnect = disconnect,"))
        assertTrue(source("ui/connect/ConnectScreen.kt").contains("disconnect = connectViewModel.disconnect,\n            )"))
    }

    @Test
    fun `where data codes are sold is said in one place, which a store's build leaves out`() {
        val upsell = source("ui/upgrade/OutOfDataUpsell.kt")
        val said = "R.string.balance_code_where_to_buy"
        assertEquals(2, upsell.split(said).size)
        val place = upsell.substring(upsell.indexOf("fun WhereDataCodesAreSold() {"))
        assertTrue(place, place.indexOf("if (!BUY_DATA_LINK_ALLOWED) {\n        return") in 0 until place.indexOf(said))
        val root = listOf("", "app/", "app/app/").map { File(it + "src") }.first { File(it, "main/java").exists() }
        val others = root.walkTopDown().filter { it.extension == "kt" && !it.path.contains("/test") && it.readText().contains(said) }
        assertEquals(listOf("OutOfDataUpsell.kt"), others.map { it.name }.toList())
        assertTrue(source("ui/components/redeemTransferBalanceCode/RedeemTransferBalanceCodeSheet.kt").contains("WhereDataCodesAreSold()"))
    }

    @Test
    fun `buy data never exempts ur io from the tunnel`() {
        val upsell = source("ui/upgrade/OutOfDataUpsell.kt")
        assertTrue(upsell.contains("disconnectThenOpenBuyData(app, disconnect, url)"))
        // the app's own kill switch, as MainService reads it (D3 addendum 2)
        assertTrue(upsell.contains("killSwitch = app?.device?.routeLocal == false,"))
        // shown before the tap while the switch is on, followed live
        assertTrue(upsell.contains("if (BUY_DATA_LINK_ALLOWED && (killSwitchOn || killSwitchNoteShown)) {"))
        assertTrue(upsell.contains("device?.addRouteLocalChangeListener"))
        // the kill-switch tap only shows the note: no disconnect, no page
        val noteTap = upsell.substring(
            upsell.indexOf("BuyDataTap.KILL_SWITCH_NOTE ->", upsell.indexOf("when (tap)")),
        ).lineSequence().first()
        assertTrue(noteTap, noteTap.endsWith("BuyDataTap.KILL_SWITCH_NOTE -> killSwitchNoteShown = true"))
        assertTrue(upsell.contains("R.string.out_of_data_buy_data_kill_switch_note"))
        assertFalse(upsell.contains("addDisallowedApplication"))
        assertFalse(upsell.contains("excludedRoutes"))
    }

    @Test
    fun `every plan response reaches the alerts`() {
        val app = source("MainApplication.kt")
        val forBalance = app.indexOf("    fun showLowDataWarningForBalance(")
        assertTrue(0 <= forBalance)
        assertTrue(app.indexOf("dataPlanAlerts.balanceRead(result)", forBalance) in forBalance until app.indexOf("\n    }\n", forBalance))
        // and a sign-out withdraws them
        assertTrue(app.contains("dataPlanAlerts.signedOut()"))
    }

    @Test
    fun `the pro ending notification has its worker`() {
        assertTrue(
            source("LocalNotificationScheduler.kt")
                .contains("DataPlanAlerts.PRO_ENDING_KIND -> DataPlanAlerts.deliverProEnding(")
        )
    }

    @Test
    fun `the low data notification states the balance and the refresh, and the banner keeps Get Pro`() {
        // owner decision 12 (2026-12-16): the notification has its own body, with no Pro line
        val notice = source("DataPlanAlerts.kt")
            .substringAfter("private fun postLowDataNotice(")
            .substringBefore("private fun withdrawLowDataNotice(")
        assertTrue(notice.contains("context.getString(R.string.data_low_notification_body, formatBalanceBytes(alert.availableByteCount), time),"))
        assertFalse(notice.contains("R.string.data_low_body"))
        // the banner the tap opens keeps its words and its Get Pro
        val banner = source("ui/connect/DataPlanAlertNotices.kt")
        assertTrue(banner.contains("id = R.string.data_low_body,"))
        assertTrue(banner.contains("navController.navigateToUpgradeForLowData()"))
    }

    @Test
    fun `the alerts never ask for the notification permission`() {
        for (path in listOf("DataPlanAlerts.kt", "ui/connect/DataPlanAlertNotices.kt")) {
            val text = source(path)
            assertFalse(path, text.contains("POST_NOTIFICATIONS"))
            assertFalse(path, text.contains("requestPermission"))
        }
    }
}

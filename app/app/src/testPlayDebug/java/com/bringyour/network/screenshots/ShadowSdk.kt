package com.bringyour.network.screenshots

import com.bringyour.sdk.PriceEquivalent
import com.bringyour.sdk.Sdk
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * The few sdk answers the screens read without a null check, while the sdk
 * is inert on the JVM (ScreenshotTest): there each native call returns null,
 * so these hand back an empty answer instead, whose fields all read as zero.
 * An answer that is a rule of the sdk's is that rule as the sdk writes it, in
 * the file named, so the screen draws what the sdk would have it draw.
 */
@Implements(value = Sdk::class, isInAndroidSdk = false)
class ShadowSdk {
    companion object {
        /** The plan price rule, which the account screen runs on every draw (PlanPresentations.sdkEquivalent). */
        @JvmStatic
        @Implementation
        fun computePriceEquivalent(yearlyAmount: Double, monthlyAmount: Double, minorUnitDigits: Long): PriceEquivalent =
            PriceEquivalent()

        /** The modes that Fixed IP applies in, the sdk's CanUseFixedIp (advanced_provider_settings.go). */
        @JvmStatic
        @Implementation
        fun canUseFixedIp(windowType: String?): Boolean =
            windowType == Sdk.WindowTypeAuto || windowType == Sdk.WindowTypeQuality || windowType == Sdk.WindowTypeSpeed || windowType == ""

        /**
         * The connect screen's status row notice (ConnectScreen), the sdk's
         * ConnectStatusNoticeFor (connect_view_controller_snapshot.go).
         */
        @JvmStatic
        @Implementation
        fun connectStatusNoticeFor(confirmingPurchase: Boolean): String =
            if (confirmingPurchase) Sdk.ConnectStatusNoticeProcessing else Sdk.ConnectStatusNoticeNone

        /**
         * The connect screen's status dot tone (ConnectScreen), the sdk's
         * ConnectDotToneFor (connect_view_controller_snapshot.go).
         */
        @JvmStatic
        @Implementation
        fun connectDotToneFor(displayState: String?, statusNotice: String?): String =
            if (statusNotice == Sdk.ConnectStatusNoticeProcessing) {
                Sdk.ConnectDotToneConnecting
            } else {
                when (displayState) {
                    Sdk.ConnectDisplayConnected -> Sdk.ConnectDotToneConnected
                    Sdk.ConnectDisplayConnecting, Sdk.ConnectDisplayFindingProviders -> Sdk.ConnectDotToneConnecting
                    Sdk.ConnectDisplayDegraded, Sdk.ConnectDisplayFailed -> Sdk.ConnectDotToneFailure
                    else -> Sdk.ConnectDotToneIdle
                }
            }

        // a legacy guest network's name: "g" and its network id (plan_account.go)
        private val guestNamePattern =
            Regex("^g[0-9a-f]{8}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{12}$")

        /**
         * The account name shown with the plan (AccountScreen,
         * SubscriptionBalanceViewModel.planAccountName), the sdk's
         * PlanAccountName (plan_account.go): the name trimmed, and "" for a
         * guest network.
         */
        @JvmStatic
        @Implementation
        fun planAccountName(networkName: String?, guest: Boolean): String {
            val name = networkName.orEmpty().trim()
            return if (guest || guestNamePattern.matches(name)) "" else name
        }

        /**
         * A message that came back to a session's field (BotRemoteSessionScreen),
         * the sdk's SidecarReturnedDraft (sidecar_run_acts.go): it stands over
         * what was written since.
         */
        @JvmStatic
        @Implementation
        fun sidecarReturnedDraft(returned: String?, draft: String?): String =
            when {
                draft.isNullOrBlank() -> returned.orEmpty()
                returned.isNullOrBlank() -> draft
                else -> returned + "\n\n" + draft
            }
    }
}

package com.bringyour.network.screenshots

import com.bringyour.sdk.PriceEquivalent
import com.bringyour.sdk.Sdk
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * The few sdk answers the screens read without a null check, while the sdk
 * is inert on the JVM (ScreenshotTest): there each native call returns null,
 * so these hand back an empty answer instead, whose fields all read as zero.
 */
@Implements(value = Sdk::class, isInAndroidSdk = false)
class ShadowSdk {
    companion object {
        /** The Connect fixture has no device or pending purchase. */
        @JvmStatic
        @Implementation
        fun connectStatusNoticeFor(confirmingPurchase: Boolean): String {
            check(!confirmingPurchase)
            return Sdk.ConnectStatusNoticeNone
        }

        /** The SDK's idle dot for the disconnected fixture. */
        @JvmStatic
        @Implementation
        fun connectDotToneFor(displayState: String, statusNotice: String): String {
            check(displayState == Sdk.ConnectDisplayDisconnected)
            check(statusNotice == Sdk.ConnectStatusNoticeNone)
            return Sdk.ConnectDotToneIdle
        }

        /** The plan price rule, which the account screen runs on every draw (PlanPresentations.sdkEquivalent). */
        @JvmStatic
        @Implementation
        fun computePriceEquivalent(yearlyAmount: Double, monthlyAmount: Double, minorUnitDigits: Long): PriceEquivalent =
            PriceEquivalent()

        /**
         * The account name the plan surfaces show (SubscriptionBalanceViewModel.planAccountName, drawn by
         * PlanAccountNameLine on Account and Connect): the sdk's rule (plan_account.go) as it stands, the
         * name trimmed, and "" for a guest, a guest's legacy name or no name, where the plan shows alone.
         */
        @JvmStatic
        @Implementation
        fun planAccountName(networkName: String?, guest: Boolean): String {
            val name = networkName.orEmpty().trim()
            return if (guest || guestName.matches(name)) "" else name
        }

        // a legacy guest network's name: "g" and its network id, with or without the id's dashes
        private val guestName = Regex("^g[0-9a-f]{8}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{12}$")
    }
}

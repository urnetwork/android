package com.bringyour.network.ui.settings

import androidx.annotation.StringRes
import com.bringyour.network.R
import com.bringyour.sdk.AccountDeletionSnapshot
import com.bringyour.sdk.Sdk

/*
 * The delete-account dialog's warning about store subscriptions (owner
 * 2026-12-08: "Restore re-links + warn on delete"), the sdk's
 * AccountDeletionViewController's snapshot as plain values. A subscription
 * keeps billing after its account is deleted, so before the delete
 * confirmation the dialog names each one that will bill the network again.
 * The controller decides all of it: whether it is still checking (the delete
 * button waits), whether the check failed (the general caution), and which
 * subscriptions to name, with when each renews and whether deleting the
 * account stops it (the App Store's never does). Its cancel page is the
 * controller's too (AccountDeletionViewController.cancelPage). Here a store
 * becomes this app's words, and so does where the network's mail, saved
 * logins, sessions and files are, which the deletion takes away (owner
 * decision 1167), and what each Team that still needs the person's signature
 * asks for first (owner decision 1446).
 */

/** One subscription the warning names, the sdk's AccountDeletionSubscription. */
data class DeleteAccountSubscription(
    // Sdk.SubscriptionStoreApple, SubscriptionStoreGoogle or SubscriptionStoreStripe
    val store: String,
    // when its current period ends and the store bills again, unix
    // milliseconds; 0 when the store did not say
    val periodEndTime: Long,
    // deleting the account cancels it (Google Play, Stripe); false for the App Store
    val deletionCancels: Boolean,
) {
    /** Its line, which takes the day it renews. */
    @get:StringRes
    val lineRes: Int
        get() = when (store) {
            Sdk.SubscriptionStoreApple -> R.string.delete_account_subscription_app_store
            Sdk.SubscriptionStoreGoogle -> R.string.delete_account_subscription_google_play
            else -> R.string.delete_account_subscription_stripe
        }

    /** What deleting the account does to it. */
    @get:StringRes
    val effectRes: Int
        get() = if (deletionCancels) {
            R.string.delete_account_subscription_cancelled
        } else {
            R.string.delete_account_subscription_not_cancelled
        }
}

/** A Team that would be left with too few admins, the sdk's AccountDeletionTeam. [name] is somebody's own words. */
data class DeleteAccountTeam(
    val networkId: String,
    val name: String,
    // Sdk.SidecarTeamError*: what the person can do first
    val reasonId: String,
) {
    /** Its line, which takes the Team's name. A reason that this app doesn't know still says that the Team is to be looked at. */
    @get:StringRes
    val lineRes: Int
        get() = when (reasonId) {
            Sdk.SidecarTeamErrorAdminsUnsigned -> R.string.delete_account_team_unsigned
            Sdk.SidecarTeamErrorTooFewAdmins -> R.string.delete_account_team_too_few
            else -> R.string.delete_account_team_unread
        }
}

/** The warning, the sdk's AccountDeletionSnapshot. */
data class DeleteAccountWarning(
    // no check has ended yet: the dialog says so and its delete button waits
    val checking: Boolean = true,
    // the check failed: the general caution, and the delete button does not wait
    val checkFailed: Boolean = false,
    // the dialog names `subscriptions` before the confirmation
    val showWarning: Boolean = false,
    // the App Store's first, then Google Play's, then Stripe's
    val subscriptions: List<DeleteAccountSubscription> = emptyList(),
    // Sdk.AccountDeletionStorage*: where the network's own content is, empty for a network with no sidecar
    val storage: String = "",
    // it takes another network than the one that is open here, as from a Team: a copy made here has nothing of it
    val otherNetwork: Boolean = false,
    // the Teams that still need the person's signature, and whether they couldn't be read. Neither holds up the deletion
    val teams: List<DeleteAccountTeam> = emptyList(),
    val teamsUnread: Boolean = false,
) {
    /** What is lost for good, under the question; null while it is read and for a network with none of it. */
    @get:StringRes
    val storageRes: Int?
        get() = when {
            checking || storage == Sdk.AccountDeletionStorageNone -> null
            storage == Sdk.AccountDeletionStorageHosted -> R.string.delete_account_storage_hosted
            storage == Sdk.AccountDeletionStorageOwnDevices -> R.string.delete_account_storage_own_devices
            else -> R.string.delete_account_storage_either
        }

    companion object {
        /** A snapshot of the controller's; none reads as checking. */
        fun of(snapshot: AccountDeletionSnapshot?): DeleteAccountWarning {
            if (snapshot == null) {
                return DeleteAccountWarning()
            }
            val list = snapshot.subscriptions
            val subscriptions = if (list == null) {
                emptyList()
            } else {
                (0 until list.len()).mapNotNull { i -> list.get(i) }.map { subscription ->
                    DeleteAccountSubscription(
                        store = subscription.store,
                        periodEndTime = subscription.periodEndTime,
                        deletionCancels = subscription.deletionCancels,
                    )
                }
            }
            return DeleteAccountWarning(
                checking = snapshot.checking,
                checkFailed = snapshot.checkFailed,
                showWarning = snapshot.showWarning,
                subscriptions = subscriptions,
                storage = snapshot.storage,
                otherNetwork = snapshot.otherNetwork,
                teams = snapshot.teams?.let { teams ->
                    (0 until teams.len()).mapNotNull { i -> teams.get(i) }.map { DeleteAccountTeam(it.networkId, it.name, it.reasonId) }
                }.orEmpty(),
                teamsUnread = snapshot.teamsUnread,
            )
        }
    }
}

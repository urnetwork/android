package com.bringyour.network.ui.login

import androidx.annotation.StringRes
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.components.FoldSafeAlertDialog
import com.bringyour.network.ui.components.URTextButton
import com.bringyour.network.ui.kit.pageName
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate

/**
 * What the sign-in screen says about the sign-out that brought the user there
 * (server session/REVOKE-UI-FINAL.md §5). Only a cause the sdk trusts has a
 * notice, and the person's own leaving of a Team; every other sign-out, the
 * app's own included, shows nothing new.
 */
enum class SignInNotice(@get:StringRes val messageRes: Int) {
    // the server confirmed that another device signed this session out
    SignedOutRemotely(R.string.sessions_signed_out_remotely),

    // the account or the team was deleted elsewhere. Where this phone still
    // has its data, DeletedNetworkScreen says so in this notice's place
    NetworkDeleted(R.string.deleted_network_either),

    // the person left the Team on this phone (MainApplication.leftTeam). It names it
    LeftTeam(R.string.team_left);

    companion object {
        /**
         * The notice for an AuthLogout whose device reported [cause]
         * (Device.getAuthLogoutCause, read in the listener). The sdk reports ""
         * for every sign-out it has no trusted cause for, among them the app's
         * own and a sign-out of this session from Account -> Sessions.
         */
        fun forAuthLogoutCause(cause: String?): SignInNotice? = when (cause) {
            Sdk.AuthLogoutCauseSessionRevoked -> SignedOutRemotely
            Sdk.AuthLogoutCauseNetworkDeleted -> NetworkDeleted
            else -> null
        }
    }
}

/**
 * The sign-in screen's notice, held by the app (MainApplication.signInNotices)
 * from the sdk's AuthLogout until a sign-in screen takes it (LoginNavHost), so
 * it shows once, on whichever sign-in screen opens next. The app's own sign-out
 * and a new sign-in drop it.
 */
class SignInNotices {
    private val pending = MutableStateFlow<SignInNotice?>(null)

    /** The Team that the last [SignInNotice.LeftTeam] is about, as its people named it. */
    var leftTeam = ""
        private set

    /** The notice waiting for a sign-in screen, if any. */
    val waiting: StateFlow<SignInNotice?> = pending.asStateFlow()

    /**
     * The sdk signed this app out and its device reported [cause]: the notice
     * for that sign-out, if it has one, replaces any earlier one.
     */
    fun authLoggedOut(cause: String?) {
        pending.value = SignInNotice.forAuthLogoutCause(cause)
    }

    /** The person left the Team named [name], which ended the sign-in: said in place of what the sdk saw of it. */
    fun leftTeam(name: String) {
        leftTeam = name
        pending.value = SignInNotice.LeftTeam
    }

    /** The user signed out, or signed in again: there is nothing to say. */
    fun clear() {
        pending.value = null
    }

    /** The waiting notice, for the one sign-in screen that shows it. */
    fun take(): SignInNotice? = pending.getAndUpdate { null }
}

/** The notice over the sign-in screen, until the user closes it. */
@Composable
fun SignInNoticeAlert(
    notice: SignInNotice,
    onDismiss: () -> Unit,
    leftTeam: String = "",
) {
    FoldSafeAlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Text(
                text = if (notice == SignInNotice.LeftTeam) stringResource(notice.messageRes, pageName(leftTeam)) else stringResource(notice.messageRes),
            )
        },
        confirmButton = {
            URTextButton(onClick = onDismiss) {
                Text(stringResource(id = R.string.close))
            }
        },
    )
}

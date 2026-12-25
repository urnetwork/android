package com.bringyour.network.ui.burner.category

import android.icu.text.ListFormatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.LinkSheet
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.burner.ReadPart
import com.bringyour.network.ui.burner.toUi
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailLoginEnd
import com.bringyour.sdk.SidecarMailTrashedLogin

/** "Done with this login": the lists are left, the address burned and the login deleted, in one act (DESIGN-THIRD-PASS entry 5 part F). */
@Immutable
internal data class LoginEnd(
    val entryId: String,
    // what the tap names
    val version: Long = 0,
    val read: PageRead,
    val site: String = "",
    // its page, "" for none to open
    val siteUrl: String = "",
    val address: String = "",
    // the logins that still use the address, which then stays
    val keptFor: List<String> = emptyList(),
    val canEnd: Boolean = false,
    // an Sdk.SidecarMailEnd* each: what there is to do, then how far it is
    val unsubscribe: String = "",
    val burn: String = "",
    val delete: String = "",
    // an Sdk.SidecarMailEndReason*, why the lists were not left
    val reasonId: String = "",
    val task: MailTask = MailTask(),
)

/** A login that was deleted, for the days that it can still be put back. */
@Immutable
internal data class TrashedLogin(
    override val key: String,
    val name: String,
    val address: String = "",
    val endsMillis: Long = 0,
    val canPutBack: Boolean = false,
) : KitRowValue

internal fun loginEnd(end: SidecarMailLoginEnd) = LoginEnd(
    entryId = end.entryId,
    version = end.version,
    read = end.read.toPage(),
    site = end.site,
    siteUrl = end.siteUrl,
    address = end.address,
    keptFor = end.keptFor?.let { kept -> sdkValues(kept.len(), kept::get) { it } }.orEmpty(),
    canEnd = end.canEnd,
    unsubscribe = end.unsubscribe,
    burn = end.burn,
    delete = end.delete,
    reasonId = end.unsubscribeReasonId,
    task = end.task?.toUi() ?: MailTask(),
)

internal fun trashedLogin(login: SidecarMailTrashedLogin) = TrashedLogin(login.key, login.name, login.address, login.endsMillis, login.canPutBack)

/** The sheet of the whole act: what will happen, and the same lines as each is done. */
@Composable
internal fun LoginEndSheet(end: LoginEnd, host: SidecarHostState, actions: CategoryActions) {
    var opening by remember { mutableStateOf(false) }
    KitSheet(
        title = if (end.site.isEmpty()) stringResource(R.string.burner_login_done) else stringResource(R.string.burner_login_done_title, pageName(end.site)),
        onDismiss = actions::closeEnd,
        foot = { LoginEndFoot(end, actions) },
    ) {
        ReadPart(end.read, host, stringResource(R.string.burner_category_login_unavailable), { actions.reviewEnd(end.entryId) }) { LoginEndContent(end) { opening = true } }
    }
    if (opening) LinkSheet(end.siteUrl, "") { opening = false }
}

@Composable
internal fun LoginEndContent(end: LoginEnd, onSite: () -> Unit) {
    val site = pageName(end.site)
    val address = pageAddress(end.address)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        KitGroup {
            EndStep(
                end.unsubscribe, stringResource(R.string.burner_end_unsubscribe, site), R.string.burner_cleanup_unsubscribed,
                when (end.reasonId) {
                    Sdk.SidecarMailEndReasonNoAnswer -> R.string.burner_end_unsubscribe_no_answer
                    Sdk.SidecarMailEndReasonOffline -> R.string.burner_end_unsubscribe_offline
                    else -> R.string.burner_end_unsubscribe_refused
                },
            )
            EndStep(end.burn, stringResource(R.string.burner_end_burn, address), R.string.burner_end_burned, R.string.burner_end_burn_failed)
            EndStep(end.delete, stringResource(R.string.burner_end_delete), R.string.burner_end_deleted, R.string.burner_end_delete_failed)
        }
        if (end.keptFor.isNotEmpty()) {
            val logins = end.keptFor.map { pageName(it) }
            KitNote(stringResource(R.string.burner_end_kept, address, remember(logins) { ListFormatter.getInstance().format(logins) }))
        }
        if (end.burn != Sdk.SidecarMailEndSkipped) KitNote(stringResource(R.string.burner_address_bounces))
        // the site keeps its own account of the person, which nobody but them can end
        KitGroup {
            KitRow(
                title = stringResource(R.string.burner_end_account, site),
                titleLines = Int.MAX_VALUE,
                end = if (end.siteUrl.isEmpty()) {
                    KitEnd.None
                } else {
                    KitEnd.Act(KitAction(stringResource(R.string.burner_end_open), onClick = onSite))
                },
            )
        }
    }
}

/** One of the three: what it will do, that it does it, and that it is done or why not. One with nothing to do has no line. */
@Composable
private fun EndStep(state: String, todo: String, @StringRes done: Int, @StringRes failed: Int) {
    when (state) {
        Sdk.SidecarMailEndSkipped -> Unit
        Sdk.SidecarMailEndWorking -> KitRow(title = todo, titleLines = Int.MAX_VALUE, end = KitEnd.Busy(todo))
        Sdk.SidecarMailEndDone -> KitRow(title = stringResource(done), end = KitEnd.Choice(true))
        Sdk.SidecarMailEndFailed -> KitRow(title = todo, titleLines = Int.MAX_VALUE, supporting = stringResource(failed))
        else -> KitRow(title = todo, titleLines = Int.MAX_VALUE)
    }
}

@Composable
internal fun ColumnScope.LoginEndFoot(end: LoginEnd, actions: CategoryActions) {
    if (end.task.state == Sdk.SidecarMailTaskDone) {
        KitButton(KitAction(stringResource(R.string.done), onClick = actions::closeEnd), KitWeight.Primary, fill = true)
        return
    }
    KitButton(
        KitAction(
            stringResource(
                when {
                    end.task.state.isNotEmpty() && !end.task.running -> R.string.try_again
                    end.burn == Sdk.SidecarMailEndSkipped -> R.string.burner_end_confirm_kept
                    else -> R.string.burner_end_confirm
                },
            ),
            danger = true,
            enabled = end.canEnd,
        ) { actions.endLogin(end.entryId, end.version) },
        KitWeight.Primary,
        fill = true,
        busy = end.task.running,
    )
}

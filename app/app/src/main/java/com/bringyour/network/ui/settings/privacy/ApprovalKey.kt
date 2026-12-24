package com.bringyour.network.ui.settings.privacy

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageTime
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.settings.approvals.presenceText
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarPresenceKeySnapshot
import com.bringyour.sdk.SidecarPresenceKeyViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The key with which this phone approves what the network records (§16.6), and the person's keys on their other devices. */
@Immutable
internal data class ApprovalKeyUi(
    val read: PageRead,
    // an Sdk.SidecarPresenceKey*, "" until it is known
    val stateId: String = "",
    val expiresAtMillis: Long = 0,
    val canAdd: Boolean = false,
    val canRemove: Boolean = false,
    val others: List<OtherApprovalKey> = emptyList(),
    // the change that is out, an Sdk.SidecarPresenceAct*, and the key on another device that it is of
    val changingId: String = "",
    val changingKey: String = "",
    // an Sdk.SidecarPresenceKeyOutcome*, and why a check did not pass
    val outcomeId: String = "",
    val outcomePresenceId: String = "",
)

@Immutable
internal data class OtherApprovalKey(val key: String, val deviceName: String, val expiresAtMillis: Long)

/** The key's part of a phone that can keep no key at all. */
internal val noApprovalKeyHere = ApprovalKeyUi(PageRead(KitShown(KitBody.Content)), stateId = Sdk.SidecarPresenceKeyUnsupported)

/** What the key's part of the page asks for. The phone asks for the person itself after an [add] or a [remove]. */
internal interface ApprovalKeyActions {
    fun refresh() = Unit
    fun add() = Unit

    /** "" is this phone's own key. */
    fun remove(key: String) = Unit
}

/** This phone's key, while its build keeps one of its own: Play's has a passkey instead, and nothing here. */
@HiltViewModel
internal class ApprovalKeyViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    private val ownFlow = MutableStateFlow<String?>(null)

    /** Whether this phone can keep a key, an Sdk.SidecarPresenceKey*; null where its build keeps none, or until it is known. */
    val own = ownFlow.asStateFlow()

    val hostState = host.state

    val key = sidecarPage(
        host, access,
        { sidecar, api -> if (keepsKey(access)) sidecar.openPresenceKeyViewController(api) else null },
        ::approvalKeyController, isLoading = { it.read.isLoading },
    )

    init {
        viewModelScope.launch(Dispatchers.Default) { ownFlow.value = access.ownPresenceKey() }
    }

    private fun keepsKey(access: SidecarSdkAccess): Boolean =
        access.ownPresenceKey().let { it != null && it != Sdk.SidecarPresenceKeyUnsupported }
}

internal fun approvalKeyController(controller: SidecarPresenceKeyViewController) =
    object : KitController<SidecarPresenceKeySnapshot, ApprovalKeyUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarPresenceKeySnapshot? = controller.snapshot
        override fun version(snapshot: SidecarPresenceKeySnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarPresenceKeySnapshot, previous: ApprovalKeyUi?) = ApprovalKeyUi(
            read = snapshot.read.toPage(),
            stateId = snapshot.stateId,
            expiresAtMillis = snapshot.expiresAtMillis,
            canAdd = snapshot.canAdd,
            canRemove = snapshot.canRemove,
            others = sdkValues(snapshot.others.len(), snapshot.others::get) {
                OtherApprovalKey(it.key, it.deviceName, it.expiresAtMillis)
            },
            changingId = snapshot.changingId,
            changingKey = snapshot.changingKey,
            outcomeId = snapshot.outcomeId,
            outcomePresenceId = snapshot.outcomePresenceId,
        )
    }

/** Words of the key's part, read where the page composes. */
@Immutable
internal class ApprovalKeyWords(
    val title: String,
    val otherTitle: String,
    val unavailable: String,
    val note: String?,
    val outcome: String?,
)

@Composable
internal fun approvalKeyWords(ui: ApprovalKeyUi) = ApprovalKeyWords(
    title = stringResource(R.string.approval_key_title),
    otherTitle = stringResource(R.string.other_device_title),
    unavailable = stringResource(R.string.sidecar_state_unavailable),
    note = when (ui.stateId) {
        Sdk.SidecarPresenceKeyOk -> if (ui.expiresAtMillis == 0L) null else {
            stringResource(R.string.approval_key_until, pageTime(ui.expiresAtMillis))
        }
        Sdk.SidecarPresenceKeyNone -> stringResource(R.string.approval_key_none_lock) + "\n" + approvalKeyWarning()
        else -> null
    },
    outcome = when (ui.outcomeId) {
        Sdk.SidecarPresenceKeyOutcomeNotConfirmed -> stringResource(approvalKeyReason(ui.outcomePresenceId) ?: R.string.approval_key_refused)
        Sdk.SidecarPresenceKeyOutcomeRefused -> stringResource(R.string.approval_outcome_refused)
        // the card says the rest
        else -> null
    },
)

/** What becomes of the key once the screen lock is turned off, said before a key is made. */
@Composable
internal fun approvalKeyWarning(): String =
    stringResource(R.string.approval_key_screen_lock) + "\n" + stringResource(R.string.approval_key_only_device)

/** Why this phone has no key that signs. On this page a phone that can keep none says so, and names the way on. */
@StringRes
private fun approvalKeyReason(presenceId: String): Int? =
    if (presenceId == Sdk.SidecarPresenceKeyUnsupported) R.string.approval_key_unsupported else presenceText(presenceId)

/**
 * This phone's key and the one thing to do with it, or what is in its way;
 * then the person's keys on their other devices. [onAdd] and [onRemove] ask
 * first, [onSetLock] opens the phone's own page for its lock.
 */
internal fun KitColumnScope.approvalKeySection(
    ui: ApprovalKeyUi,
    words: ApprovalKeyWords,
    onRetry: () -> Unit,
    onAdd: () -> Unit,
    onRemove: (OtherApprovalKey?) -> Unit,
    onSetLock: () -> Unit,
) {
    title(words.title, key = "own-key-title")
    when (ui.read.shown.body) {
        KitBody.Skeleton -> block("own-key") { KitSkeleton(1) }
        KitBody.Content, KitBody.Empty -> block("own-key") { ApprovalKeyCard(ui, onRetry, onAdd, { onRemove(null) }, onSetLock) }
        else -> block("own-key") {
            KitMessage(words.unavailable, action = KitAction(stringResource(R.string.retry), onClick = onRetry), inCard = true)
        }
    }
    words.note?.let { note(it, key = "own-key-note") }
    words.outcome?.let { note(it, key = "own-key-outcome") }
    if (ui.others.isEmpty()) return
    title(words.otherTitle, key = "other-keys-title")
    rows(ui.others, key = { "other-key:" + it.key }) { other ->
        KitRow(
            title = if (other.deviceName.isEmpty()) words.title else pageName(other.deviceName),
            supporting = stringResource(R.string.approval_key_until, pageTime(other.expiresAtMillis)),
            end = when {
                ui.changingKey == other.key -> KitEnd.Busy(stringResource(R.string.approval_key_remove))
                ui.canRemove -> KitEnd.Act(removal(enabled = true) { onRemove(other) })
                else -> KitEnd.None
            },
        )
    }
}

@Composable
private fun removal(enabled: Boolean, onRemove: () -> Unit) =
    KitAction(stringResource(R.string.approval_event_remove), enabled = enabled, danger = true, onClick = onRemove)

@Composable
private fun ApprovalKeyCard(ui: ApprovalKeyUi, onRetry: () -> Unit, onAdd: () -> Unit, onRemove: () -> Unit, onSetLock: () -> Unit) {
    val busy = ui.changingId.isNotEmpty() && ui.changingKey.isEmpty()
    when (ui.stateId) {
        // a change was signed, and its reading is on its way
        "" -> KitSkeleton(1)
        Sdk.SidecarPresenceKeyOk -> KitGroup {
            KitRow(
                title = stringResource(R.string.other_device_live),
                end = if (busy) KitEnd.Busy(stringResource(R.string.approval_key_remove)) else KitEnd.Act(removal(ui.canRemove, onRemove)),
            )
        }
        Sdk.SidecarPresenceKeyNone -> KitGroup {
            KitRow(
                title = stringResource(R.string.private_add_key),
                end = if (busy) KitEnd.Busy(stringResource(R.string.private_add_key)) else {
                    KitEnd.Act(KitAction(stringResource(R.string.add), enabled = ui.canAdd, onClick = onAdd))
                },
            )
        }
        Sdk.SidecarPresenceKeyAdding -> KitMessage(stringResource(R.string.approval_key_adding), inCard = true)
        Sdk.SidecarPresenceKeyRemoving -> KitMessage(stringResource(R.string.approval_key_removing), inCard = true)
        Sdk.SidecarPresenceKeyNoPasscode -> KitMessage(
            stringResource(checkNotNull(presenceText(ui.stateId))),
            action = KitAction(stringResource(R.string.settings), onClick = onSetLock),
            inCard = true,
        )
        else -> KitMessage(
            stringResource(approvalKeyReason(ui.stateId) ?: R.string.approval_key_failed),
            // a key that is lost comes back by no retry
            action = if (ui.stateId == Sdk.SidecarPresenceKeyFailed) KitAction(stringResource(R.string.retry), onClick = onRetry) else null,
            inCard = true,
        )
    }
}

/** The phone's own page that sets what a key needs: a screen lock, and before Android 11 a fingerprint. */
internal fun openLockSettings(context: Context) {
    val page = when {
        Build.VERSION_CODES.R <= Build.VERSION.SDK_INT -> DevicePolicyManager.ACTION_SET_NEW_PASSWORD
        Build.VERSION_CODES.P <= Build.VERSION.SDK_INT -> @Suppress("DEPRECATION") Settings.ACTION_FINGERPRINT_ENROLL
        else -> Settings.ACTION_SECURITY_SETTINGS
    }
    // a phone without that page has the general one
    listOf(page, Settings.ACTION_SECURITY_SETTINGS, Settings.ACTION_SETTINGS).any { runCatching { context.startActivity(Intent(it)) }.isSuccess }
}

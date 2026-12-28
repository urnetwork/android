package com.bringyour.network.ui.account.setup

import android.app.KeyguardManager
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.team.now
import com.bringyour.network.ui.burner.SecureWindow
import com.bringyour.network.ui.account.storage.LeftStorage
import com.bringyour.network.ui.account.storage.leftStorage
import com.bringyour.network.ui.account.storage.leftStorageWords
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumn
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitScreen
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.pageDate
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.pageReadOf
import com.bringyour.network.ui.kit.pageWords
import com.bringyour.network.ui.kit.shown
import com.bringyour.network.ui.kit.signInAgain
import com.bringyour.network.ui.limits.limitText
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.wallet.BittensorDeviceAuthenticator
import com.bringyour.sdk.Sdk
import kotlinx.coroutines.delay

internal interface SetUpActions {
    fun setUp() = Unit
    fun wroteDown() = Unit
    fun later() = Unit
    fun notConfirmed() = Unit
    fun createCode() = Unit
    fun deleteLeft(key: String) = Unit
}

@Composable
internal fun SetUpScreen(viewModel: SetUpViewModel, onRestore: () -> Unit, onBack: () -> Unit) {
    SecureWindow()
    val context = LocalContext.current
    val title = stringResource(R.string.set_up_title)
    val scope = rememberCoroutineScope()
    val actions = remember(viewModel, context, title) {
        ConfirmedSetUp(viewModel, scope, setUpActs = { viewModel.page.snapshot?.ownStore == true }) { BittensorDeviceAuthenticator.authenticate(context, title) }
    }
    // read again as the person comes back, perhaps from setting one
    var screenLock by remember { mutableStateOf(true) }
    LifecycleResumeEffect(context) {
        screenLock = context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure != false
        onPauseOrDispose {}
    }
    SetUpFrame(viewModel.page.shown(), viewModel.hostState.now(), actions, onBack, screenLock, viewModel.left.shown().orEmpty(), viewModel.restore.shown(), onRestore)
}

/** The page in its frame: what is set up here, the 12 words, and what came of it. */
@Composable
internal fun SetUpFrame(
    ui: SetUpUi?,
    host: SidecarHostState,
    actions: SetUpActions,
    onBack: () -> Unit,
    screenLock: Boolean = true,
    left: List<LeftStorage> = emptyList(),
    restore: RestoreUi? = null,
    onRestore: () -> Unit = {},
) {
    val leftWords = leftStorageWords()
    val read = when {
        ui != null && (ui.stateId != Sdk.SidecarSetUpReading || ui.offline) -> PageRead(KitShown(KitBody.Content))
        // the host's own line for this state leads here
        ui != null || host is SidecarHostState.SetUp -> PageRead(KitShown(KitBody.Skeleton))
        else -> pageReadOf(host)
    }
    // the words go with the page, so leaving asks first. Before the first set-up they count for nothing yet
    var leaving by remember(ui?.stateId) { mutableStateOf(false) }
    val asks = ui != null && ui.stateId == Sdk.SidecarSetUpWords && ui.codeOnly && !leaving
    BackHandler(enabled = asks) { leaving = true }
    KitScreen(title = stringResource(if (ui?.codeOnly == true) R.string.recovery_code else R.string.set_up_title), onBack = { if (asks) leaving = true else onBack() }) {
        val words = pageWords(read, host, empty = "", failed = "")
        KitColumn {
            read(read.shown, words, onRetry = {}, skeletonRows = 1) {
                when {
                    ui == null -> Unit
                    // it stands in place of the set-up, which would write into the same store
                    ui.stateId == Sdk.SidecarSetUpIntro && restore?.begun == true -> begunRestore(restore, onRestore)
                    else -> content(ui, actions, onBack, screenLock, leaving, restoreNeedsCode = restore?.stateId == Sdk.SidecarStorageRestoreNewCode) { leaving = it }
                }
                // one that runs is offered still, and has its Continue above
                if (ui?.stateId == Sdk.SidecarSetUpIntro && restore?.offered == true && !restore.begun) {
                    block("restore") { KitButton(KitAction(stringResource(R.string.storage_restore), onClick = onRestore), KitWeight.Text) }
                }
            }
            if (ui?.stateId == Sdk.SidecarSetUpIntro) leftStorage(left, leftWords, actions::deleteLeft)
        }
    }
}

private fun KitColumnScope.content(
    ui: SetUpUi,
    actions: SetUpActions,
    onBack: () -> Unit,
    screenLock: Boolean,
    leaving: Boolean,
    // a restore ends once there is a new code, whatever the old one opens
    restoreNeedsCode: Boolean,
    onLeaving: (Boolean) -> Unit,
) {
    when (ui.stateId) {
        Sdk.SidecarSetUpReading -> Unit
        Sdk.SidecarSetUpIntro -> {
            line(R.string.set_up_intro)
            if (ui.ownStore) more(R.string.set_up_free_plan)
            // without one nothing asks who holds the device
            if (!screenLock) block("lock") { KitNote(stringResource(R.string.set_up_no_screen_lock)) }
            said(ui)
            block("act") {
                KitButton(
                    // an older sign-in can't, and another press wouldn't mend it
                    if (ui.errorId == Sdk.SidecarSetUpErrorSignIn) signInAgain() else KitAction(stringResource(R.string.set_up_action), onClick = actions::setUp),
                    KitWeight.Primary,
                    fill = true,
                )
            }
        }
        Sdk.SidecarSetUpOwnerFirst -> line(R.string.set_up_owner_first)
        Sdk.SidecarSetUpWords -> {
            line(R.string.set_up_words)
            if (ui.ownStore) more(R.string.recovery_code_free_plan)
            // a member whose code counts at once may be here later than at the first set-up, and that isn't known here
            if (!ui.ownStore && !ui.codeOnly) more(R.string.recovery_code_three_days)
            if (ui.replaces) more(R.string.recovery_code_old_until, "old")
            words(ui)
            said(ui)
            block("act") { WordsActions(ui, actions, onBack, leaving, onLeaving) }
        }
        Sdk.SidecarSetUpOtherFirst -> {
            line(R.string.set_up_other_first)
            block("starter") {
                Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
                    if (ui.starterName.isNotEmpty()) KitNote(stringResource(R.string.set_up_started_by, pageName(ui.starterName)))
                    KitNote(stringResource(R.string.set_up_not_yours))
                }
            }
        }
        Sdk.SidecarSetUpDone -> done(ui, actions, restoreNeedsCode && ui.canCreateCode)
        else -> line(R.string.sidecar_state_setting_up)
    }
    if (ui.offline) block("offline") { KitNote(stringResource(R.string.sidecar_state_no_connection), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    if (ui.ended) block("done") { KitButton(KitAction(stringResource(R.string.done), onClick = onBack), KitWeight.Secondary, fill = true) }
}

private fun KitColumnScope.begunRestore(restore: RestoreUi, onRestore: () -> Unit) {
    line(if (restore.needsPerson) R.string.storage_restore_needs_you else R.string.storage_restore_under_way)
    block("restore") { KitButton(KitAction(stringResource(R.string.continue_txt), onClick = onRestore), KitWeight.Primary, fill = true) }
}

private fun KitColumnScope.done(ui: SetUpUi, actions: SetUpActions, restoreNeedsCode: Boolean) {
    val waits = ui.codeId == Sdk.SidecarSetUpCodeApproval
    line(
        if (restoreNeedsCode) R.string.storage_restore_new_code else when (ui.codeId) {
            Sdk.SidecarSetUpCodeOn -> R.string.recovery_code_active
            Sdk.SidecarSetUpCodeApproval -> R.string.recovery_code_waits
            Sdk.SidecarSetUpCodeUnknown -> R.string.recovery_code_active_unknown
            Sdk.SidecarSetUpCodeOff -> R.string.recovery_code_not_active
            else -> if (ui.ownStore) R.string.only_device_store else R.string.only_device_hosted
        },
    )
    if (0 < ui.codeMadeMs) block("made") { KitNote(stringResource(R.string.recovery_code_made, pageDate(ui.codeMadeMs))) }
    if (ui.replaces) more(if (ui.codeId == Sdk.SidecarSetUpCodeOff) R.string.recovery_code_old_stays else R.string.recovery_code_old_until, "old")
    words(ui)
    said(ui)
    if (!ui.canCreateCode) return
    val first = ui.codeId == Sdk.SidecarSetUpCodeNone
    if (waits) block("replace") { KitNote(stringResource(R.string.recovery_code_waits_replace)) }
    block("act") {
        KitButton(
            KitAction(stringResource(if (first) R.string.recovery_code_create else R.string.recovery_code_create_new), onClick = actions::createCode),
            // with a code that counts, or that an admin still has to approve, there is nothing to do here
            if (!restoreNeedsCode && (waits || ui.codeId == Sdk.SidecarSetUpCodeOn)) KitWeight.Text else KitWeight.Primary,
            fill = true,
        )
    }
}

/** Under the words: that they are written down, or the way on without them, which says first what that costs. */
@Composable
private fun WordsActions(ui: SetUpUi, actions: SetUpActions, onBack: () -> Unit, leaving: Boolean, onLeaving: (Boolean) -> Unit) {
    // each pair of buttons stands where others stood until now, so the second tap of a double one does nothing
    var settled by remember(leaving) { mutableStateOf(false) }
    LaunchedEffect(leaving) {
        delay(SETTLES_MILLIS)
        settled = true
    }
    fun once(act: () -> Unit): () -> Unit = { if (settled) act() }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
        if (!leaving) {
            KitButton(KitAction(stringResource(R.string.set_up_wrote_down), enabled = !ui.offline, onClick = once(actions::wroteDown)), KitWeight.Primary, fill = true)
            KitButton(KitAction(stringResource(R.string.set_up_later), onClick = once { onLeaving(true) }), KitWeight.Text)
            return@Column
        }
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(KitSpace.xs)) {
            for (id in leavingLines(ui)) Text(stringResource(id), style = KitType.body, color = TextPrimary)
        }
        KitButton(KitAction(stringResource(if (ui.codeOnly) R.string.stay else R.string.back), onClick = once { onLeaving(false) }), KitWeight.Primary, fill = true)
        if (ui.codeOnly) {
            KitButton(KitAction(stringResource(R.string.bot_sessions_leave), onClick = once(onBack)), KitWeight.Text)
        } else {
            KitButton(KitAction(stringResource(R.string.set_up_without_words), enabled = !ui.offline, onClick = once(actions::later)), KitWeight.Text)
        }
    }
}

private fun leavingLines(ui: SetUpUi): List<Int> = when {
    !ui.codeOnly -> listOf(R.string.set_up_later_text)
    ui.replaces -> listOf(R.string.recovery_code_leave, R.string.recovery_code_leave_words, R.string.recovery_code_old_stays)
    else -> listOf(R.string.recovery_code_leave, R.string.recovery_code_leave_words)
}

private const val SETTLES_MILLIS = 1_000L

// what the page says now, read out as it changes
private fun KitColumnScope.line(@StringRes id: Int) = block("line") {
    Text(stringResource(id), style = KitType.body, color = TextPrimary, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

private fun KitColumnScope.more(@StringRes id: Int, key: String = "more") = block(key) {
    Text(stringResource(id), style = KitType.body, color = TextPrimary)
}

private fun KitColumnScope.said(ui: SetUpUi) {
    // the line under it says so already
    if (ui.errorId.isEmpty() || ui.errorId == Sdk.SidecarSetUpErrorOffline && ui.offline) return
    block("error") {
        Text(ui.limit?.let { limitText(it) } ?: stringResource(setUpError(ui.errorId)), style = KitType.detail, color = TextDanger, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

private fun KitColumnScope.words(ui: SetUpUi) {
    val words = ui.words?.list ?: return
    block("words") { SetUpWordList(words) }
}

/** The words in their order, down and then across: English words in every language, so from the left. */
@Composable
private fun SetUpWordList(words: List<String>) {
    val columns = if (LocalDensity.current.fontScale < LARGE_TEXT) 2 else 1
    // two digits' width, which grows with the text: the words stay in line
    val numbers = with(LocalDensity.current) { KitType.body.lineHeight.toDp() }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(KitSpace.l)) {
            words.withIndex().chunked((words.size + columns - 1) / columns).forEach { part ->
                Column(Modifier.weight(1f).semantics { isTraversalGroup = true }, Arrangement.spacedBy(KitSpace.s)) {
                    for ((index, word) in part) {
                        Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(KitSpace.s)) {
                            Text("${index + 1}", style = KitType.body, color = TextMuted, textAlign = TextAlign.End, modifier = Modifier.widthIn(min = numbers))
                            Text(word, style = KitType.body, color = TextPrimary)
                        }
                    }
                }
            }
        }
    }
}

private const val LARGE_TEXT = 1.5f

@StringRes
internal fun setUpError(id: String): Int = when (id) {
    Sdk.SidecarSetUpErrorPresence -> R.string.set_up_error_presence
    Sdk.SidecarSetUpErrorOffline -> R.string.sidecar_state_no_connection
    Sdk.SidecarSetUpErrorSignIn -> R.string.set_up_error_sign_in
    else -> R.string.set_up_error_failed
}

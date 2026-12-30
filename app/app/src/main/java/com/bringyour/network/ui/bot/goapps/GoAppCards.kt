package com.bringyour.network.ui.bot.goapps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.DiffText
import com.bringyour.network.ui.bot.programs.FormField
import com.bringyour.network.ui.bot.programs.ReviewText
import com.bringyour.network.ui.bot.programs.untrusted
import com.bringyour.network.ui.bot.programs.workDuration
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAttention
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.KitSkeleton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitCount
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.sdk.Sdk

/**
 * What a running Go app waits for (T74, T75): its name first, then the thing,
 * then the answers. Two answers are a decision, and more are a row each, as a
 * run's own questions are (T1).
 */
@Composable
internal fun GoAppQuestionCard(ui: GoAppUi, question: GoAppQuestion, actions: GoAppActions, links: GoAppLinks, onPublish: () -> Unit) {
    val asks = goAppAsks(ui.name, question)
    val enabled = question.canAnswer && ui.makingId.isEmpty()
    val away = !question.canAnswer && question.approvalId.isEmpty()
    val body = listOfNotNull(
        if (question.deviceName.isEmpty()) null else stringResource(R.string.go_app_asks_on, untrusted(question.deviceName)),
        // what the thing is, where the question doesn't say it
        if (question.publish || question.area.id == Sdk.SidecarGoAppAreaEvs || question.area.id == Sdk.SidecarGoAppAreaMail) null else goAppArea(question.area),
        if (question.approvalId.isEmpty()) null else stringResource(R.string.go_app_publish_left),
        if (away) stringResource(R.string.go_app_asks_offline, untrusted(question.deviceName)) else null,
    ).joinToString("\n").ifEmpty { null }
    val deny = KitAction(
        stringResource(if (question.publish) R.string.go_app_dont_publish else R.string.go_app_dont_allow),
        enabled = enabled,
    ) { actions.answer(question, Sdk.SidecarGoAppAccessDeny) }
    when {
        question.approvalId.isNotEmpty() ->
            KitAttention(asks, actions = listOf(KitAction(stringResource(R.string.bot_thr_review), onClick = links::approvals)), body = body)
        // who may open it, and for how long, is chosen first
        question.publish -> KitAttention(
            asks,
            actions = listOf(KitAction(stringResource(R.string.bot_thr_review), enabled = enabled, onClick = onPublish), deny),
            body = body,
        )
        question.accessIds.size <= 2 -> KitAttention(
            asks,
            actions = question.accessIds.dropLast(1).map { id -> KitAction(goAppAccess(id), enabled = enabled) { actions.answer(question, id) } },
            body = body,
            refuse = deny,
        )
        else -> Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            KitAttention(asks, actions = emptyList(), body = body)
            KitGroup {
                question.accessIds.forEach { id ->
                    KitRow(
                        title = goAppAccess(id),
                        titleLines = KIT_WHOLE,
                        enabled = enabled,
                        end = if (ui.makingId == Sdk.SidecarGoAppDoAnswer && ui.makingKey == question.key) KitEnd.None else KitEnd.Go(),
                        onClick = { actions.answer(question, id) },
                    )
                }
            }
        }
    }
}

/** T75: who may open the address and for how long, and what follows from it over the button that says yes. */
@Composable
internal fun PublishSheet(ui: GoAppUi, question: GoAppQuestion, actions: GoAppActions, onDismiss: () -> Unit) {
    val asked = rememberKitAsked(remember(question) { question.toString() })
    KitSheet(
        title = stringResource(R.string.go_app_publish_title, pageAddress(question.host)),
        onDismiss = onDismiss,
        asked = asked,
        foot = { PublishFoot(ui, question, asked.read, actions, onDismiss) },
    ) { PublishWords(ui, question, actions, onDismiss) }
}

private fun GoAppUi.answers(question: GoAppQuestion) = makingId == Sdk.SidecarGoAppDoAnswer && makingKey == question.key

@Composable
internal fun PublishFoot(ui: GoAppUi, question: GoAppQuestion, read: Boolean, actions: GoAppActions, onDismiss: () -> Unit) {
    val busy = ui.answers(question)
    if (ui.failedId == Sdk.SidecarGoAppDoAnswer) SheetProblem(goAppProblem(ui))
    KitButtonPair(
        secondary = {
            KitButton(
                KitAction(stringResource(R.string.go_app_dont_publish), enabled = question.canAnswer && !busy) {
                    onDismiss()
                    actions.answer(question, Sdk.SidecarGoAppAccessDeny)
                },
                KitWeight.Secondary,
                fill = true,
            )
        },
        primary = {
            KitButton(
                KitAction(stringResource(R.string.go_app_publish), enabled = question.canAnswer && read) { actions.publish(question) },
                KitWeight.Primary,
                fill = true,
                busy = busy,
            )
        },
    )
}

@Composable
internal fun PublishWords(ui: GoAppUi, question: GoAppQuestion, actions: GoAppActions, onDismiss: () -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val enabled = !ui.answers(question)
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        if (question.deviceName.isNotEmpty()) KitNote(stringResource(R.string.go_app_asks_on, untrusted(question.deviceName)))
        KitSectionTitle(stringResource(R.string.go_app_publish_who))
        KitChoice(
            question.audienceIds.map { KitOption(it, goAppAudience(it)) },
            question.audienceId,
            onSelect = { actions.setPublish(question, it, question.durationMillis) },
            busy = !enabled,
        )
        KitSectionTitle(stringResource(R.string.go_app_publish_long))
        KitChoice(
            question.durationsMillis.map { KitOption(it, workDuration(it / 1000, locale)) },
            question.durationMillis,
            onSelect = { actions.setPublish(question, question.audienceId, it) },
            busy = !enabled,
        )
        if (question.endsWithApp) KitNote(stringResource(R.string.go_app_ends_with_app))
        if (question.canRunOn) {
            KitGroup {
                KitRow(
                    title = stringResource(R.string.go_app_run_on),
                    end = KitEnd.Go(),
                    onClick = {
                        onDismiss()
                        actions.openPlaces(true)
                    },
                )
            }
        }
        if (question.strangers) KitNote(stringResource(R.string.go_app_strangers), tone = KitTone.Caution)
    }
}

/** Why the act of this sheet was not done, over its buttons. */
@Composable
private fun SheetProblem(words: String?) {
    if (words != null) KitNote(words, Modifier.padding(bottom = KitSpace.s), KitTone.Danger)
}

/** What it may spend in a day. An empty field is nothing. */
@Composable
internal fun BudgetSheet(ui: GoAppUi, actions: GoAppActions, onDismiss: () -> Unit) {
    var usd by rememberSaveable { mutableStateOf(ui.dayBudgetUsd) }
    var sent by remember { mutableStateOf(false) }
    val busy = ui.makingId == Sdk.SidecarGoAppDoBudget
    val refused = ui.failedId == Sdk.SidecarGoAppDoBudget
    // it closes once the amount is the core's, and stays with the reason where it isn't
    LaunchedEffect(ui.makingId, ui.failedId, ui.dayBudgetNanoUsd) { if (sent && !busy) if (refused) sent = false else onDismiss() }
    KitSheet(
        title = stringResource(R.string.overrun_daily),
        onDismiss = onDismiss,
        foot = {
            if (refused) SheetProblem(goAppProblem(ui))
            KitButton(
                KitAction(stringResource(R.string.save), enabled = ui.makingId.isEmpty() || busy) {
                    sent = true
                    actions.dayBudget(usd)
                },
                KitWeight.Primary,
                fill = true,
                busy = busy,
            )
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
            KitNote(stringResource(R.string.go_app_budget_body, untrusted(ui.name)))
            FormField(
                label = stringResource(R.string.go_app_budget_field),
                value = usd,
                onChange = { usd = it },
                keyboard = KeyboardType.Decimal,
                note = if (refused && ui.errorId == Sdk.SidecarGoAppErrorAmount) stringResource(R.string.go_app_budget_bad) else null,
            )
        }
    }
}

/** What the controller holds open: what a file may do before it runs (T74), where else to run it (T77), and whether the compiler may be downloaded. */
@Composable
internal fun GoAppSheets(ui: GoAppUi, actions: GoAppActions, links: GoAppLinks) {
    if (ui.build.asksTools) ToolsDialog(ui.build, actions)
    ui.review?.let { ReviewSheet(ui, it, actions) }
    ui.places?.let { PlacesSheet(ui, it, actions, links) }
}

/** What the file is able to use at all, and after a rebuild what changed and what of the permissions before it may stay. */
@Composable
private fun ReviewSheet(ui: GoAppUi, review: GoAppReview, actions: GoAppActions) {
    val asked = rememberKitAsked(review.digest)
    KitSheet(
        title = stringResource(R.string.go_app_run_title, untrusted(ui.name)),
        onDismiss = actions::cancelRun,
        asked = asked,
        foot = { ReviewFoot(ui, review, asked.read, actions) },
    ) { ReviewWords(ui, review, actions) }
}

@Composable
internal fun ReviewFoot(ui: GoAppUi, review: GoAppReview, read: Boolean, actions: GoAppActions) {
    val busy = ui.makingId == Sdk.SidecarGoAppDoRun
    if (ui.failedId == Sdk.SidecarGoAppDoRun) SheetProblem(goAppProblem(ui))
    KitButtonPair(
        secondary = {
            KitButton(KitAction(stringResource(R.string.cancel), enabled = !busy, onClick = actions::cancelRun), KitWeight.Secondary, fill = true)
        },
        primary = {
            KitButton(
                KitAction(stringResource(R.string.programs_run), enabled = read) { actions.confirmRun(review.digest) },
                KitWeight.Primary,
                fill = true,
                busy = busy,
            )
        },
    )
}

@Composable
internal fun ReviewWords(ui: GoAppUi, review: GoAppReview, actions: GoAppActions) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        if (review.agentName.isNotEmpty()) KitNote(stringResource(R.string.go_app_agent_built, untrusted(review.agentName)), tone = KitTone.Caution)
        Column(verticalArrangement = Arrangement.spacedBy(KitSpace.s)) {
            KitSectionTitle(stringResource(R.string.go_app_may))
            if (review.areas.isEmpty()) ReviewText(stringResource(R.string.go_app_may_nothing))
            review.areas.forEach { ReviewText(goAppArea(it)) }
        }
        if (review.needsBudget) KitNote(stringResource(R.string.go_app_needs_budget))
        if (review.changes.isNotEmpty()) {
            KitSectionTitle(stringResource(R.string.go_app_changes))
            KitGroup { review.changes.forEach { ChangeRow(it, actions) } }
        }
        if (review.permissions.isNotEmpty()) {
            KitSectionTitle(stringResource(R.string.go_app_allowed_before))
            KitNote(stringResource(R.string.go_app_allowed_before_body))
            KitGroup {
                review.permissions.forEach { permission ->
                    val (thing, allows) = goAppPermission(permission)
                    KitRow(
                        title = thing,
                        supporting = allows,
                        end = KitEnd.Switch(permission.kept, onChange = { actions.keepPermission(permission.key, it) }, busy = ui.makingId.isNotEmpty()),
                    )
                }
            }
        }
    }
}

/** A file of the source that changed: how much of it, and its lines once it is opened. */
@Composable
private fun ChangeRow(change: GoAppChange, actions: GoAppActions) {
    val open = change.lines != null
    Column(Modifier.fillMaxWidth()) {
        KitRow(
            title = untrusted(change.path),
            supporting = kitFacts(
                stringResource(
                    when (change.kindId) {
                        Sdk.SidecarGoAppChangeAdded -> R.string.programs_diff_added
                        Sdk.SidecarGoAppChangeRemoved -> R.string.programs_diff_removed
                        else -> R.string.go_app_changed
                    },
                ),
                if (change.addedCount == 0L) null else "+" + kitCount(change.addedCount),
                if (change.removedCount == 0L) null else "−" + kitCount(change.removedCount),
            ),
            end = KitEnd.Go(),
            onClick = { actions.openChange(change.path, !open) },
        )
        change.lines?.let { DiffText(it) }
    }
}

/** T77: the person's computers that run ur, and their enclaves. One yes covers the run there and its addresses. */
@Composable
private fun PlacesSheet(ui: GoAppUi, places: GoAppPlaces, actions: GoAppActions, links: GoAppLinks) {
    val picked = places.places.firstOrNull { it.picked }
    val asked = rememberKitAsked(remember(places.digest, picked, places.review?.digest) { listOf(places.digest, picked?.deviceId.orEmpty(), places.review?.digest.orEmpty()).joinToString("\n") })
    KitSheet(
        title = goAppRunsOn(places.runsHere),
        onDismiss = { actions.openPlaces(false) },
        asked = asked,
        foot = if (places.places.isEmpty()) null else ({ PlacesFoot(ui, places, asked.read, actions) }),
    ) { PlacesWords(ui, places, actions, links) }
}

@Composable
internal fun PlacesFoot(ui: GoAppUi, places: GoAppPlaces, read: Boolean, actions: GoAppActions) {
    val picked = places.places.firstOrNull { it.picked }
    if (ui.failedId == Sdk.SidecarGoAppDoRunOn) SheetProblem(goAppProblem(ui))
    KitButton(
        KitAction(
            if (picked == null) goAppRunsOn(places.runsHere) else stringResource(R.string.go_app_run_on_start, untrusted(picked.deviceName)),
            enabled = places.canRunOn && read,
        ) { picked?.let { actions.runOn(it.deviceId, places.digest) } },
        KitWeight.Primary,
        fill = true,
        busy = ui.startingDeviceId.isNotEmpty(),
    )
}

@Composable
internal fun PlacesWords(ui: GoAppUi, places: GoAppPlaces, actions: GoAppActions, links: GoAppLinks) {
    val picked = places.places.firstOrNull { it.picked }
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        when (places.read.shown.body) {
            KitBody.Skeleton -> KitSkeleton(3)
            KitBody.Empty -> KitMessage(stringResource(R.string.go_app_run_on_none))
            KitBody.Content -> PlaceRows(places, enabled = ui.startingDeviceId.isEmpty(), actions)
            else -> KitMessage(
                stringResource(R.string.go_app_run_on_failed),
                action = if (places.read.shown.retry) KitAction(stringResource(R.string.retry), onClick = actions::refresh) else null,
            )
        }
        if (places.places.isNotEmpty() && places.hosts.isNotEmpty()) KitNote(stringResource(R.string.go_app_run_on_hosts, goAppNames(places.hosts)))
        if (places.dataHere && picked != null) {
            KitNote(stringResource(R.string.go_app_data_here, untrusted(picked.deviceName)))
            if (places.canMoveData) KitButton(KitAction(stringResource(R.string.storage_move_title), onClick = links::moveStorage), KitWeight.Text)
        }
        // the file has never run: the yes under all of this is the yes to what it may do, too
        places.review?.let { ReviewWords(ui, it, actions) }
    }
}

@Composable
private fun PlaceRows(places: GoAppPlaces, enabled: Boolean, actions: GoAppActions) {
    KitGroup {
        places.places.forEach { place ->
            KitRow(
                title = untrusted(place.deviceName),
                titleLines = KIT_WHOLE,
                supporting = kitFacts(
                    if (place.enclave) stringResource(R.string.programs_place_enclave) else null,
                    if (place.running) stringResource(R.string.go_app_runs_there) else null,
                ),
                end = when {
                    !place.online -> KitEnd.Status(KitDot.Offline, stringResource(R.string.program_status_offline))
                    place.running -> KitEnd.None
                    else -> KitEnd.Choice(place.picked)
                },
                enabled = enabled && place.canPick,
                onClick = { actions.pickPlace(place.deviceId) },
            )
        }
    }
}

/** The file's Go has a known hole. Rebuild is on the card where this phone can build. */
@Composable
internal fun GoAppHoleCard(ui: GoAppUi, actions: GoAppActions) {
    val rebuild = KitAction(stringResource(R.string.go_app_rebuild), enabled = ui.canBuild, onClick = actions::build)
    KitAttention(stringResource(R.string.go_app_hole), actions = if (ui.build.cannotBuildId.isEmpty()) listOf(rebuild) else emptyList())
}

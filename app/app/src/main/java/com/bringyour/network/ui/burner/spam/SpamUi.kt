package com.bringyour.network.ui.burner.spam

import androidx.compose.runtime.Immutable
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailSpamSnapshot
import com.bringyour.sdk.SidecarMailSpamViewController

/** What reads new mail for spam and who is told of it, the same on all of the person's devices (sdk, sidecar_mail_spam_view_controller.go). */
@Immutable
internal data class SpamUi(
    val read: PageRead,
    // the filter alone first
    val choices: List<SpamChoice> = emptyList(),
    // "" for the filter alone
    val chosenName: String = "",
    // the model that was asked for last and why it wasn't chosen, "" for none
    val refusedModelId: String = "",
    val refusedId: String = "",
    // what to accept first, for Sdk.SidecarMailSpamDisclosure
    val disclosureId: String = "",
    // false on a device that reads its mail through its network's receiver, where the switches are
    val hasReports: Boolean = false,
    val reports: Boolean = false,
    // nothing goes out before the person has read what a report sends
    val reportsWait: Boolean = false,
    val providerReports: Boolean = false,
    val canSetReports: Boolean = false,
    // an Sdk.SidecarMailSpamError*
    val errorId: String = "",
)

@Immutable
internal data class SpamChoice(
    val id: String,
    // an Sdk.SidecarMailSpamKind*: where it runs, and who reads what it gets
    val kindId: String,
    val modelName: String = "",
    val providerName: String = "",
    val tierId: String = "",
    val selected: Boolean = false,
    val canChoose: Boolean = false,
    val working: Boolean = false,
    val notHereId: String = "",
    val canGetModel: Boolean = false,
)

internal fun mailSpamController(controller: SidecarMailSpamViewController) = object : KitController<SidecarMailSpamSnapshot, SpamUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarMailSpamSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarMailSpamSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarMailSpamSnapshot, previous: SpamUi?) = SpamUi(
        read = snapshot.read.toPage(),
        choices = sdkValues(snapshot.choices.len(), snapshot.choices::get) {
            SpamChoice(it.id, it.kindId, it.modelName, it.providerName, it.tierId, it.selected, it.canChoose, it.working, it.notHereId, it.canGetModel)
        },
        chosenName = snapshot.chosenName,
        refusedModelId = snapshot.refusedModelId,
        refusedId = snapshot.refusedId,
        disclosureId = snapshot.disclosureId,
        hasReports = snapshot.hasReports,
        reports = snapshot.reports,
        reportsWait = snapshot.reportsWait,
        providerReports = snapshot.providerReports,
        canSetReports = snapshot.canSetReports,
        errorId = snapshot.errorId,
    )
}

/** Why a model doesn't answer here or wasn't chosen, null for nothing. */
internal fun spamWhy(id: String): Int? = when (id) {
    "" -> null
    Sdk.SidecarMailSpamNoModel -> R.string.burner_spam_why_no_model
    Sdk.SidecarMailSpamModelNotReady -> R.string.burner_spam_why_model_not_ready
    Sdk.SidecarMailSpamModelUnread -> R.string.burner_rule_model_unread
    Sdk.SidecarMailSpamDisclosure -> R.string.burner_spam_why_disclosure
    Sdk.SidecarMailSpamNoBalance -> R.string.burner_spam_why_no_balance
    Sdk.SidecarMailSpamNotAllowed -> R.string.burner_spam_why_not_allowed
    Sdk.SidecarMailSpamDayLimit -> R.string.burner_spam_why_day_limit
    // the same for a reason that this build doesn't know: it doesn't answer now
    else -> R.string.burner_spam_why_not_reached
}

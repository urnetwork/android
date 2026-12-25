package com.bringyour.network.ui.burner.rules

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitMore
import com.bringyour.network.ui.kit.KitRowValue
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitMore
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailRule
import com.bringyour.sdk.SidecarMailRulePreview
import com.bringyour.sdk.SidecarMailRulesSnapshot
import com.bringyour.sdk.SidecarMailRulesViewController

/** What a model on this device does with the person's mail by itself (DESIGN-THIRD-PASS entry 5 part C; sdk, sidecar_mail_rules_view_controller.go). */
@Immutable
internal data class RulesUi(
    val read: PageRead,
    val rules: List<MailRuleUi> = emptyList(),
    // what a rule would do, before it is turned on; null while none is asked about
    val preview: MailRulePreviewUi? = null,
    val errorId: String = "",
)

@Immutable
internal data class MailRuleUi(
    // an Sdk.SidecarMailRule*
    val id: String,
    val on: Boolean = false,
    val canTurnOn: Boolean = false,
    val canTurnOff: Boolean = false,
    // why it doesn't run on this device, on or off; "" where it does
    val notHereId: String = "",
    val canGetModel: Boolean = false,
    val working: Boolean = false,
    val doneCount: Int = 0,
    val todayCount: Int = 0,
    val lastRunMillis: Long = 0,
    // its fixed limits: how many unopened messages in how many days, and how many lists a day
    val messageMinCount: Int = 0,
    val windowDays: Int = 0,
    val dayMaxCount: Int = 0,
)

@Immutable
internal data class MailRulePreviewUi(
    val ruleId: String,
    // what Turn on names
    val version: Long = 0,
    val read: PageRead,
    val rows: List<MailRuleSenderUi> = emptyList(),
    val more: KitMore = KitMore.End,
    val leaveCount: Int = 0,
    val todayCount: Int = 0,
    // how far the model is with reading them
    val checkedCount: Int = 0,
    val toCheckCount: Int = 0,
    val canTurnOn: Boolean = false,
    val working: Boolean = false,
)

/** A list that the rule would leave. It is about someone's mail, so it is never printed. */
@Immutable
internal data class MailRuleSenderUi(
    override val key: String,
    val name: String,
    val address: String = "",
    val messageCount: Int = 0,
    val lastMillis: Long = 0,
    // false where the person took it out, for good
    val leave: Boolean = true,
) : KitRowValue {
    override fun toString() = "MailRuleSenderUi"
}

internal fun mailRulesController(controller: SidecarMailRulesViewController) =
    object : KitController<SidecarMailRulesSnapshot, RulesUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailRulesSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarMailRulesSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarMailRulesSnapshot, previous: RulesUi?) = RulesUi(
            read = snapshot.read.toPage(),
            rules = sdkValues(snapshot.rules.len(), snapshot.rules::get, ::ruleUi),
            preview = snapshot.preview?.let { previewUi(it, previous?.preview) },
            errorId = snapshot.errorId,
        )
    }

private fun ruleUi(rule: SidecarMailRule) = MailRuleUi(
    id = rule.id,
    on = rule.on,
    canTurnOn = rule.canTurnOn,
    canTurnOff = rule.canTurnOff,
    notHereId = rule.notHereId,
    canGetModel = rule.canGetModel,
    working = rule.working,
    doneCount = rule.doneCount.toInt(),
    todayCount = rule.todayCount.toInt(),
    lastRunMillis = rule.lastRunMillis,
    messageMinCount = rule.messageMinCount.toInt(),
    windowDays = rule.windowDays.toInt(),
    dayMaxCount = rule.dayMaxCount.toInt(),
)

private fun previewUi(preview: SidecarMailRulePreview, previous: MailRulePreviewUi?) = MailRulePreviewUi(
    ruleId = preview.ruleId,
    version = preview.version,
    read = preview.read.toPage(),
    rows = preview.list.rows(previous?.rows, preview.rows::get) {
        MailRuleSenderUi(it.key, it.name, it.address, it.messageCount.toInt(), it.lastMillis, it.leave)
    },
    more = kitMore(preview.list.hasOlder, preview.list.older),
    leaveCount = preview.leaveCount.toInt(),
    todayCount = preview.todayCount.toInt(),
    checkedCount = preview.checkedCount.toInt(),
    toCheckCount = preview.toCheckCount.toInt(),
    canTurnOn = preview.canTurnOn,
    working = preview.working,
)

/** The name of a rule, which the message it was used on names too. Null for one this build doesn't know. */
@StringRes
internal fun mailRuleName(ruleId: String): Int? = when (ruleId) {
    Sdk.SidecarMailRuleUnopenedLists -> R.string.burner_rule_unopened_lists
    else -> null
}

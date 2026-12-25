package com.bringyour.network.ui.bot.models

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarNoModel

/** A person who has no model: why URnetwork offers none, and what gives them one. It is a state and no error. */
@Immutable
internal data class NoModelUi(
    // an Sdk.SidecarNoModel* value
    val whyId: String,
    // in the order to show them, and only what this phone can offer now
    val ways: List<NoModelWayUi> = emptyList(),
)

@Immutable
internal data class NoModelWayUi(
    // an Sdk.SidecarNoModelWay* value
    val wayId: String,
    // the model to download, by its row's key and by its title, "" for another way
    val model: String = "",
    val modelName: String = "",
    val byteCount: Long = 0,
    // a part of it is on this phone already
    val started: Boolean = false,
)

internal fun noModelUi(state: SidecarNoModel?): NoModelUi? = state?.let { none ->
    NoModelUi(none.whyId, sdkValues(none.ways.len(), none.ways::get) { NoModelWayUi(it.wayId, it.model, it.modelName, it.byteCount, it.started) })
}

internal fun noModelWords(whyId: String): Int = when (whyId) {
    Sdk.SidecarNoModelNoneYet -> R.string.model_none_yet
    Sdk.SidecarNoModelNetworkRules -> R.string.model_none_network_rules
    Sdk.SidecarNoModelOwnSettings -> R.string.model_none_own_settings
    else -> R.string.model_none_unread
}

/** Why the person has no model, and under [heading] each of [ways], drawn by [row]. */
internal fun KitColumnScope.noModel(none: NoModelUi, heading: String, ways: List<NoModelWayUi>, row: @Composable (NoModelWayUi) -> Unit) {
    block("no model") { KitMessage(stringResource(noModelWords(none.whyId)), inCard = true) }
    if (ways.isEmpty()) return
    title(heading, "ways")
    group("ways of a model") { ways.forEach { row(it) } }
}

/** One way to a model: [act] is what it does here, [onOpen] the page it leads to. */
@Composable
internal fun NoModelWayRow(way: NoModelWayUi, act: KitAction? = null, onOpen: (() -> Unit)? = null) {
    val words = when (way.wayId) {
        Sdk.SidecarNoModelWayDownload -> R.string.model_none_download
        Sdk.SidecarNoModelWayPlans -> R.string.model_none_plans
        Sdk.SidecarNoModelWayComputer -> R.string.model_none_computer
        else -> return
    }
    KitRow(
        title = stringResource(words),
        supporting = kitFacts(
            way.modelName.ifEmpty { null },
            if (way.byteCount == 0L) null else modelsSize(way.byteCount, LocalConfiguration.current.locales[0]),
        ),
        titleLines = KIT_WHOLE,
        end = if (act != null) KitEnd.Act(act) else KitEnd.Go(),
        onClick = onOpen,
    )
}

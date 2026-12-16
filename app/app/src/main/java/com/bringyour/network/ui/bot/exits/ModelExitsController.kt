package com.bringyour.network.ui.bot.exits

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.network.ui.bot.botSanitize
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/*
 * T24's seam (DESIGN-UI T24, DESIGN-COMPUTE §30.8): the ways this device may
 * choose for its remote model calls, and the person's choice, in the app's
 * own types, so the state machine and its tests load nothing of the sdk.
 */

/** The ways the sdk lists for this device, or none yet. */
internal sealed interface ModelExitsList {
    // the sdk lists no ways on this app yet (AN-132): the sheet shows the saved way and a coming row
    data object Coming : ModelExitsList

    data class Ready(val choices: List<ModelExitChoice>) : ModelExitsList
}

/** ModelEgresses() and the choice for T24. Each call answers once, on a worker thread. */
internal interface ModelExitsController {
    fun choices(answer: (BotRead<ModelExitsList>) -> Unit)

    /** The person's own act: where scope's calls leave, scope a provider or ModelExits.DEFAULT. */
    fun choose(scope: String, exit: ModelExit, answer: (BotRead<Unit>) -> Unit)

    fun close()
}

/**
 * T24 while the sdk lists no ways (AN-132): its list is Coming, so the sheet
 * offers nothing to take, and a choice is refused here without reaching the
 * sdk, since the app cannot tell which ways the network's policy and this
 * device allow. The saved way still shows, from the models key.
 */
internal class ComingModelExitsController : ModelExitsController {
    override fun choices(answer: (BotRead<ModelExitsList>) -> Unit) = answer(BotRead.Ok(ModelExitsList.Coming))

    override fun choose(scope: String, exit: ModelExit, answer: (BotRead<Unit>) -> Unit) = answer(BotRead.Failed(""))

    override fun close() = Unit
}

/*
 * The JSON of the ways' list as the core's daemon answers models.egresses
 * (sidecar/infer_daemon.go's DaemonModelsEgressesReply over
 * models_egress.go's ModelEgressChoice), the shape AN-132 asks the sdk's
 * ModelEgresses() to answer on both backends.
 */
internal object ModelExitsJson {
    fun choices(json: String): List<ModelExitChoice> =
        SidecarJson.decodeFromString<ChoicesJson>(json).choices.filter { it.egress.isNotEmpty() }.map { choice ->
            ModelExitChoice(
                exit = modelExitOf(choice.egress),
                addressKind = choice.addressKind,
                refusal = modelExitRefusalOf(choice.refusedBy),
                refusalText = botSanitize(choice.refusal),
            )
        }
}

@Serializable
private data class ChoiceJson(
    val egress: String = "",
    @SerialName("address_kind") val addressKind: String = "",
    @SerialName("refused_by") val refusedBy: String = "",
    val refusal: String = "",
)

@Serializable
private data class ChoicesJson(val choices: List<ChoiceJson> = listOf())

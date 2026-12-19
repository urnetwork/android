package com.bringyour.network.ui.bot.review

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotRead
import com.bringyour.network.ui.bot.botSanitize
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/** T69 belongs to one member, optionally narrowed to a named agent or a program. */
internal data class DeliveryReviewTarget(val agent: String = "", val program: String = "") {
    init {
        require(agent.isEmpty() || program.isEmpty())
    }
}

@Serializable
internal data class DeliveryChoice(val model: String, val on: Boolean) {
    fun checked(): DeliveryChoice = apply {
        require(model.isNotBlank() && model == botSanitize(model) && model.none { it.isWhitespace() })
        require(model != "none")
    }

    val key: String get() = if (on) model else "none"
}

@Serializable
private data class DeliveryPreferences(
    @SerialName("default") val unattended: DeliveryChoice,
    val agents: Map<String, DeliveryChoice>,
)

@Serializable
internal data class DeliveryDisclosure(
    val id: String,
    val version: Long,
    val label: String,
    val model: String,
)

/** Quote from the verified member session. Its digest never comes from text typed by the user. */
@Serializable
internal data class DeliveryQuote(
    val choice: DeliveryChoice,
    val quote: String,
    val summary: String,
    @SerialName("worst_case_nano_usd") val worstCaseNanoUsd: ULong,
    val disclosure: DeliveryDisclosure? = null,
    val template: Boolean = false,
)

/** Old daemons that answer without a choice, price or quote cannot turn the switch off. */
internal object DeliveryJson {
    fun choice(raw: String, target: DeliveryReviewTarget): DeliveryChoice? {
        require(target.program.isEmpty())
        val preferences = SidecarJson.decodeFromString<DeliveryPreferences>(raw)
        return if (target.agent.isEmpty()) {
            preferences.unattended.checked()
        } else {
            preferences.agents[target.agent]?.checked()
        }
    }

    fun preview(raw: String, key: String, template: Boolean = false): DeliveryQuote {
        val view = SidecarJson.decodeFromString<DeliveryQuote>(raw)
        require(view.template == template && view.choice.checked().key == key)
        require(view.quote.length == 64 && view.quote.all { it in '0'..'9' || it in 'a'..'f' })
        require(view.summary.isNotBlank() && view.summary == botSanitize(view.summary))
        if (key == "auto" || key == "none") require(view.disclosure == null)
        view.disclosure?.let { disclosure ->
            require(disclosure.model == key && disclosure.id.isNotBlank() && disclosure.label.isNotBlank())
            require(disclosure.version in 1..4294967295L)
        }
        return view
    }
}

/** A setup may supply a signed program choice, the settings tab reads the member default. */
internal interface DeliveryController {
    fun current(target: DeliveryReviewTarget, answer: (BotRead<DeliveryChoice?>) -> Unit)
    fun preview(target: DeliveryReviewTarget, model: String, answer: (BotRead<DeliveryQuote>) -> Unit)
    fun save(target: DeliveryReviewTarget, review: DeliveryQuote, answer: (BotRead<Unit>) -> Unit)
}

internal data class DeliveryReviewUi(
    val current: DeliveryChoice? = null,
    val reading: Boolean = false,
    val failed: Boolean = false,
    val choosing: Boolean = false,
    val pending: DeliveryQuote? = null,
)

/** Losing the page, account or current Harness invalidates the quote and every pending completion. */
internal class DeliveryReviewModel(
    private val target: DeliveryReviewTarget,
    private val onConfirmed: (DeliveryQuote) -> Unit = {},
    private val post: (() -> Unit) -> Unit,
) {
    var ui by mutableStateOf(DeliveryReviewUi())
        private set

    private var controller: DeliveryController? = null
    private var epoch = 0L
    private var visible = false

    fun bind(next: DeliveryController?) {
        if (next === controller) return
        controller = next
        refresh()
    }

    fun visible(now: Boolean) {
        if (visible == now) return
        visible = now
        refresh()
    }

    fun refresh() {
        val generation = ++epoch
        ui = DeliveryReviewUi()
        if (!visible) return
        val active = controller
        if (active == null) {
            ui = DeliveryReviewUi(failed = true)
            return
        }
        ui = DeliveryReviewUi(reading = true)
        active.current(target) { result ->
            post {
                if (generation == epoch) {
                    ui = when (result) {
                        is BotRead.Ok -> DeliveryReviewUi(current = result.value)
                        is BotRead.Failed -> DeliveryReviewUi(failed = true)
                    }
                }
            }
        }
    }

    fun choose() {
        if (visible && controller != null && !ui.reading && !ui.failed && ui.pending == null) {
            ui = ui.copy(choosing = true)
        }
    }

    fun cancel() {
        if (!ui.reading) ui = ui.copy(choosing = false, pending = null)
    }

    fun preview(model: String) {
        val active = controller ?: return
        if (!ui.choosing || ui.reading || !visible || model.isBlank()) return
        val generation = ++epoch
        ui = ui.copy(choosing = false, reading = true)
        active.preview(target, model) { result ->
            post {
                if (generation == epoch) {
                    val view = (result as? BotRead.Ok)?.value
                    ui = if (view == null || view.choice.key != model) {
                        DeliveryReviewUi(failed = true)
                    } else {
                        ui.copy(reading = false, pending = view)
                    }
                }
            }
        }
    }

    fun confirm(shown: DeliveryQuote) {
        val active = controller ?: return
        if (!visible || ui.reading || ui.pending !== shown) return
        val generation = ++epoch
        ui = ui.copy(pending = null, reading = true)
        active.save(target, shown) { result ->
            post {
                if (generation == epoch) {
                    if (result is BotRead.Ok) {
                        refresh()
                        onConfirmed(shown)
                    } else {
                        ui = DeliveryReviewUi(failed = true)
                    }
                }
            }
        }
    }
}

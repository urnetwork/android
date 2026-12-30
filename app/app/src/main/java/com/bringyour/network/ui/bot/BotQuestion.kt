package com.bringyour.network.ui.bot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.components.URTextInput
import com.bringyour.network.ui.kit.KIT_WHOLE
import com.bringyour.network.ui.kit.KitCode
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.SidecarRunQuestionPartList

/** One thing a run asks (SidecarRunQuestionPart). An agent's words, but [other]. */
@Immutable
internal data class BotQuestionPart(
    val header: String,
    val question: String,
    // more than one can be chosen
    val multiple: Boolean = false,
    val options: List<BotQuestionOption> = emptyList(),
    // the person answers in their own words
    val otherChosen: Boolean = false,
    val other: String = "",
)

/** One suggested answer. [option] names it to the controller. */
@Immutable
internal data class BotQuestionOption(
    val option: Int,
    val label: String,
    val about: String = "",
    val preview: String = "",
    val recommended: Boolean = false,
    val chosen: Boolean = false,
)

internal fun botQuestionParts(parts: SidecarRunQuestionPartList): List<BotQuestionPart> =
    sdkValues(parts.len(), parts::get) { part ->
        val options = part.options
        BotQuestionPart(
            header = part.header,
            question = part.question,
            multiple = part.multiple,
            options = sdkValues(options.len(), options::get) {
                BotQuestionOption(it.option.toInt(), it.label, it.description, it.preview, it.recommended, it.chosen)
            },
            otherChosen = part.otherChosen,
            other = part.other,
        )
    }

/**
 * What a question's card has to choose from (T32, and a question left open
 * in T35): each part with its suggested answers, and under them the person's
 * own words. What is chosen is the controller's, which [onChoose] and
 * [onOther] tell.
 */
@Composable
internal fun BotQuestionParts(
    parts: List<BotQuestionPart>,
    enabled: Boolean,
    onChoose: (part: Int, option: Int, chosen: Boolean) -> Unit,
    onOther: (part: Int, chosen: Boolean, text: String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(KitSpace.m)) {
        parts.forEachIndexed { index, part ->
            Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
                if (part.header.isNotEmpty()) Text(part.header, style = KitType.detail, color = TextMuted)
                Text(part.question, style = KitType.body, color = TextPrimary, modifier = Modifier.semantics { heading() })
            }
            if (part.options.isNotEmpty()) {
                val recommended = stringResource(R.string.plan_recommended)
                KitGroup {
                    part.options.forEach { option ->
                        KitRow(
                            title = option.label,
                            titleLines = KIT_WHOLE,
                            supporting = kitFacts(recommended.takeIf { option.recommended }, option.about),
                            // it is off only while the answer is sent
                            end = KitEnd.Choice(option.chosen, busy = !enabled, toggles = part.multiple),
                            onClick = { onChoose(index, option.option, !(option.chosen && part.multiple)) },
                        )
                        if (option.preview.isNotEmpty()) {
                            KitCode(option.preview, Modifier.padding(start = KitSpace.edge, end = KitSpace.edge, bottom = KitSpace.m), words = true)
                        }
                    }
                }
            }
            BotAnswerField(
                text = part.other,
                label = stringResource(if (part.options.isEmpty()) R.string.bot_thr_reply else R.string.plan_other),
                enabled = enabled,
                onChange = { onOther(index, it.isNotEmpty(), it) },
            )
        }
    }
}

/** A field for an answer. [text] is the controller's, which follows what is typed: only a text that didn't come from here replaces it. */
@Composable
internal fun BotAnswerField(text: String, label: String, enabled: Boolean, onChange: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    var told by remember { mutableStateOf(text) }
    if (text != told && value.text != text) {
        told = text
        // cleared, or restored
        if (text.isEmpty() || value.text.isEmpty()) value = TextFieldValue(text, TextRange(text.length))
    }
    URTextInput(
        value = value,
        onValueChange = {
            val changed = it.text != value.text
            value = it
            if (changed) {
                told = it.text
                onChange(it.text)
            }
        },
        label = label,
        enabled = enabled,
        maxLines = 6,
        modifier = Modifier.fillMaxWidth(),
    )
}

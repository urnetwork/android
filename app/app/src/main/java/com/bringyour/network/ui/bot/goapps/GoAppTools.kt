package com.bringyour.network.ui.bot.goapps

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.programs.bytes
import com.bringyour.network.ui.components.DialogColor
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.components.LocalWindowLayout
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitAskedWords
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitButtonPair
import com.bringyour.network.ui.kit.KitFrame
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSurface
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.rememberKitAsked
import com.bringyour.network.ui.theme.TextPrimary

/**
 * Asks before the Go compiler is downloaded, each time a build needs it and it
 * isn't here. F-Droid's Inclusion Policy sets how: the person reads that
 * F-Droid doesn't check the download, and No is as easy as Yes. So the two
 * buttons look the same, and neither has the focus.
 */
@Composable
internal fun ToolsDialog(build: GoAppBuild, actions: GoAppActions) {
    FoldSafeBasicAlertDialog(onDismissRequest = actions::dismissTools) { ToolsQuestion(build, actions) }
}

/** The dialog's inside, apart for a picture. */
@Composable
internal fun ToolsQuestion(build: GoAppBuild, actions: GoAppActions) {
    val size = bytes(build.toolsByteCount)
    val title = stringResource(R.string.go_app_tools_title)
    val body = stringResource(if (build.toolsOutsideStore) R.string.go_app_tools_outside else R.string.go_app_tools_first, size)
    val asked = rememberKitAsked(title + "\n" + body)
    KitFrame(KitSurface.Sheet) {
        Column(Modifier.widthIn(max = KitSpace.dialogWidth).fillMaxWidth().padding(KitSpace.dialog(LocalWindowLayout.current.widthDp))) {
            KitAskedWords(asked, DialogColor, Modifier.weight(1f, fill = false), gap = 0.dp) {
                KitText(title, KitType.heading, TextPrimary, Modifier.semantics { heading() })
                KitText(body, KitType.body, TextPrimary, Modifier.padding(vertical = KitSpace.s))
            }
            KitButtonPair(
                Modifier.padding(top = KitSpace.s),
                secondary = { KitButton(KitAction(stringResource(R.string.not_now), onClick = actions::dismissTools), KitWeight.Secondary, fill = true) },
                primary = {
                    KitButton(
                        KitAction(stringResource(R.string.models_pull), enabled = asked.read) { actions.allowTools(build.toolsByteCount) },
                        KitWeight.Secondary,
                        fill = true,
                    )
                },
            )
        }
    }
}

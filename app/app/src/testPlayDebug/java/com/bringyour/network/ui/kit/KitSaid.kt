package com.bringyour.network.ui.kit

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText

/** What says [text] to a screen reader: words of its own, a bar's, or the state it is in, as [KitProgressLines] has what it does now. */
internal fun kitSaid(text: String): SemanticsMatcher = hasText(text, substring = true) or hasContentDescription(text, substring = true) or
    SemanticsMatcher("is in the state '$text'") { text in it.config.getOrNull(SemanticsProperties.StateDescription).orEmpty() }

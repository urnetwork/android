package com.bringyour.network.ui.kit

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bringyour.network.ui.components.referral.rememberReducedMotion
import com.bringyour.network.ui.theme.Amber
import com.bringyour.network.ui.theme.BlueLight
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.Green
import com.bringyour.network.ui.theme.MainTintedBackgroundBase
import com.bringyour.network.ui.theme.PanelBackground
import com.bringyour.network.ui.theme.SheetCardBackground
import com.bringyour.network.ui.theme.SheetPanelBackground
import com.bringyour.network.ui.theme.TextDanger
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.gravityCondensedFamily
import com.bringyour.network.ui.theme.gravityFamily
import com.bringyour.network.ui.theme.ppNeueBitBold
import com.bringyour.network.ui.theme.ppNeueMontreal

/*
 * The kit: the few parts the sidecar's screens are made of (Burner, Bot, the
 * sidecar's part of Account, Support's conversation), the same in every app
 * (sidecar plan/UI-KIT.md). The names here are its measures. A screen writes
 * no size, radius, duration or color of its own: it takes a part, or a name
 * from this file or from the theme's roles (ui/theme/Color.kt).
 *
 * They are the shipped app's own look, named: the top bar's title, Account's
 * card, its 16sp rows over 14sp muted labels, and the 12dp corners of its
 * cards and buttons. The shipped screens do not read this file.
 */

/**
 * The type, one style for each use. None carries a color: a part gives its
 * own. Every style names the app's face, so none falls back to the system's
 * as Material's label and title styles do.
 */
internal object KitType {
    /** The page's name in its bar. */
    val title = TextStyle(fontFamily = ppNeueBitBold, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 24.sp)

    /** The name of a tab's first page, a sheet or a dialog. */
    val heading = TextStyle(fontFamily = gravityFamily, fontWeight = FontWeight.Black, fontSize = 24.sp, lineHeight = 32.sp)

    /** The one number a page is about, such as a balance. */
    val figure = TextStyle(fontFamily = gravityCondensedFamily, fontWeight = FontWeight.Medium, fontSize = 32.sp, lineHeight = 32.sp)

    /** What a person reads and taps: a row's title, a message, an action. */
    val body = TextStyle(fontFamily = ppNeueMontreal, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp)

    /** What supports it: a row's second line, a section's name, a state, a note. */
    val detail = TextStyle(fontFamily = ppNeueMontreal, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp)

    /** The least: a chip, a chart's labels. */
    val caption = TextStyle(fontFamily = ppNeueMontreal, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp)

    /** The one step up in weight: an unread row, a name to check, and what a document marks as bold. */
    val strong = FontWeight.Bold

    /** A filled or outlined button's words, as every button of the app has them (URButton's buttonTextStyle). */
    val button = TextStyle(fontFamily = ppNeueBitBold, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 24.sp)

    /** Commands, paths and keys, to type or to copy (mmm/DESIGNSTYLE.md "Code": 15 on 24). */
    val code = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 24.sp)
    /** A command, a path, an address or a program's output: left to right in every language, whatever letters it begins with. */
    val command = code.copy(textDirection = TextDirection.Ltr)
}

/** The spacing: multiples of 4. */
internal object KitSpace {
    val none = 0.dp
    val hairline = 1.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** From the pane's edge to its content, and from a card's edge to its rows' text. */
    val edge = l

    /** From a dialog's edge to its content, by the window's width. */
    fun dialog(windowWidthDp: Float): Dp = if (windowWidthDp < 600f) l else xl

    /** The most a dialog is wide. */
    val dialogWidth = 440.dp

    /** The least a control takes, to touch. */
    val target = 48.dp

    /** A row's least height. */
    val row = 56.dp

    /** A row's icon, and the most its avatar may be. */
    val icon = 24.dp
    // the box of a check box and the thumb of a slider
    val mark = 20.dp
    val avatar = 40.dp

    /** The status dot. */
    val dot = 8.dp

    /** The progress bar's thickness, and the gap between its segments. */
    val track = 6.dp
    val segment = 2.dp

    internal fun gap(gap: KitGap): Dp = when (gap) {
        KitGap.None -> none
        KitGap.Tight -> s
        KitGap.Block -> l
        KitGap.Section -> xl
    }
}

/** The three radii. */
internal object KitShape {
    /** Cards, buttons and the cards of dialogs: 12dp. */
    val group = RoundedCornerShape(12.dp)

    /** What sits on a card: chips, a code block, a focused control: 8dp. */
    val small = RoundedCornerShape(8.dp)

    /** A chosen segment in a segmented control's track: 4 inside its 8. */
    val inner = RoundedCornerShape(4.dp)

    /** A sheet: its free corners are round, and it is square where it meets the screen's edge. */
    val sheet = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)

    /** The focus ring around a 12dp frame, which lies 4dp outside it. */
    val ring = RoundedCornerShape(16.dp)

    /** Dots, tracks, avatars and the search field. */
    val full = RoundedCornerShape(50)

    private val square = RoundedCornerShape(0.dp)
    private val top = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
    private val bottom = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp)

    /** A row's part of its card's corners. */
    internal fun place(place: KitPlace): CornerBasedShape = when (place) {
        KitPlace.Only -> group
        KitPlace.First -> top
        KitPlace.Middle -> square
        KitPlace.Last -> bottom
    }
}

/**
 * The motion: only to explain a change of place, never on a refresh of data.
 * [reduced] follows the system's setting, and then nothing moves.
 */
@Immutable
internal data class KitMotion(
    // a pane, a sheet's step or a group that opens: 200 ms
    val placeMillis: Int,
    // half the busy dot's pulse: 850 ms
    val pulseMillis: Int,
    val reduced: Boolean,
) {
    companion object {
        fun default(reduced: Boolean = false) = KitMotion(
            placeMillis = if (reduced) 0 else 200,
            pulseMillis = 850,
            reduced = reduced,
        )
    }
}

/** The page's motion, read from the system's setting once for all its parts (KitScreen, KitSheet). */
internal val LocalKitMotion = staticCompositionLocalOf<KitMotion?> { null }

@Composable
internal fun kitMotion(): KitMotion = LocalKitMotion.current ?: rememberKitMotion()

@Composable
internal fun rememberKitMotion(): KitMotion {
    val reduced = rememberReducedMotion()
    return remember(reduced) { KitMotion.default(reduced) }
}

/** What a card lies on, which decides its fill: a page's card is raised over it, a sheet's is sunk into it in light. */
internal enum class KitSurface { Page, Sheet }

internal val LocalKitSurface = compositionLocalOf { KitSurface.Page }

/** The fill of a card, by what it lies on. */
@Composable
internal fun kitCardColor(): Color = when (LocalKitSurface.current) {
    KitSurface.Page -> MainTintedBackgroundBase
    KitSurface.Sheet -> SheetCardBackground
}

/** Whether this stands in a card, which decides what a panel is filled with. */
internal val LocalKitInCard = compositionLocalOf { false }

/** The fill of a panel: what is quoted or produced, such as code. Outside a card it reads as a card of its own. */
@Composable
internal fun kitPanelColor(): Color = when {
    !LocalKitInCard.current -> kitCardColor()
    LocalKitSurface.current == KitSurface.Page -> PanelBackground
    else -> SheetPanelBackground
}

/** An icon that is a button of its own is drawn in the secondary color, and at 38% of it while it can't be pressed. */
@Composable
internal fun kitIconColors(): IconButtonColors = IconButtonDefaults.iconButtonColors(contentColor = TextMuted)

/** What is disabled is drawn at this much of itself. */
internal const val KIT_DISABLED = 0.38f

/** What a mark or a chip says by its color, always beside the words that say it too. */
internal enum class KitTone { Neutral, Info, Good, Caution, Danger }

/** A tone as text, 4.5:1 on a card and on its own tint. */
internal val KitTone.text: Color
    get() = when (this) {
        KitTone.Neutral -> TextMuted
        KitTone.Info -> BlueLight
        KitTone.Good -> Green
        KitTone.Caution -> Amber
        KitTone.Danger -> TextDanger
    }

/** The tint under a tone's text: 14% of its color, blue's under the info blue. */
internal val KitTone.tint: Color
    get() = (if (this == KitTone.Info) BlueMedium else text).copy(alpha = 0.14f)

/** What a person or a model wrote runs the way its own letters do, whatever the app's language. */
internal val writtenText = TextStyle(textDirection = TextDirection.Content)

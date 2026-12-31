package com.bringyour.network.ui.login

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.FocusRingOutset
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.components.URInlineErrorText
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitSpinner
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.theme.InkBlack
import com.bringyour.network.ui.theme.WhiteFill

// The login stack rule, shared by every flavor (and every app): the single
// sign-on stack first (Google, Apple, Microsoft, X: SsoSignInStack.kt), each
// provider of the sdk's stack a button of one look (SsoSignInButton), then up
// to three other full-width buttons, then the remaining sign-in methods as
// square icon tiles, four per row with each row's tiles stretched to fill it
// (a last row of two is two half-width tiles), the rows as wide as the buttons
// above. A dApp flavor's own wallet leads, above the single sign-on stack
// (`leading`), as before. Each flavor only supplies its ordered lists (see
// LoginInitial in the flavor source sets); the email / phone form follows the
// stack in the caller.

/** One way to sign in: its label, glyph and action. A glyph of one colour draws in LocalContentColor: a pill's is light, a tile's black. */
class LoginMethod(
    val label: String,
    val icon: @Composable (size: Dp) -> Unit,
    val onClick: () -> Unit,
    val processing: Boolean = false,
    val enabled: Boolean = true,
    val testTag: String? = null,
)

/** One single sign-on button of the stack: its provider, action and in-flight state. */
class SsoLoginMethod(
    val provider: SsoSignInMethod,
    val onClick: () -> Unit,
    val processing: Boolean = false,
)

// the full-width buttons other than the single sign-on stack
private const val FULL_WIDTH_MAX = 3
private const val TILES_PER_ROW = 4

@Composable
fun LoginStack(
    sso: List<SsoLoginMethod>,
    full: List<LoginMethod>,
    tiles: List<LoginMethod>,
    enabled: Boolean,
    leading: List<LoginMethod> = listOf(),
    // the single sign-on providers switched off for now: greyed, and a press
    // on one runs this instead of its sign-in
    ssoOff: Set<SsoSignInMethod> = setOf(),
    onSsoOff: (SsoSignInMethod) -> Unit = {},
) {
    val leadingPills = leading.take(FULL_WIDTH_MAX)
    val trailingPills = full.take(FULL_WIDTH_MAX - leadingPills.size)
    Column(modifier = Modifier.fillMaxWidth()) {
        leadingPills.forEachIndexed { index, method ->
            if (index > 0) Spacer(modifier = Modifier.height(KitSpace.l))
            LoginPill(method = method, enabled = enabled)
        }

        sso.forEachIndexed { index, method ->
            if (index > 0 || leadingPills.isNotEmpty()) Spacer(modifier = Modifier.height(KitSpace.l))
            val off = method.provider in ssoOff
            SsoSignInButton(
                provider = method.provider,
                onClick = if (off) ({ onSsoOff(method.provider) }) else method.onClick,
                enabled = enabled,
                processing = method.processing,
                off = off,
            )
        }

        trailingPills.forEachIndexed { index, method ->
            if (index > 0 || leadingPills.isNotEmpty() || sso.isNotEmpty()) Spacer(modifier = Modifier.height(KitSpace.l))
            LoginPill(method = method, enabled = enabled)
        }

        if (tiles.isNotEmpty()) {
            if (leadingPills.isNotEmpty() || sso.isNotEmpty() || trailingPills.isNotEmpty()) {
                Spacer(modifier = Modifier.height(KitSpace.l))
            }
            tiles.chunked(TILES_PER_ROW).forEachIndexed { rowIndex, row ->
                if (rowIndex > 0) Spacer(modifier = Modifier.height(KitSpace.s))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(KitSpace.s)
                ) {
                    row.forEach { method ->
                        LoginTile(
                            method = method,
                            enabled = enabled,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoginPill(method: LoginMethod, enabled: Boolean) {
    URButton(
        style = ButtonStyle.SECONDARY,
        onClick = method.onClick,
        enabled = enabled && method.enabled,
        isProcessing = method.processing,
        modifier = method.testTag?.let { Modifier.testTag(it) } ?: Modifier
    ) { buttonTextStyle ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            method.icon(18.dp)
            Spacer(modifier = Modifier.width(KitSpace.s))
            Text(method.label, style = buttonTextStyle)
        }
    }
}

@Composable
private fun LoginTile(method: LoginMethod, enabled: Boolean, modifier: Modifier) {
    val active = enabled && method.enabled && !method.processing
    Box(
        modifier = modifier
            .height(64.dp)
            // the keyboard's ring sits outside the white tile, where it shows
            .focusRing(shape = KitShape.ring, outset = FocusRingOutset)
            .clip(KitShape.group)
            .background(WhiteFill)
            .alpha(if (active || method.processing) 1f else 0.5f)
            .then(if (active) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            // a dark state layer: the content color's light one would vanish on
            // the white tile, for a press, a pointer over it and the focus alike
            .clickable(
                interactionSource = null,
                indication = ripple(color = InkBlack),
                enabled = active,
            ) { method.onClick() }
            .then(method.testTag?.let { Modifier.testTag(it) } ?: Modifier),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(KitSpace.s)
        ) {
            Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                if (method.processing) {
                    KitSpinner(null, color = InkBlack)
                } else {
                    CompositionLocalProvider(LocalContentColor provides InkBlack) { method.icon(22.dp) }
                }
            }
            Text(
                method.label,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = KitType.caption.fontSize),
                color = InkBlack,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Why a sign-in didn't work, under the form. The buttons above fill a phone's
 * screen, so the page moves to the line when it comes, and a screen reader
 * says it.
 */
@Composable
internal fun SignInErrorLine(error: String?, modifier: Modifier = Modifier) {
    if (error.isNullOrEmpty()) return
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(error) {
        // the line has its place with the next frame
        withFrameNanos {}
        view.bringIntoView()
    }
    Spacer(modifier = Modifier.height(KitSpace.l))
    URInlineErrorText(error, modifier.bringIntoViewRequester(view).semantics { liveRegion = LiveRegionMode.Polite })
}

// ── the methods, with their store labels and glyphs ──────────────────────────
// `tile` picks the short caption over the full-button label. Google, Apple,
// Microsoft and X are the single sign-on stack's (SsoSignInMethod).

@Composable
fun instantAccountLoginMethod(onClick: () -> Unit) = LoginMethod(
    // the store's create_instant_account key is not tagged for android yet; the
    // literal the screen has always shown, until that tag lands
    label = stringResource(id = R.string.create_instant_account),
    icon = { size ->
        Icon(
            imageVector = Icons.Filled.Bolt,
            contentDescription = null,
            modifier = Modifier.size(size)
        )
    },
    onClick = onClick,
    testTag = "acceptance.login.instant",
)

@Composable
fun secretKeyLoginMethod(onClick: () -> Unit) = LoginMethod(
    label = stringResource(id = R.string.login_tile_secret_key),
    icon = { size ->
        Icon(
            imageVector = Icons.Filled.Key,
            contentDescription = null,
            modifier = Modifier.size(size)
        )
    },
    onClick = onClick,
    testTag = "acceptance.login.secret",
)

@Composable
fun authCodeLoginMethod(onClick: () -> Unit, tile: Boolean = false) = LoginMethod(
    label = stringResource(id = if (tile) R.string.auth_code else R.string.auth_code_login_button_text),
    icon = { size ->
        Image(
            painter = painterResource(id = R.drawable.auth_code),
            contentDescription = null,
            modifier = Modifier.size(size)
        )
    },
    onClick = onClick,
)

@Composable
fun bittensorLoginMethod(onClick: () -> Unit, processing: Boolean = false, tile: Boolean = false) = LoginMethod(
    label = stringResource(id = if (tile) R.string.bittensor else R.string.bittensor_sign_in),
    icon = { size ->
        // the glyph is drawn white in the drawable
        Image(
            painter = painterResource(id = R.drawable.bittensor_logo),
            contentDescription = null,
            colorFilter = ColorFilter.tint(LocalContentColor.current),
            modifier = Modifier.size(size)
        )
    },
    onClick = onClick,
    processing = processing,
)

@Composable
fun solanaLoginMethod(onClick: () -> Unit, processing: Boolean = false, tile: Boolean = false) = LoginMethod(
    label = stringResource(id = if (tile) R.string.solana else R.string.solana_sign_in),
    icon = { size ->
        Image(
            painter = painterResource(id = R.drawable.solana_logo),
            contentDescription = null,
            modifier = Modifier.size(size)
        )
    },
    onClick = onClick,
    processing = processing,
)

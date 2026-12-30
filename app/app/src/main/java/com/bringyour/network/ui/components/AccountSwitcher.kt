package com.bringyour.network.ui.components

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.zIndex
import com.bringyour.network.LoginActivity
import com.bringyour.network.MainApplication
import com.bringyour.network.R
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.bringyour.network.ui.account.GuestPaidSignOutAlert
import com.bringyour.network.ui.account.rememberGuestPaidSignOutGate
import com.bringyour.network.ui.kit.KitShape
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.settings.AppearanceToggle
import com.bringyour.network.ui.theme.FloatingShadowDrawn
import com.bringyour.network.ui.theme.ProGold
import com.bringyour.network.ui.theme.ProGoldLight
import com.bringyour.network.ui.theme.BlueMedium
import com.bringyour.network.ui.theme.MainBorderBase
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.floatingEdge
import com.bringyour.network.ui.wallet.BittensorKeyScreenRequests
import com.bringyour.network.ui.wallet.PayoutKeyOwner
import com.bringyour.network.ui.wallet.BittensorKeySignOut
import com.bringyour.network.ui.wallet.BittensorKeySignOutDialog
import com.bringyour.network.utils.isTv

enum class LoginMode {
    Guest, Authenticated
}

@Composable
fun AccountSwitcher(
    loginMode: LoginMode,
    networkName: String?,
    isPro: Boolean = false,
    openReferrals: () -> Unit,
    // a legacy guest adds a sign-in method to this network; never a logout
    createAccount: () -> Unit = {},
) {

    val context = LocalContext.current
    val application = context.applicationContext as? MainApplication

    var isOverlayVisible by rememberSaveable { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester()}
    val signOut = rememberSignOut()

    Box(
        modifier = Modifier.size(if (isPro) 40.dp else 32.dp),
        contentAlignment = Alignment.Center
    ) {

        /**
         * Pro members get a glowing gold ring around their avatar.
         *
         * The glow is a radial gradient behind the avatar (Compose has no shadow that
         * can be tinted gold), and the ring itself is a sweep gradient border, so the
         * light appears to travel around it rather than sitting flat.
         */
        if (isPro) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ProGold.copy(alpha = 0.40f),
                                ProGold.copy(alpha = 0.10f),
                                Color.Transparent
                            )
                        ),
                        shape = CircleShape
                    )
            )
        }

        Image(
            painter = painterResource(id = R.drawable.account_switcher_avatar),
            contentDescription = null,
            modifier = Modifier
                .size(32.dp)
                .then(
                    if (isPro) {
                        Modifier.border(
                            width = 2.dp,
                            brush = Brush.sweepGradient(
                                listOf(ProGoldLight, ProGold, ProGoldLight, ProGold, ProGoldLight)
                            ),
                            shape = CircleShape
                        )
                    } else {
                        Modifier
                    }
                )
                .clip(CircleShape)
                .testTag("acceptance.account.avatar")
                .clickable {
                    isOverlayVisible = true
                           },
            colorFilter = if (loginMode == LoginMode.Authenticated) null
                else ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
        )

        if (isOverlayVisible) {
            when(loginMode) {
                LoginMode.Guest -> GuestPopup(
                    onDismiss = { isOverlayVisible = false },
                    openReferrals = openReferrals,
                    createAccount = createAccount,
                    focusRequester = focusRequester
                )
                LoginMode.Authenticated -> AuthenticatedPopup(
                    onDismiss = { isOverlayVisible = false },
                    application = application,
                    context = context,
                    openReferrals = openReferrals,
                    networkName = networkName,
                    focusRequester = focusRequester,
                    onSignOut = {
                        isOverlayVisible = false
                        signOut()
                    }
                )
            }
        }
    }

}

/**
 * Signs the person out and shows the sign-in screen, warned first while the
 * network's payout key isn't saved (the mocks' 3f). Where this phone is in
 * the person's network, it asks what a sign-out takes, and leaves the network
 * first (ui/account/signout, whose SignOutQuestionHost shows the question).
 */
@Composable
internal fun rememberSignOut(): () -> Unit {
    val application = LocalContext.current.applicationContext as? MainApplication
    return rememberAppSignOut(first = application?.let { { it.beginSignOut() } })
}

/**
 * Signs the person out of the app alone: what this phone has of their network
 * stays, and the next sign-in finds it. [first] takes the place of that. A
 * guest that would lose what they paid for is asked before either.
 */
@Composable
internal fun rememberAppSignOut(first: (() -> Unit)? = null): () -> Unit {
    val context = LocalContext.current
    val application = context.applicationContext as? MainApplication
    // the sign out waiting on the payout key's warning
    var keySignOutPending by remember { mutableStateOf<PayoutKeyOwner?>(null) }
    // ...and, before it, on a guest that would lose what they paid for
    val guestPaidGate = rememberGuestPaidSignOutGate()

    val signOut: () -> Unit = first ?: {
        application?.logout()

        val intent = Intent(context, LoginActivity::class.java)
        context.startActivity(intent)

        (context as? Activity)?.finish()
    }

    GuestPaidSignOutAlert(guestPaidGate)
    keySignOutPending?.let { owner ->
        BittensorKeySignOutDialog(
            onBackUpFirst = {
                keySignOutPending = null
                BittensorKeyScreenRequests.request(owner)
            },
            onSignOut = {
                keySignOutPending = null
                if (owner.current()) signOut()
            },
            onDismiss = { keySignOutPending = null },
        )
    }
    return {
        guestPaidGate.signOut {
            val owner = application?.let { PayoutKeyOwner.active(it.deviceManager) }
            if (owner != null && BittensorKeySignOut.needsBackup(context, owner.networkId)) {
                keySignOutPending = owner
            } else {
                signOut()
            }
        }
    }
}

@Composable
fun AccountSwitcherPopup(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(10F),
        contentAlignment = Alignment.Center
    ) {
        Popup(
            onDismissRequest = onDismiss,
            alignment = Alignment.TopEnd,
            properties = PopupProperties(focusable = true),
            offset = IntOffset(x = 0, y = 96),
        ) {
            // the two clicks below only catch the pointer, so they never take
            // keyboard focus; Esc closes the menu for the keyboard
            Box(
                modifier = Modifier
                    .focusProperties { canFocus = false }
                    .clickable(onClick = onDismiss)
                    .then(
                        // the floating edge: the light theme's shadow and
                        // hairline; the dark theme's own shadow, and its hairline
                        if (FloatingShadowDrawn) {
                            Modifier
                                .floatingEdge(KitShape.small)
                                .clip(KitShape.small)
                        } else {
                            Modifier
                                .clip(KitShape.small)
                                .shadow(6.dp)
                                .floatingEdge(KitShape.small)
                        }
                    )
            ) {
                Surface(
                    modifier = Modifier
                        .width(256.dp)
                        .focusProperties { canFocus = false }
                        .clickable { /* Do nothing to prevent dismiss */ }
                ) {
                    Column {
                        content()
                    }
                }
            }
        }
    }
}

@Composable
fun GuestPopup(
    onDismiss: () -> Unit,
    openReferrals: () -> Unit,
    createAccount: () -> Unit,
    focusRequester: FocusRequester
) {

    AccountSwitcherPopup(onDismiss = { onDismiss() }) {
        PopupActionRow(
            iconResourceId = R.drawable.main_nav_user_filled,
            text = stringResource(id = R.string.guest_mode),
            onClick = {},
            isSelected = true,
        )

        HorizontalDivider()

        PopupAppearanceRow()

        HorizontalDivider()

        PopupActionRow(
            iconResourceId = R.drawable.plus,
            text = stringResource(id = R.string.create_account_2),
            onClick = {
                createAccount()
                onDismiss()
            },
            focusRequester = focusRequester
        )

        HorizontalDivider()

        PopupActionRow(
            iconResourceId = R.drawable.nav_list_item_refer,
            text = stringResource(id = R.string.referrals),
            onClick = {
                openReferrals()
                onDismiss()
            },
        )
    }
}

@Composable
fun AuthenticatedPopup(
    onDismiss: () -> Unit,
    context: Context?,
    application: MainApplication?,
    openReferrals: () -> Unit,
    networkName: String?,
    focusRequester: FocusRequester,
    // the sign out, through the payout key's warning
    onSignOut: () -> Unit,
) {

    AccountSwitcherPopup(onDismiss = { onDismiss() }) {
        PopupActionRow(
            iconResourceId = R.drawable.main_nav_user_filled,
            text = networkName ?: "",
            onClick = {},
            isSelected = true,
        )
        HorizontalDivider()
        PopupAppearanceRow()
        HorizontalDivider()
        PopupActionRow(
            iconResourceId = R.drawable.sign_out,
            text = stringResource(id = R.string.sign_out),
            modifier = Modifier.testTag("acceptance.account.logout"),
            onClick = {
                onSignOut()
            },
            focusRequester = focusRequester
        )

        HorizontalDivider()
        PopupActionRow(
            iconResourceId = R.drawable.nav_list_item_refer,
            text = stringResource(id = R.string.referrals),
            onClick = {
                openReferrals()
                onDismiss()
            },
        )
    }
}

/**
 * The appearance under the profile (owner, 2026-12-07: "an easy light
 * mode/dark mode/auto toggle under the profile in the account screen"):
 * Settings' toggle in icons, on the menu's rows' surface. A choice recolors
 * the app, this menu included, at once.
 */
@Composable
fun PopupAppearanceRow() {
    AppearanceToggle(
        iconsOnly = true,
        modifier = Modifier
            .fillMaxWidth()
            .background(MainBorderBase)
            .padding(horizontal = KitSpace.m, vertical = KitSpace.m)
            .testTag("acceptance.account.appearance")
    )
}

@Composable
fun PopupActionRow(
    onClick: () -> Unit,
    iconResourceId: Int,
    text: String,
    isSelected: Boolean = false,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {

    var isFocused by remember { mutableStateOf(false) }
    val isFocusedBgColor = MainBorderBase.copy(alpha = 0.6f)
    val bgColor = animateColorAsState(
        targetValue = if (isFocused) {
            isFocusedBgColor
        } else {
            MainBorderBase
        }, label = ""
    )

    val focusModifier = if (focusRequester != null) {
        Modifier.focusRequester(focusRequester)
    } else {
        Modifier
    }

    Row(
        modifier = modifier
            .then(focusModifier)
            .fillMaxWidth()
            .background(bgColor.value)
            // the click is the row's one focus stop, and its focus lightens the row
            .onFocusChanged { isFocused = it.isFocused }
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable { onClick() }
            // the check mark shows the current network or guest mode; screen readers hear it
            .semantics { if (isSelected) selected = true }
            .padding(KitSpace.l),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row {
            Icon(
                painterResource(id = iconResourceId),
                contentDescription = null,
                modifier = Modifier.width(16.dp)
            )
            Spacer(modifier = Modifier.width(KitSpace.l))
            Text(text, style = MaterialTheme.typography.bodySmall)
        }

        if (isSelected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                modifier = Modifier.width(16.dp),
                tint = BlueMedium
            )
        }
    }

    if (focusRequester != null && isTv()) {
        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
        }
    }
}

@Preview
@Composable
fun AccountSwitcherGuestPreview() {
    URNetworkTheme {
        AccountSwitcher(
            loginMode = LoginMode.Guest,
            networkName = "ur_network",
            openReferrals = {}
        )
    }
}

@Preview
@Composable
fun AccountSwitcherAuthenticatedPreview() {
    URNetworkTheme {
        AccountSwitcher(
            loginMode = LoginMode.Authenticated,
            networkName = "ur_network",
            openReferrals = {}
        )
    }
}

@Preview
@Composable
fun GuestPopupPreview() {

    val focusRequester = remember { FocusRequester() }

    URNetworkTheme {
        GuestPopup(
            onDismiss = {},
            openReferrals = {},
            createAccount = {},
            focusRequester = focusRequester
        )
    }
}

package com.bringyour.network.ui.components.overlays

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.EaseOutExpo
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.components.ButtonStyle
import com.bringyour.network.ui.components.URButton
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.InkOnBright
import com.bringyour.network.ui.theme.OverlayYellow
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.bringyour.network.ui.POST_LOGIN_WELCOME_ENTER_TAG

/**
 * The welcome over the main screens right after a sign-in ([animateIn]), until
 * its button closes it. Every other start of the app has none, and composes
 * nothing of it: its full-screen image is decoded as it is composed, on the
 * main thread.
 */
@Composable
fun WelcomeAnimatedMainOverlay(
    animateIn: Boolean,
) {

    var isVisible by remember { mutableStateOf(animateIn) }
    val coroutineScope = rememberCoroutineScope()

    var overlayClosed by rememberSaveable { mutableStateOf(false) }

    val close: () -> Unit = {

        coroutineScope.launch {
            isVisible = false

            delay(1000)

            overlayClosed = true
        }

    }

    if (animateIn && !overlayClosed) {
        WelcomeAnimatedMainOverlay(
            isVisible,
            close,
        )
    }

}

@Composable
fun WelcomeAnimatedMainOverlay(
    isVisible: Boolean,
    close: () -> Unit,
) {
    val context = LocalContext.current
    val backgroundBitmap: ImageBitmap = remember { ImageBitmap.imageResource(context.resources, R.drawable.overlay_plan_upgraded_bg) }

    var isPresentedWelcomeCard by remember { mutableStateOf(false) }

    val density = LocalDensity.current

    LaunchedEffect(Unit) {
        delay(500)
        isPresentedWelcomeCard = true
    }

    val welcomeCardOffsetY by animateFloatAsState(
        targetValue = if (isPresentedWelcomeCard) 0f else with(density) { 400.dp.toPx() },
        animationSpec = tween(
            durationMillis = 1000,
            easing = EaseOutExpo
        )
    )

    AnimatedVisibility(
        visible = isVisible,
        enter = EnterTransition.None,
        exit = fadeOut(),
    ) {

        Box(
            modifier = Modifier
                .fillMaxSize(),
            contentAlignment = Alignment.BottomCenter

        ) {
            Image(
                bitmap = backgroundBitmap,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            Box(
                modifier = Modifier
                    .padding(KitSpace.l)
                    .graphicsLayer {
                        translationY = welcomeCardOffsetY
                    }
            ) {

                /** Welcome card */
                OverlayContent(
                    backgroundColor = OverlayYellow
                ) {
                    Column(
                        modifier = Modifier,
                        horizontalAlignment = Alignment.Start
                    ) {
                        Text(
                            stringResource(id = R.string.nicely_done),
                            style = MaterialTheme.typography.headlineMedium,
                            color = InkOnBright
                        )
                        Text(
                            stringResource(id = R.string.step_in),
                            style = MaterialTheme.typography.headlineLarge,
                            color = InkOnBright
                        )
                        Spacer(modifier = Modifier.height(48.dp))

                        URButton(
                            onClick = {
                                close()
                            },
                            style = ButtonStyle.SECONDARY,
                            borderColor = InkOnBright,
                            modifier = Modifier.testTag(POST_LOGIN_WELCOME_ENTER_TAG),
                        ) { buttonTextStyle ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    stringResource(id = R.string.enter),
                                    style = buttonTextStyle,
                                    color = InkOnBright
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(KitSpace.l))
                    }
                }

            }

        }
    }
}

@Preview
@Composable
private fun WelcomeAnimatedOverlayPreview() {

    URNetworkTheme {
        WelcomeAnimatedMainOverlay(
            isVisible = true,
            close = {},
        )
    }
}

package com.bringyour.network.ui.connect

import androidx.compose.animation.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.bringyour.network.R
import com.bringyour.network.ui.theme.FloatingHairline
import com.bringyour.network.ui.theme.ConnectShapeHover
import androidx.compose.material3.ripple
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import com.bringyour.network.ui.theme.ConnectGridLine
import com.bringyour.network.ui.theme.ConnectGlobeWash
import com.bringyour.network.ui.theme.ConnectedDotRing
import com.bringyour.network.ui.components.focusRing
import com.bringyour.network.ui.shared.models.ConnectStatus
import com.bringyour.network.ui.theme.ButtonBlue
import com.bringyour.network.ui.theme.Red
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.network.ui.theme.ppNeueBitBold
import com.bringyour.network.ui.theme.ConnectShape
import com.bringyour.network.ui.theme.ConnectRingGap
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.network.ui.theme.PageBackground
import com.bringyour.network.utils.isTv
import com.bringyour.sdk.ConnectGrid
import com.bringyour.sdk.Id
import com.bringyour.sdk.ProviderGridPoint
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
fun ConnectButton(
    onClick: () -> Unit,
    grid: ConnectGrid?,
    providerGridPoints: Map<Id, ProviderGridPoint>,
    updatedStatus: ConnectStatus,
    animatedSuccessPoints: List<AnimatedSuccessPoint>,
    shuffleSuccessPoints: () -> Unit,
    getStateColor: (ProviderPointState?) -> Color,
    displayReconnectTunnel: Boolean,
    insufficientBalance: Boolean,
    isPollingSubscriptionBalance: Boolean,
    // the warning below is a paying account's data limit, for the button's name
    dataLimitReached: Boolean = false,
    // the selected location's name while the sdk says it has no post-quantum
    // exits right now and the connect screen shows it
    // (PostQuantumUnavailableNotice, postQuantumUnavailableShows), null
    // otherwise: the warning replaces the connecting grid, and the button is
    // named for the notice's line
    postQuantumUnavailableLocationName: String? = null,
) {

    val postQuantumUnavailable = postQuantumUnavailableLocationName != null

    var currentStatus by remember { mutableStateOf<ConnectStatus?>(null) }
    var disconnectedVisible by remember { mutableStateOf(true) }


    LaunchedEffect(updatedStatus) {

        if (updatedStatus == ConnectStatus.DISCONNECTED) {
            disconnectedVisible = true

        }

        if (updatedStatus != ConnectStatus.DISCONNECTED) {
            disconnectedVisible = false
        }

        currentStatus = updatedStatus

    }

    // one name for the button in each state; the icons it draws are decorative
    val description = connectButtonDescriptionId(
        status = updatedStatus,
        insufficientBalance = insufficientBalance,
        isPollingSubscriptionBalance = isPollingSubscriptionBalance,
        displayReconnectTunnel = displayReconnectTunnel,
        dataLimitReached = dataLimitReached,
        postQuantumUnavailable = postQuantumUnavailable,
    )?.let {
        // the notice's line names its location
        if (it == R.string.post_quantum_no_exits) {
            stringResource(id = it, postQuantumUnavailableLocationName ?: "")
        } else {
            stringResource(id = it)
        }
    }

    val shapeSize = if (isTv()) 128.dp else 256.dp

    // the shape under the pointer: the ladder's top in the light theme (light
    // theme review, 2026-12-07), as it is in the dark theme; a press keeps
    // Material's ripple
    val shapeInteraction = remember { MutableInteractionSource() }
    val shapeHovered by shapeInteraction.collectIsHoveredAsState()

    Box(
        modifier = Modifier
            .size(shapeSize)
//            .widthIn(max = 256.dp)
//            .heightIn(max = 256.dp)
            // the keyboard's focus: a ring around the graphic's round face,
            // outside its square, so the clip below leaves it whole
            .focusRing(shape = CircleShape, outset = 6.dp)
            .clipToBounds()
            .background(color = if (shapeHovered) ConnectShapeHover else ConnectShape)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Enter and Space press it as a tap does
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(
                    interactionSource = shapeInteraction,
                    indication = ripple(),
                    onClick = onClick,
                )
                .semantics { if (description != null) contentDescription = description }
                .zIndex(0f)
        ) {


            AnimatedVisibility(
                visible = disconnectedVisible && !insufficientBalance && !isPollingSubscriptionBalance,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                DisconnectedButtonContent()
            }

            /**
             * Insufficient balance
             */
            AnimatedVisibility(
                visible = insufficientBalance && !isPollingSubscriptionBalance,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.icon_warning),
                        contentDescription = null,
                        tint = TextMuted
                    )
                }
            }

            /**
             * Connect failed: no provider could be reached (the sdk's
             * CONNECT_FAILED), or the selected location has no post-quantum
             * exits right now (the sdk's notice). The warning replaces the
             * grid, as the error state of the desktop apps' connect canvas
             * does, until a provider lands, the user retries, picks another
             * location or turns post-quantum off.
             */
            AnimatedVisibility(
                visible = (updatedStatus == ConnectStatus.CONNECT_FAILED || postQuantumUnavailable) && !insufficientBalance,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.icon_warning),
                        contentDescription = null,
                        tint = TextMuted
                    )
                }
            }

            /**
             * Polling subscription balance
             */
            AnimatedVisibility(
                visible = insufficientBalance && isPollingSubscriptionBalance,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // the connect button's blue, as its circle
                    CircularProgressIndicator(color = ButtonBlue)
                }
            }

            if (!insufficientBalance && updatedStatus != ConnectStatus.CONNECT_FAILED && !postQuantumUnavailable) {
                ConnectingButtonContent(
                    providerGridPoints = providerGridPoints,
                    grid = grid,
                    status = updatedStatus,
                    animatedSuccessPoints = animatedSuccessPoints,
                    shuffleSuccessPoints = shuffleSuccessPoints,
                    getStateColor = getStateColor,
                    displayReconnectTunnel = displayReconnectTunnel
                )
            }

        }

        Image(
            painter = painterResource(id = R.drawable.connect_mask),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            // the page's color around the stepped shape
            colorFilter = ColorFilter.tint(PageBackground),
            modifier = Modifier
                .size(512.dp)
                .align(Alignment.Center)
                .zIndex(1f)
        )

        // the shape's outer edge: a hairline in the light theme, over the
        // page's corners, around the shape and not the circle inside it
        val outlineColor = FloatingHairline
        if (outlineColor.alpha != 0f) {
            val outlineWidth = 256f / shapeSize.value
            val outline = remember(outlineColor, outlineWidth) { connectShapeOutline(outlineColor, outlineWidth) }
            Image(
                painter = rememberVectorPainter(outline),
                contentDescription = null,
                modifier = Modifier
                    .matchParentSize()
                    .zIndex(2f)
            )
        }
    }
}

@Composable
private fun ConnectingButtonContent(
    grid: ConnectGrid?,
    providerGridPoints: Map<Id, ProviderGridPoint>,
    status: ConnectStatus,
    animatedSuccessPoints: List<AnimatedSuccessPoint>,
    shuffleSuccessPoints: () -> Unit,
    getStateColor: (ProviderPointState?) -> Color,
    displayReconnectTunnel: Boolean
) {

    var globeVisible by remember { mutableStateOf(false) }

    LaunchedEffect(status) {

        if (status == ConnectStatus.DESTINATION_SET || status == ConnectStatus.CONNECTING) {
            delay(500)
            globeVisible = true
        } else {
            delay(500)
            globeVisible = false
        }

    }


    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {

        AnimatedVisibility(
            visible = globeVisible,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            // the globe in the theme's colors: its wash and its grid's lines
            val wash = ConnectGlobeWash
            val line = ConnectGridLine
            val globe = remember(wash, line) { connectGlobe(wash, line) }
            Image(
                painter = rememberVectorPainter(globe),
                contentDescription = null
            )
        }

        GridCanvas(
            size = CONNECT_GRID_CANVAS_SIZE,
            providerGridPoints = providerGridPoints,
            grid = grid,
            updatedStatus = status,
            animatedSuccessPoints = animatedSuccessPoints,
            shuffleSuccessPoints = shuffleSuccessPoints,
            getStateColor = getStateColor,
            displayReconnectTunnel = displayReconnectTunnel
        )
    }
}

// The provider grid canvas side: slightly smaller than the widget so points
// don't rub against the mask edges.
val CONNECT_GRID_CANVAS_SIZE = 248.dp
// the gap between adjacent points, in pixels
const val CONNECT_GRID_POINT_PADDING_PX = 1f

class AnimatedProviderGridPoint(
    val clientId: Id,
    val x: Int,
    val y: Int,
    initialState: ProviderPointState,
    initialDone: Boolean = false,
    // the colors of the extenders carrying this provider (K2, K3), as opaque
    // ARGB ints in the sdk's order; empty for a provider reached directly
    initialExtenderRings: List<Int> = listOf(),
    val radius: Animatable<Float, AnimationVector1D> = Animatable(0f),
    val color: Animatable<Color, AnimationVector4D> = Animatable(Color.Transparent)
) {
    var state by mutableStateOf(initialState)
    var done by mutableStateOf(initialDone)
    var extenderRings by mutableStateOf(initialExtenderRings)
}

@Composable
fun GridCanvas(
    grid: ConnectGrid?,
    providerGridPoints: Map<Id, ProviderGridPoint>,
    size: Dp,
    updatedStatus: ConnectStatus,
    animatedSuccessPoints: List<AnimatedSuccessPoint>,
    shuffleSuccessPoints: () -> Unit,
    getStateColor: (ProviderPointState?) -> Color,
    displayReconnectTunnel: Boolean
) {
    val localDensityCurrent = LocalDensity.current
    val pointSize = grid?.width?.let { (size.value / it.toFloat()) * localDensityCurrent.density }
        ?: 2.toFloat()
    val padding = CONNECT_GRID_POINT_PADDING_PX
    var currentStatus by remember { mutableStateOf<ConnectStatus?>(null) }
    val animatedPoints = remember { mutableStateMapOf<Id, AnimatedProviderGridPoint>() }

    LaunchedEffect(updatedStatus) {

        // when navigating between screens,
        // if connected, snap to state
        if (currentStatus == null && updatedStatus == ConnectStatus.CONNECTED) {
            shuffleSuccessPoints()

            animatedSuccessPoints.forEach { point ->
                point.center.snapTo(point.targetOffset)
            }
        }

        // update to connected state
        // animate big dots in
        else if (updatedStatus == ConnectStatus.CONNECTED) {
            shuffleSuccessPoints()

            val firstHalf = animatedSuccessPoints.take(animatedSuccessPoints.size / 2)
            val secondHalf = animatedSuccessPoints.drop(animatedSuccessPoints.size / 2)

            // fade out the provider points
            animatedPoints.values.forEach { point ->
                launch {
                    try {
                        point.color.snapTo(getStateColor(point.state))
                        point.color.animateTo(
                            Color.Transparent,
                            animationSpec = tween(durationMillis = 500, delayMillis = 1000)
                        )
                    } catch (e: Exception) {
                        if (currentStatus == ConnectStatus.CONNECTED) {
                            point.color.snapTo(Color.Transparent)
                        }
                    }
                }
            }

            // animate in the first half
            firstHalf.forEach { point ->
                launch {
                    try {
                        point.center.snapTo(point.initialOffset)
                        point.center.animateTo(
                            point.targetOffset,
                            animationSpec = tween(durationMillis = 500, delayMillis = 1000)
                        )
                    } catch (e: Exception) {
                        if (currentStatus == ConnectStatus.CONNECTED) {
                            point.center.snapTo(point.targetOffset)
                        }
                    }
                }
            }

            // animate in the second half
            secondHalf.forEach { point ->
                launch {
                    try {
                        point.center.snapTo(point.initialOffset)
                        point.center.animateTo(
                            point.targetOffset,
                            animationSpec = tween(durationMillis = 500, delayMillis = 2000)
                        )
                    } catch (e: Exception) {
                        if (currentStatus == ConnectStatus.CONNECTED) {
                            point.center.snapTo(point.targetOffset)
                        }
                    }
                }
            }

        }

        // we went from connected to reconnecting
        // animate the big dots out
        else if (updatedStatus == ConnectStatus.CONNECTING) {

            animatedSuccessPoints.forEach { point ->
                launch {
                    try {
                        point.center.animateTo(
                            point.initialOffset,
                            animationSpec = tween(durationMillis = 500)
                        )
                    }  catch (e: Exception) {
                        if (currentStatus == ConnectStatus.CONNECTING) {
                            point.center.snapTo(point.initialOffset)
                        }
                    }
                }
            }

            animatedPoints.values.forEach { point ->
                launch {
                    try {
                        point.color.animateTo(
                            getStateColor(point.state),
                            animationSpec = tween(durationMillis = 500)
                        )
                    } catch (e: Exception) {
                        if (currentStatus == ConnectStatus.CONNECTING) {
                            point.color.snapTo(getStateColor(point.state))
                        }
                    }
                }
            }
        }


        //
        // disconnect
        //
        if (updatedStatus == ConnectStatus.DISCONNECTED) {
            // pull out the large dots
            animatedSuccessPoints.forEach { point ->
                launch {
                    try {
                        point.center.animateTo(
                            point.initialOffset,
                            animationSpec = tween(durationMillis = 1000)
                        )
                    } catch (e: Exception) {
                        if (currentStatus == ConnectStatus.DISCONNECTED) {
                            point.center.snapTo(point.initialOffset)
                        }
                    }
                }
            }
        }

        currentStatus = updatedStatus
    }

    // Update points with animations
    // we have to check isInFocus because the app will not draw new points
    // if this is trigged when the app is in the background
    LaunchedEffect(providerGridPoints) {
        val removeAnimatedPoints = mutableListOf<AnimatedProviderGridPoint>()
        for ((clientId, animatedPoint) in animatedPoints) {
            if (!providerGridPoints.containsKey(clientId)) {
                removeAnimatedPoints.add(animatedPoint)
            }
        }
        for (animatedPoint in removeAnimatedPoints) {
            if (!animatedPoint.done) {

                launch {
                    try {
                        animatedPoint.color.animateTo(
                            getStateColor(ProviderPointState.REMOVED),
                            animationSpec = tween(durationMillis = 500)
                        )
                    } catch (e: Exception) {
                        if (animatedPoint.done) {
                            animatedPoint.color.snapTo(getStateColor(ProviderPointState.REMOVED))
                        }
                    }
                }

                launch {
                    // Remove point
                    try {
                        animatedPoint.radius.animateTo(
                            0f,
                            animationSpec = tween(
                                durationMillis = 500,
                                delayMillis = 500
                            )
                        )
                    } catch (e: Exception) {
                        // Failure(androidx.compose.runtime.LeftCompositionCancellationException: The coroutine scope left the composition)
                        if (animatedPoint.done) {
                            animatedPoint.radius.snapTo(0f)
                        }
                    } finally {
                        if (animatedPoint.done) {
                            animatedPoints.remove(animatedPoint.clientId)
                        }
                    }

                }
                animatedPoint.done = true
            }
        }

        providerGridPoints.values.forEach { point ->


            var animatedPoint = animatedPoints[point.clientId]
            val newState = ProviderPointState.fromString(point.state) ?: return@forEach


            if (animatedPoint == null) {
                val done =
                    newState == ProviderPointState.REMOVED || newState == ProviderPointState.EVALUATION_FAILED || newState == ProviderPointState.NOT_ADDED

                if (!done) {
                    // Adding a new point
                    animatedPoint = AnimatedProviderGridPoint(
                        point.clientId,
                        point.x,
                        point.y,
                        newState,
                        initialExtenderRings = extenderRingArgbList(point.extenderColorHexes)
                    )
                    if (currentStatus != ConnectStatus.CONNECTED) {
                        launch {
                            try {
                                animatedPoint.color.animateTo(
                                    getStateColor(newState),
                                    animationSpec = tween(durationMillis = 500)
                                )
                            } catch (e: Exception) {
                                if (!animatedPoint.done) {
                                    animatedPoint.color.snapTo(getStateColor(animatedPoint.state))
                                }
                            }
                        }
                    }

                    launch {
                        try {
                            animatedPoint.radius.animateTo(
                                pointSize / 2 - padding / 2,
                                animationSpec = tween(durationMillis = 500)
                            )
                        } catch (e: Exception) {
                            if (!animatedPoint.done) {
                                animatedPoint.radius.snapTo(
                                    pointSize / 2 - padding / 2
                                )
                            }
                        }
                    }

                    animatedPoints[point.clientId] = animatedPoint
                }
            } else {

                // the extenders carrying a provider change while the point
                // stays put -- a transport migration briefly carries two --
                // so the rings follow the grid point on every update
                val extenderRings = extenderRingArgbList(point.extenderColorHexes)
                if (animatedPoint.extenderRings != extenderRings) {
                    animatedPoint.extenderRings = extenderRings
                }

                if (animatedPoint.state != newState) {

                    if (currentStatus != ConnectStatus.CONNECTED) {
                        launch {
                            try {
                                animatedPoint.color.animateTo(
                                    getStateColor(newState),
                                    animationSpec = tween(durationMillis = 500)
                                )
                            } catch (e: Exception) {
                                if (!animatedPoint.done) {
                                    animatedPoint.color.snapTo(getStateColor(animatedPoint.state))
                                }
                            }
                        }
                    }

                    animatedPoint.state = newState

                    val done =
                        newState == ProviderPointState.REMOVED || newState == ProviderPointState.EVALUATION_FAILED || newState == ProviderPointState.NOT_ADDED
                    if (animatedPoint.done != done) {
                        if (done) {
                            launch {
                                // Remove point
                                try {
                                    animatedPoint.radius.animateTo(
                                        0f,
                                        animationSpec = tween(
                                            durationMillis = 500,
                                            delayMillis = 500
                                        )
                                    )
                                } catch (e: Exception) {
                                    if (animatedPoint.done) {
                                        // Failure(androidx.compose.runtime.LeftCompositionCancellationException: The coroutine scope left the composition)
                                        animatedPoint.radius.snapTo(0f)
                                    }
                                } finally {
                                    if (animatedPoint.done) {
                                        animatedPoints.remove(animatedPoint.clientId)
                                    }
                                }
                            }
                        } else {
                            launch {
                                try {
                                    animatedPoint.radius.animateTo(
                                        pointSize / 2 - padding / 2,
                                        animationSpec = tween(durationMillis = 500)
                                    )
                                } catch (e: Exception) {
                                    if (!animatedPoint.done) {
                                        animatedPoint.radius.snapTo(pointSize / 2 - padding / 2)
                                    }
                                }
                            }
                        }
                    }

                    animatedPoint.done = done
                }
            }
        }
    }

    Box(modifier = Modifier.size(size)) {

        // this is used to prevent temporary clipping
        // when animating from the "reconnect tunnel" view to the canvas
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {

            AnimatedVisibility(
                visible = !displayReconnectTunnel,
                enter = fadeIn(animationSpec = tween(300)),
                exit = fadeOut(animationSpec = tween(300))
            ) {

                Canvas(modifier = Modifier.size(size)) {
                    // our provider grid
                    animatedPoints.values.forEach { point ->
                        // the dot's own animating diameter is the cell the
                        // rings are laid out in, so they grow in and shrink
                        // out with it and never reach past the cell edge (K2)
                        drawExtenderDot(
                            center = Offset(
                                point.x * pointSize + pointSize / 2,
                                point.y * pointSize + pointSize / 2
                            ),
                            cellSizePx = point.radius.value * 2,
                            color = point.color.value,
                            ringArgb = point.extenderRings,
                            strokePx = EXTENDER_RING_STROKE_DP.dp.toPx(),
                            gapPx = EXTENDER_RING_GAP_DP.dp.toPx(),
                        )
                    }

                    // the overlaying big dots on connection success, each with a
                    // 1dp ring of ink at 24% in the light theme, where the
                    // brand's light circles meet the white shape (none in the
                    // dark theme)
                    val ring = ConnectedDotRing
                    animatedSuccessPoints.forEach { point ->
                        drawCircle(
                            color = point.color(),
                            radius = point.radius,
                            center = point.center.value
                        )
                        if (ring.alpha != 0f) {
                            drawCircle(
                                color = ring,
                                radius = point.radius,
                                center = point.center.value,
                                style = Stroke(width = 1.dp.toPx()),
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = displayReconnectTunnel,
                enter = fadeIn(animationSpec = tween(300)),
                exit = fadeOut(animationSpec = tween(300))
            ) {

                Column(
                    modifier = Modifier.size(size),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.icon_warning),
                        contentDescription = null,
                        tint = TextMuted
                    )
                }
            }
        }

    }

}

@Composable
private fun DisconnectedButtonContent() {

    Column(
        modifier = Modifier
            .fillMaxSize()
            .offset(y = -(12).dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {

        Text(
            stringResource(id = R.string.tap_to_connect),
            style = TextStyle(
                fontSize = 20.sp,
                lineHeight = 20.sp,
                fontFamily = ppNeueBitBold,
                fontWeight = FontWeight(700),
                color = TextPrimary
            )
        )
        Spacer(modifier = Modifier.height(8.dp))

        TapToConnectAnimation()
    }
}

@Composable
fun TapToConnectAnimation() {

    val initialSize = 56f
    val targetSize = 82f
    val progress = remember { Animatable(0f) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            progress.snapTo(0f)
            while (isActive) {
                delay(100)
                progress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 1000),
                )
                delay(3000)
                progress.snapTo(0f)
                delay(100)
            }
        }
    }

    Canvas(modifier = Modifier.size(82.dp)) {
        // Read the animation state only in the draw phase. The former nested
        // Box read two Animatable values in composition and changed layout
        // size every frame, turning a decorative pulse into repeated
        // composition, measure, layout, and render work.
        val frame = tapToConnectPulseFrame(
            initialDiameter = initialSize,
            targetDiameter = targetSize,
            progress = progress.value,
        )
        drawCircle(
            color = ButtonBlue.copy(alpha = frame.alpha),
            radius = (frame.diameter / 2f).dp.toPx(),
        )
        drawCircle(color = ButtonBlue, radius = 28.dp.toPx())
        drawCircle(color = ConnectRingGap, radius = 26.dp.toPx())
        drawCircle(color = ButtonBlue, radius = 24.dp.toPx())
    }
}

internal data class TapToConnectPulseFrame(
    val diameter: Float,
    val alpha: Float,
)

internal fun tapToConnectPulseFrame(
    initialDiameter: Float,
    targetDiameter: Float,
    progress: Float,
): TapToConnectPulseFrame {
    val boundedProgress = progress.coerceIn(0f, 1f)
    return TapToConnectPulseFrame(
        diameter = initialDiameter + (targetDiameter - initialDiameter) * boundedProgress,
        alpha = 1f - boundedProgress,
    )
}


@Preview
@Composable
private fun ConnectButtonDisconnectedPreview() {
    val mockGetStateColor: (ProviderPointState?) -> Color = { Red }

    URNetworkTheme {
        ConnectButton(
            onClick = {},
            updatedStatus = ConnectStatus.DISCONNECTED,
            providerGridPoints = mapOf(),
            grid = null,
            animatedSuccessPoints = listOf(),
            shuffleSuccessPoints = {},
            getStateColor = mockGetStateColor,
            displayReconnectTunnel = false,
            insufficientBalance = false,
            isPollingSubscriptionBalance = false
        )
    }
}

@Preview
@Composable
private fun ConnectButtonConnectedPreview() {
    val mockGetStateColor: (ProviderPointState?) -> Color = { Red }

    URNetworkTheme {
        ConnectButton(
            onClick = {},
            updatedStatus = ConnectStatus.CONNECTED,
            providerGridPoints = mapOf(),
            grid = null,
            animatedSuccessPoints = listOf(),
            shuffleSuccessPoints = {},
            getStateColor = mockGetStateColor,
            displayReconnectTunnel = false,
            insufficientBalance = false,
            isPollingSubscriptionBalance = false
        )
    }
}

@Preview
@Composable
private fun ConnectButtonInsufficientBalancePreview() {
    val mockGetStateColor: (ProviderPointState?) -> Color = { Red }

    URNetworkTheme {
        ConnectButton(
            onClick = {},
            updatedStatus = ConnectStatus.CONNECTED,
            providerGridPoints = mapOf(),
            grid = null,
            animatedSuccessPoints = listOf(),
            shuffleSuccessPoints = {},
            getStateColor = mockGetStateColor,
            displayReconnectTunnel = false,
            insufficientBalance = true,
            isPollingSubscriptionBalance = false
        )
    }
}

@Preview
@Composable
private fun ConnectButtonPollingBalancePreview() {
    val mockGetStateColor: (ProviderPointState?) -> Color = { Red }

    URNetworkTheme {
        ConnectButton(
            onClick = {},
            updatedStatus = ConnectStatus.CONNECTED,
            providerGridPoints = mapOf(),
            grid = null,
            animatedSuccessPoints = listOf(),
            shuffleSuccessPoints = {},
            getStateColor = mockGetStateColor,
            displayReconnectTunnel = false,
            insufficientBalance = true,
            isPollingSubscriptionBalance = true
        )
    }
}

@Preview
@Composable
private fun InvalidInsufficientBalanceState() {
    val mockGetStateColor: (ProviderPointState?) -> Color = { Red }

    URNetworkTheme {
        ConnectButton(
            onClick = {},
            updatedStatus = ConnectStatus.CONNECTING,
            providerGridPoints = mapOf(),
            grid = null,
            animatedSuccessPoints = listOf(),
            shuffleSuccessPoints = {},
            getStateColor = mockGetStateColor,
            displayReconnectTunnel = false,
            insufficientBalance = true,
            isPollingSubscriptionBalance = false
        )
    }
}

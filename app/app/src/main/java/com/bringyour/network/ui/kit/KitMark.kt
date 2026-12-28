package com.bringyour.network.ui.kit

import android.content.res.Resources
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import com.bringyour.network.R

/** The size of a tab's icon in the bar. */
internal val KIT_TAB_MARK = 32.dp

// a moving mark reaches past its box of 32 units: it draws into 40, and takes up 32
private const val DRAWN_SHARE = 40f / 32

/**
 * [icon] as it is drawn at [size]: Bot's spiral and Burner's wheel have a
 * drawing of their own for few pixels (DESIGN-ICON.md section 1), and any
 * other icon is itself.
 */
@Composable
@DrawableRes
internal fun kitMark(@DrawableRes icon: Int, size: Dp = KIT_TAB_MARK): Int {
    if (!kitMarkIsTiny(with(LocalDensity.current) { size.toPx() })) return icon
    return when (icon) {
        R.drawable.main_nav_bot -> R.drawable.main_nav_bot_tiny
        R.drawable.main_nav_burner -> R.drawable.main_nav_burner_tiny
        else -> icon
    }
}

/**
 * A tab's icon. While its area is [working], Bot's spiral turns and Burner's
 * wheel brings its next face to the top; any other icon is still
 * (DESIGN-ICON.md section 5). With reduced motion Bot's stands level with its
 * faded ends, and Burner's doesn't change. No picture is drawn while a mark
 * rests or the app is hidden.
 */
@Composable
internal fun KitTabMark(
    @DrawableRes icon: Int,
    working: Boolean,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = KIT_TAB_MARK,
    tint: Color = LocalContentColor.current,
) {
    val reduced = kitMotion().reduced
    // what never worked is the still drawing, and nothing of the moving one is made
    var worked by rememberSaveable { mutableStateOf(working) }
    if (working) worked = true
    when {
        icon == R.drawable.main_nav_bot && worked -> {
            val motion = remember { KitBotMotion() }
            if (!reduced) KitMarkFrames(motion, working)
            KitBotMark(motion, contentDescription, modifier, size, tint, level = working && reduced)
        }
        icon == R.drawable.main_nav_burner && worked && !reduced -> {
            val motion = rememberSaveable(saver = Saver({ it.top }, { KitBurnerMotion(it) })) { KitBurnerMotion() }
            KitMarkFrames(motion, working)
            KitBurnerMark(motion, contentDescription, modifier, size, tint)
        }
        else -> Icon(painterResource(kitMark(icon, size)), contentDescription, modifier.size(size), tint)
    }
}

/** Asks for one picture after another while its area is [working], and then until [motion] rests. */
@Composable
private fun KitMarkFrames(motion: KitMarkMotion, working: Boolean) {
    LaunchedEffect(motion, working) {
        var last = 0L
        val step = { now: Long ->
            if (last != 0L) motion.step((now - last) / 1e9f, working)
            last = now
        }
        while (working) withInfiniteAnimationFrameNanos(step)
        while (!motion.resting) withFrameNanos(step)
    }
}

/** Bot's spiral as [motion] has it; [level] is the one that fades at its ends, standing still. Its picture is made once and only turned. */
@Composable
internal fun KitBotMark(
    motion: KitBotMotion,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = KIT_TAB_MARK,
    tint: Color = LocalContentColor.current,
    level: Boolean = false,
) {
    val still = painterResource(kitMark(R.drawable.main_nav_bot, size))
    val pixels = with(LocalDensity.current) { (size * DRAWN_SHARE).roundToPx() }
    val tiny = kitMark(R.drawable.main_nav_bot, size) == R.drawable.main_nav_bot_tiny
    val resources = LocalResources.current
    val faded = remember(resources, pixels, tiny) {
        picture(resources, if (tiny) R.drawable.main_nav_bot_tiny_busy else R.drawable.main_nav_bot_busy, pixels)
    }
    KitMarkBox(contentDescription, modifier, size) {
        Spacer(
            Modifier
                .requiredSize(size * DRAWN_SHARE)
                .graphicsLayer { rotationZ = if (level) 0f else motion.angle }
                .drawBehind {
                    val fade = if (level) 1f else motion.fade
                    val filter = ColorFilter.tint(tint)
                    // one is whole before the other one leaves, so that the mark never dips
                    if (0f < fade) drawImage(faded, alpha = (fade * 2).coerceAtMost(1f), colorFilter = filter)
                    if (fade < 1f) {
                        inset(this.size.width * (1 - 1 / DRAWN_SHARE) / 2) {
                            with(still) { draw(this@inset.size, alpha = (2 - fade * 2).coerceAtMost(1f), colorFilter = filter) }
                        }
                    }
                },
        )
    }
}

/** Burner's wheel as [motion] has it. */
@Composable
internal fun KitBurnerMark(
    motion: KitBurnerMotion,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = KIT_TAB_MARK,
    tint: Color = LocalContentColor.current,
) {
    val wheel = if (kitMarkIsTiny(with(LocalDensity.current) { size.toPx() })) KitWheel.Tiny else KitWheel.Small
    val faces = remember { WheelFaces() }
    KitMarkBox(contentDescription, modifier, size) {
        Spacer(Modifier.requiredSize(size * DRAWN_SHARE).drawBehind { drawWheel(faces, wheel, motion.turn, tint) })
    }
}

/** What an Icon of [size] is to the layout and to a screen reader, around a drawing that is larger. */
@Composable
private fun KitMarkBox(contentDescription: String?, modifier: Modifier, size: Dp, drawing: @Composable () -> Unit) {
    val spoken = if (contentDescription == null) {
        Modifier
    } else {
        Modifier.semantics {
            this.contentDescription = contentDescription
            role = Role.Image
        }
    }
    Box(modifier.then(spoken).size(size), contentAlignment = Alignment.Center) { drawing() }
}

/** The picture [id] in [pixels] each way. It is halved as often as it can be, since a filter that reads four pixels would lose its thin lines. */
private fun picture(resources: Resources, @DrawableRes id: Int, pixels: Int): ImageBitmap {
    var bitmap = BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false })
    while (pixels * 2 <= bitmap.width) bitmap = bitmap.scale(bitmap.width / 2, bitmap.height / 2)
    return bitmap.scale(pixels, pixels).asImageBitmap()
}

private fun DrawScope.drawWheel(faces: WheelFaces, wheel: KitWheel, turn: Float, tint: Color) {
    val unit = size.width / (32 * DRAWN_SHARE)
    kitWheelFaces(wheel, turn) { index, x, y, radius, lit ->
        withTransform({
            translate(center.x + x * unit, center.y + y * unit)
            scale(radius * unit, radius * unit, Offset.Zero)
        }) {
            val faded = (1 - lit) * FADED_ALPHA
            when {
                faded == 0f -> Unit
                wheel == KitWheel.Tiny -> drawCircle(tint, radius = 1f, center = Offset.Zero, alpha = faded)
                else -> drawPath(faces.ring, tint, alpha = faded)
            }
            if (0f < lit) drawPath(faces.heads[index], tint, alpha = lit)
        }
    }
}

private const val FADED_ALPHA = 0.8f

/** The ring and the six heads of Burner's wheel, each in its own units: radius 1, around 0,0. */
private class WheelFaces {
    val ring = face(RING)
    val heads = listOf(SMILE, GLASSES, PARTING, MOUSTACHE, WINK, TOPKNOT).map(::face)

    // by the even-odd rule, so that eyes and mouths stay open
    private fun face(drawing: String): Path = PathParser().parsePathString(drawing).toPath().apply { fillType = PathFillType.EvenOdd }
}

// sidecar/design/icons/burner-faces.svg
private const val RING =
    "M-1 0a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z" +
        "M-0.66 0a0.66 0.66 0 1 0 1.32 0a0.66 0.66 0 1 0 -1.32 0Z" +
        "M-0.52 0a0.19 0.19 0 1 0 0.38 0a0.19 0.19 0 1 0 -0.38 0Z" +
        "M0.14 0a0.19 0.19 0 1 0 0.38 0a0.19 0.19 0 1 0 -0.38 0Z"

private const val SMILE =
    "M-1 0a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z" +
        "M-0.54 -0.1a0.17 0.17 0 1 0 0.34 0a0.17 0.17 0 1 0 -0.34 0Z" +
        "M0.2 -0.1a0.17 0.17 0 1 0 0.34 0a0.17 0.17 0 1 0 -0.34 0Z" +
        "M0.489 0.296A0.605 0.605 0 0 1 -0.489 0.296A0.085 0.085 0 0 1 -0.352 0.196A0.435 0.435 0 0 0 0.352 0.196A0.085 0.085 0 0 1 0.489 0.296Z"

private const val GLASSES =
    "M-1 0a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z" +
        "M-0.18 0.565H0.18A0.085 0.085 0 0 0 0.18 0.395H-0.18A0.085 0.085 0 0 0 -0.18 0.565Z" +
        "M-0.64 -0.08a0.27 0.27 0 1 0 0.54 0a0.27 0.27 0 1 0 -0.54 0Z" +
        "M0.1 -0.08a0.27 0.27 0 1 0 0.54 0a0.27 0.27 0 1 0 -0.54 0Z" +
        "M-0.115 -0.17h0.23v0.13h-0.23Z"

private const val PARTING =
    "M-0.999 0.035C-.6 0 -.2 -0.16 .1 -0.42C.3 -0.16 .62 -0.02 0.999 0.035A1 1 0 1 1 -0.999 0.035Z" +
        "M-0.54 0.12a0.17 0.17 0 1 0 0.34 0a0.17 0.17 0 1 0 -0.34 0Z" +
        "M0.2 0.12a0.17 0.17 0 1 0 0.34 0a0.17 0.17 0 1 0 -0.34 0Z" +
        "M0.325 0.507A0.505 0.505 0 0 1 -0.325 0.507A0.085 0.085 0 0 1 -0.215 0.377A0.335 0.335 0 0 0 0.215 0.377A0.085 0.085 0 0 1 0.325 0.507Z" +
        "M-0.985 -0.174C-.6 -0.2 -.2 -0.36 .1 -0.62C.3 -0.36 .62 -0.22 0.985 -0.174A1 1 0 0 0 -0.985 -0.174Z"

private const val MOUSTACHE =
    "M-1 0a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z" +
        "M-0.54 -0.18a0.17 0.17 0 1 0 0.34 0a0.17 0.17 0 1 0 -0.34 0Z" +
        "M0.2 -0.18a0.17 0.17 0 1 0 0.34 0a0.17 0.17 0 1 0 -0.34 0Z" +
        "M0 0.184C0.139 0.01 0.51 0.068 0.673 0.439C0.441 0.532 0.139 0.532 0 0.37C-0.139 0.532 -0.441 0.532 -0.673 0.439C-0.51 0.068 -0.139 0.01 0 0.184Z"

private const val WINK =
    "M-1 0a1 1 0 1 0 2 0a1 1 0 1 0 -2 0Z" +
        "M-0.54 -0.1a0.17 0.17 0 1 0 0.34 0a0.17 0.17 0 1 0 -0.34 0Z" +
        "M0.22 -0.015H0.5A0.085 0.085 0 0 0 0.5 -0.185H0.22A0.085 0.085 0 0 0 0.22 -0.015Z" +
        "M0.573 0.261A0.605 0.605 0 0 1 -0.296 0.429A0.085 0.085 0 0 1 -0.196 0.292A0.435 0.435 0 0 0 0.429 0.171A0.085 0.085 0 0 1 0.573 0.261Z"

private const val TOPKNOT =
    "M-0.988 -0.156C-.5 -0.42 .5 -0.42 0.988 -0.156A1 1 0 1 1 -0.988 -0.156Z" +
        "M-0.54 0.04a0.17 0.17 0 1 0 0.34 0a0.17 0.17 0 1 0 -0.34 0Z" +
        "M0.2 0.04a0.17 0.17 0 1 0 0.34 0a0.17 0.17 0 1 0 -0.34 0Z" +
        "M0.338 0.435A0.505 0.505 0 0 1 -0.338 0.435A0.085 0.085 0 0 1 -0.224 0.309A0.335 0.335 0 0 0 0.224 0.309A0.085 0.085 0 0 1 0.338 0.435Z" +
        "M-0.934 -0.358C-.5 -0.62 .5 -0.62 0.934 -0.358A1 1 0 0 0 0.203 -0.979A0.3 0.3 0 1 0 -0.203 -0.979A1 1 0 0 0 -0.934 -0.358Z"

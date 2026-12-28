package com.bringyour.network.ui.kit

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** How Bot's and Burner's marks move while their area works (DESIGN-ICON.md sections 2 and 3). */
internal data class KitMarkSettings(
    // one turn of Bot's spiral
    val turnSeconds: Float,
    // how much of what its speed still lacks it gains in a second
    val startRate: Float,
    // its slowest on the way home, as a share of its full speed
    val homeShare: Float,
    // the still drawing and the one that fades at its ends change places
    val fadeSeconds: Float,
    // one face of Burner's wheel, and the share of that time in which it moves; then it holds
    val faceSeconds: Float,
    val faceMoveShare: Float,
    // the most that one picture moves on by, so that a screen that stood still goes on where it was
    val maxStepSeconds: Float,
) {
    companion object {
        fun default() = KitMarkSettings(
            turnSeconds = 4f,
            startRate = 4f,
            homeShare = 0.3f,
            fadeSeconds = 0.6f,
            faceSeconds = 1.5f,
            faceMoveShare = 0.55f,
            maxStepSeconds = 0.1f,
        )
    }
}

/** A mark in motion. It is read as the mark draws, so nothing is composed again for a picture. */
@Stable
internal abstract class KitMarkMotion(protected val settings: KitMarkSettings) {
    /** Whether it stands where it may stay: no further picture is needed until it works. */
    abstract val resting: Boolean

    /** Moves on by [seconds] of a mark whose area is [working] or no longer is. */
    fun step(seconds: Float, working: Boolean) = move(seconds.coerceIn(0f, settings.maxStepSeconds), working)

    protected abstract fun move(seconds: Float, working: Boolean)
}

/** Bot's spiral. It turns while an agent works, and then finishes its turn, so that its end always rests in the same place. */
@Stable
internal class KitBotMotion(settings: KitMarkSettings = KitMarkSettings.default()) : KitMarkMotion(settings) {
    /** How far it is turned, clockwise, in degrees. */
    var angle by mutableFloatStateOf(0f)
        private set

    /** 0 for the still drawing, 1 for the one that fades at its ends. */
    var fade by mutableFloatStateOf(0f)
        private set

    private var speed = 0f

    override val resting get() = angle == 0f && fade == 0f

    override fun move(seconds: Float, working: Boolean) {
        val full = 360 / settings.turnSeconds
        if (working) {
            speed += (full - speed) * (seconds * settings.startRate).coerceAtMost(1f)
            angle = (angle + speed * seconds) % 360
        } else if (angle != 0f) {
            // work that ended before it was at speed doesn't make it a slow turn
            speed += (full - speed) * (seconds * settings.startRate).coerceAtMost(1f)
            // slower the nearer it is
            speed = minOf(full, maxOf(speed, full * settings.homeShare), (360 - angle) * 2 + 8)
            angle = if (angle + speed * seconds < 360) angle + speed * seconds else 0f
        }
        if (angle == 0f && !working) speed = 0f
        fade = (fade + (if (working) seconds else -seconds) / settings.fadeSeconds).coerceIn(0f, 1f)
    }
}

/** Burner's wheel. While mail moves the next face comes to the top and holds there, one after another; it always stops on a face. */
@Stable
internal class KitBurnerMotion(top: Int = 0, settings: KitMarkSettings = KitMarkSettings.default()) : KitMarkMotion(settings) {
    private var clock = top.toFloat()

    /** The faces that have gone by, with the part of the one on its way. */
    var turn by mutableFloatStateOf(clock)
        private set

    /** How many faces from the first one the wheel is, for the place it is kept in. */
    val top: Int get() = ceil(clock).toInt() % KIT_WHEEL_FACES

    override val resting get() = clock == floor(clock)

    override fun move(seconds: Float, working: Boolean) {
        val step = seconds / settings.faceSeconds
        val next = ceil(clock)
        clock = if (!working && next <= clock + step) next else clock + step
        clock %= KIT_WHEEL_FACES
        turn = floor(clock) + kitEase((clock - floor(clock)) / settings.faceMoveShare)
    }
}

/** The people on Burner's wheel, clockwise from its top: smile, glasses, parting, moustache, wink and topknot. */
internal const val KIT_WHEEL_FACES = 6

/** The sizes of Burner's wheel, in units of which its box has 32. */
internal enum class KitWheel(val radius: Float, val centerY: Float, val face: Float, val top: Float, val lift: Float) {
    Small(radius = 9.6f, centerY = 1.1f, face = 3.45f, top = 5.2f, lift = 0.4f),
    Tiny(radius = 9.6f, centerY = 1.1f, face = 2.5f, top = 6.2f, lift = 0.2f),
}

/** Where each face of [wheel] is once [turn] faces have gone by, from the middle of its box; [lit] is how much of it is the solid head. */
internal inline fun kitWheelFaces(wheel: KitWheel, turn: Float, face: (index: Int, x: Float, y: Float, radius: Float, lit: Float) -> Unit) {
    for (index in 0 until KIT_WHEEL_FACES) {
        val angle = 2 * PI.toFloat() * (index + turn) / KIT_WHEEL_FACES
        // steps from the top, the short way round
        val steps = acos(cos(angle).coerceIn(-1f, 1f)) * KIT_WHEEL_FACES / (2 * PI.toFloat())
        val near = kitEase(1 - steps)
        val out = wheel.radius + wheel.lift * near
        face(index, out * sin(angle), wheel.centerY - out * cos(angle), wheel.face + (wheel.top - wheel.face) * near, kitEase((near - 0.35f) / 0.3f))
    }
}

/** From 0 to 1, slow at both ends. */
internal fun kitEase(share: Float): Float = share.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

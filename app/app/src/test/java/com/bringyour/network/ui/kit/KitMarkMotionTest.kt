package com.bringyour.network.ui.kit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** How Bot's spiral and Burner's wheel move, at 60 pictures a second (DESIGN-ICON.md sections 2 and 3). */
class KitMarkMotionTest {
    private val picture = 1 / 60f

    private fun KitMarkMotion.after(seconds: Float, working: Boolean) = repeat((seconds * 60 + 0.5f).toInt()) { step(picture, working) }

    // the seconds until it rests, once its area no longer works
    private fun KitMarkMotion.untilRest(): Float {
        var pictures = 0
        while (!resting && pictures < 600) {
            step(picture, working = false)
            pictures++
        }
        return pictures * picture
    }

    @Test
    fun botTurnsOnceInFourSecondsOnceItIsAtSpeed() {
        val bot = KitBotMotion()
        bot.after(2f, working = true)
        assertEquals(1f, bot.fade)
        val from = bot.angle
        bot.after(1f, working = true)
        assertEquals(90f, (bot.angle - from + 360) % 360, 1f)
    }

    @Test
    fun botFinishesItsTurnAndRestsWhereItStarted() {
        // wherever in its turn the work ends
        for (worked in 1..40) {
            val bot = KitBotMotion()
            bot.after(worked * 0.25f, working = true)
            var from = bot.angle
            var pictures = 0
            while (!bot.resting) {
                bot.step(picture, working = false)
                assertTrue("back from $from to ${bot.angle}", from <= bot.angle || bot.angle == 0f)
                from = bot.angle
                assertTrue("still turning after ${pictures * picture} s", pictures++ * picture < 4.8f)
            }
            assertEquals(0f, bot.angle)
            assertEquals(0f, bot.fade)
        }
    }

    @Test
    fun oneSecondOfWorkBringsOneFaceToTheTop() {
        val burner = KitBurnerMotion()
        // the least that the shell says it for
        burner.after(1f, working = true)
        assertEquals(1f, burner.turn)
        assertTrue(burner.untilRest() < 0.8f)
        assertEquals(1f, burner.turn)
        assertEquals(1, burner.top)
        burner.after(3f, working = false)
        assertEquals(1f, burner.turn)
    }

    @Test
    fun aFaceMovesAndThenHolds() {
        val burner = KitBurnerMotion()
        burner.after(0.4f, working = true)
        assertTrue(0f < burner.turn && burner.turn < 1f)
        burner.after(0.5f, working = true)
        assertEquals(1f, burner.turn)
        burner.after(0.5f, working = true)
        assertEquals(1f, burner.turn)
        burner.after(0.2f, working = true)
        assertTrue(1f < burner.turn)
    }

    @Test
    fun theSixthFaceIsFollowedByTheFirst() {
        val burner = KitBurnerMotion(top = 5)
        assertTrue(burner.resting)
        burner.after(1f, working = true)
        burner.untilRest()
        assertEquals(0, burner.top)
        assertEquals(0f, burner.turn)
    }

    @Test
    fun whatNeverWorkedStandsStill() {
        for (motion in listOf(KitBotMotion(), KitBurnerMotion())) {
            assertTrue(motion.resting)
            motion.after(1f, working = false)
            assertTrue(motion.resting)
        }
    }

    @Test
    fun aScreenThatStoodStillGoesOnWhereItWas() {
        val bot = KitBotMotion()
        bot.after(2f, working = true)
        val from = bot.angle
        bot.step(60f, working = true)
        assertEquals(9f, bot.angle - from, 0.5f)
        assertFalse(bot.resting)
    }

    // burner.svg and burner-tiny.svg, whose boxes begin 16 units before the middle
    @Test
    fun atRestTheWheelIsTheStillDrawing() {
        fun faces(wheel: KitWheel) = buildList { kitWheelFaces(wheel, turn = 0f) { _, x, y, radius, lit -> add(listOf(x + 16, y + 16, radius, lit)) } }
        fun check(top: List<Float>, next: List<Float>, faces: List<List<Float>>) {
            assertEquals(KIT_WHEEL_FACES, faces.size)
            for ((expected, face) in listOf(top to faces[0], next to faces[1])) {
                for ((a, b) in expected.zip(face)) assertEquals("$expected, $face", a, b, 0.001f)
            }
            assertEquals(listOf(1f, 0f, 0f, 0f, 0f, 0f), faces.map { it[3] })
        }
        check(top = listOf(16f, 7.1f, 5.2f, 1f), next = listOf(24.3138f, 12.3f, 3.45f, 0f), faces(KitWheel.Small))
        check(top = listOf(16f, 7.3f, 6.2f, 1f), next = listOf(24.3138f, 12.3f, 2.5f, 0f), faces(KitWheel.Tiny))
    }
}

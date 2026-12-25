package com.bringyour.network.sidecar

import com.bringyour.network.ui.shell.DeviceClockNotice
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the shell says of a wrong clock, over the sdk's own answers (sdk/sidecar_device_clock.go). Loads none of the sdk. */
@OptIn(ExperimentalCoroutinesApi::class)
class DeviceClockTest {
    private val right = """{"v":1,"wrong":false}"""
    private fun wrong(aheadMillis: Long) =
        """{"v":1,"wrong":true,"device_ahead_ms":$aheadMillis,"text_key":"device_clock_ahead","duration":"8 hours","messages":["x"]}"""

    @Test
    fun aWrongClockIsNamedWithItsSideAndItsSizeToTheMinute() {
        assertEquals(DeviceClockNotice(ahead = true, hours = 8, minutes = 0), deviceClockNoticeOf(wrong(28_800_000)))
        assertEquals(DeviceClockNotice(ahead = false, hours = 1, minutes = 12), deviceClockNoticeOf(wrong(-4_320_000)))
        // rounded as the sdk's own words are: 59 min 31 s is an hour, 5 min 29 s five minutes
        assertEquals(DeviceClockNotice(ahead = true, hours = 1, minutes = 0), deviceClockNoticeOf(wrong(3_571_000)))
        assertEquals(DeviceClockNotice(ahead = false, hours = 0, minutes = 5), deviceClockNoticeOf(wrong(-329_000)))
    }

    @Test
    fun nothingIsSaidOfARightClockOrAnAnswerTheAppCannotRead() {
        for (answer in listOf(right, "", "null", "{", """{"wrong":true}""", """{"v":2,"wrong":true,"device_ahead_ms":28800000}""", wrong(0))) {
            assertNull(answer, deviceClockNoticeOf(answer))
        }
    }

    @Test
    fun theLineFollowsTheOpenSidecarsClock() = runTest {
        val clocks = mutableMapOf("first" to wrong(28_800_000), "second" to wrong(-4_320_000))
        val open = MutableStateFlow<String?>(null)
        val said = mutableListOf<DeviceClockNotice?>()
        deviceClockNotices(open, DeviceClockSettings(readEvery = 10.seconds)) { clocks[it] ?: error("closed") }
            .onEach { said += it }
            .launchIn(backgroundScope)
        val ahead = DeviceClockNotice(ahead = true, hours = 8, minutes = 0)
        val behind = DeviceClockNotice(ahead = false, hours = 1, minutes = 12)
        fun told(vararg notices: DeviceClockNotice?) {
            runCurrent()
            assertEquals(notices.toList(), said)
        }
        told(null)
        open.value = "first"
        told(null, ahead)
        // an unchanged clock says nothing again, and one the person has set right goes at the next read
        advanceTimeBy(10.seconds)
        told(null, ahead)
        clocks["first"] = right
        advanceTimeBy(10.seconds)
        told(null, ahead, null)
        // another network's Sidecar is read at once, a read that fails says nothing, and none is read once it closed
        open.value = "second"
        told(null, ahead, null, behind)
        clocks.remove("second")
        advanceTimeBy(10.seconds)
        told(null, ahead, null, behind, null)
        clocks["second"] = wrong(28_800_000)
        open.value = null
        advanceTimeBy(60.seconds)
        told(null, ahead, null, behind, null)
    }
}

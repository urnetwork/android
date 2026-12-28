package com.bringyour.network.ui.device_clock

import android.app.Application
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.bringyour.network.ui.shell.LocalDeviceClockSaid
import com.bringyour.network.ui.theme.URNetworkTheme
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The device clock message as the app draws it (sdk device_clock.go, owner
 * 2026-12-18): the skew in Android's own duration words, ahead or behind by its
 * sign, the banner only while connected, and a tap to the system date and time
 * settings.
 *
 * Drawn on the JVM by Robolectric, with Android's ICU; no sdk is touched (the
 * message's sdk rule is stood in for).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DeviceClockUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val twoHoursFiveMinutes = (2 * 60 + 5) * 60_000L

    private fun message(skewMillis: Long?): DeviceClockMessage {
        val message = DeviceClockMessage { _, _ -> false }
        message.reportWindowStatus("", "", skewMillis != null, skewMillis ?: 0L)
        return message
    }

    private fun nextStartedAction(): String? =
        shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity?.action

    @Test
    fun `the duration is in Android's wide unit words, its two largest units`() {
        assertEquals("2 hours, 5 minutes", formatDeviceClockSkew(twoHoursFiveMinutes, Locale.US))
        assertEquals("2 hours, 5 minutes", formatDeviceClockSkew(-twoHoursFiveMinutes, Locale.US))
        assertEquals("1 day, 3 minutes", formatDeviceClockSkew(-(24 * 60 + 3) * 60_000L, Locale.US))
        assertEquals("6 minutes", formatDeviceClockSkew(6 * 60_000L, Locale.US))
        assertEquals("1 hour", formatDeviceClockSkew(3_600_000L, Locale.US))
        assertEquals("2 Stunden, 5 Minuten", formatDeviceClockSkew(twoHoursFiveMinutes, Locale.GERMAN))
        // the owner's examples (2026-12-19, "Two largest units")
        assertEquals("8 hours", formatDeviceClockSkew(8 * 3_600_000L, Locale.US))
        assertEquals("1 hour, 12 minutes", formatDeviceClockSkew(72 * 60_000L, Locale.US))
        assertEquals("1 day, 2 hours", formatDeviceClockSkew(((24 + 2) * 60 + 3) * 60_000L, Locale.US))
        val deviceNow = java.time.Instant.parse("1971-01-05T00:00:00Z").toEpochMilli()
        val platformNow = java.time.Instant.parse("2026-12-21T12:00:00Z").toEpochMilli()
        assertEquals(
            "55 years, 11 months",
            formatDeviceClockSkew(deviceNow - platformNow, Locale.US, fromMillis = deviceNow),
        )
        assertEquals(
            "55 Jahre, 11 Monate",
            formatDeviceClockSkew(deviceNow - platformNow, Locale.GERMAN, fromMillis = deviceNow),
        )
        // the units left out never round the last one up
        assertEquals("1 day, 23 hours", formatDeviceClockSkew(((24 + 23) * 60 + 45) * 60_000L, Locale.US))
        val dayShort = java.time.Instant.parse("2027-01-04T23:00:00Z").toEpochMilli()
        assertEquals(
            "55 years, 11 months",
            formatDeviceClockSkew(deviceNow - dayShort, Locale.US, fromMillis = deviceNow),
        )
    }

    @Test
    fun `connected, the banner says how far ahead and a tap opens the date settings`() {
        compose.setContent {
            URNetworkTheme {
                DeviceClockNotice(connected = true, message = message(twoHoursFiveMinutes))
            }
        }
        compose.onNodeWithText(
            "This device's clock is 2 hours, 5 minutes ahead. " +
                "Turn on setting the date and time automatically, then connect again."
        ).assertExists()

        compose.onNodeWithTag("acceptance.device_clock_notice").performClick()
        assertEquals(Settings.ACTION_DATE_SETTINGS, nextStartedAction())
    }

    @Test
    fun `a clock behind says behind`() {
        compose.setContent {
            URNetworkTheme {
                DeviceClockNotice(connected = true, message = message(-6 * 60_000L))
            }
        }
        compose.onNodeWithText(
            "This device's clock is 6 minutes behind. " +
                "Turn on setting the date and time automatically, then connect again."
        ).assertExists()
    }

    @Test
    @Config(qualifiers = "de")
    fun `the message and the duration are in the UI language`() {
        compose.setContent {
            URNetworkTheme {
                DeviceClockNotice(connected = true, message = message(twoHoursFiveMinutes))
            }
        }
        compose.onNodeWithText("Die Uhr dieses Geräts geht 2 Stunden, 5 Minuten vor.", substring = true)
            .assertExists()
    }

    @Test
    fun `no banner while the line above the tabs says it`() {
        compose.setContent {
            URNetworkTheme {
                CompositionLocalProvider(LocalDeviceClockSaid provides true) {
                    DeviceClockNotice(connected = true, message = message(twoHoursFiveMinutes))
                }
            }
        }
        compose.onNodeWithTag("acceptance.device_clock_notice").assertDoesNotExist()
    }

    @Test
    fun `no banner while not connected, or while the clock is right`() {
        compose.setContent {
            URNetworkTheme {
                DeviceClockNotice(connected = false, message = message(twoHoursFiveMinutes))
                DeviceClockNotice(connected = true, message = message(null))
            }
        }
        compose.onNodeWithTag("acceptance.device_clock_notice").assertDoesNotExist()
    }

    @Test
    fun `the prompt's message opens the date settings and closes it`() {
        var dismissed = 0
        compose.setContent {
            URNetworkTheme {
                DeviceClockPrompt(skewMillis = -twoHoursFiveMinutes, dismiss = { dismissed += 1 })
            }
        }
        compose.onNodeWithText(
            "This device's clock is 2 hours, 5 minutes behind. " +
                "Turn on setting the date and time automatically, then connect again."
        ).assertExists()

        compose.onNodeWithTag("acceptance.device_clock_prompt").performClick()
        assertEquals(1, dismissed)
        assertEquals(Settings.ACTION_DATE_SETTINGS, nextStartedAction())

        compose.onNodeWithText("Settings").performClick()
        assertEquals(2, dismissed)
        assertEquals(Settings.ACTION_DATE_SETTINGS, nextStartedAction())

        compose.onNodeWithText("Close").performClick()
        assertEquals(3, dismissed)
        assertNull(nextStartedAction())
    }
}

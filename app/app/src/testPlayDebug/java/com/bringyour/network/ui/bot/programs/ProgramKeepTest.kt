package com.bringyour.network.ui.bot.programs

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A program that a removed device turned off: a text is kept only after the person's yes, and its schedule says why it is off. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w400dp-h2400dp")
class ProgramKeepTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val kept = mutableListOf<String>()
    private val actions = object : ProgramActions {
        override fun keepText(version: String) { kept += version }
    }
    private val item = ProgramItem(
        key = "tidy", name = "Tidy code", kindId = Sdk.SidecarProgramKindPrompt, status = WorkStatus(Sdk.SidecarWorkNoRuns), notChecked = true,
    )

    private fun words(id: Int, vararg values: Any) = application.getString(id, *values)

    private fun has(text: String, count: Int = 1) = compose.onAllNodesWithText(text, substring = true).assertCountEquals(count)

    private fun show(page: ProgramPageUi) = compose.setContent {
        URNetworkTheme {
            ProgramFrame(
                ProgramUi(programId = "tidy", read = PageRead(KitShown(KitBody.Content)), page = page),
                SidecarHostState.Online, actions, object : ProgramLinks {}, onBack = {},
            )
        }
    }

    @Test
    fun aTextIsKeptOnlyAfterTheQuestion() {
        val text = ProgramTextUi(
            "v2", deviceName = "nas", savedAtMillis = 1_798_000_000_000, notChecked = true, name = "Newer text", description = "",
            plans = listOf(ProgramTextPlanUi("writer", "opus")),
        )
        show(ProgramPageUi(item = item, description = "", notChecked = ProgramNotCheckedUi("nas", listOf(text))))
        has(words(R.string.programs_not_checked_body, "nas"))
        has(words(R.string.programs_text_not_checked))
        compose.onNodeWithText(words(R.string.programs_keep)).performClick()
        assertEquals(emptyList<String>(), kept)
        has(words(R.string.programs_keep_plan, "writer", "opus"))
        compose.onAllNodesWithText(words(R.string.programs_keep)).onLast().performClick()
        assertEquals(listOf("v2"), kept)
    }

    @Test
    fun whereItCannotBeChosenHereItSaysSo() {
        show(
            ProgramPageUi(
                item = item, description = "", notChecked = ProgramNotCheckedUi(),
                times = ProgramTimes("s", 0, paused = false, monthSavingNanoUsd = 0, offDeviceId = "d"),
            ),
        )
        has(words(R.string.programs_not_checked_elsewhere))
        has(words(R.string.programs_schedule_off_removed, words(R.string.programs_removed_device)))
        has(words(R.string.programs_keep), 0)
    }
}

package com.bringyour.network.ui.bot.programs

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import com.bringyour.network.R
import com.bringyour.network.ui.theme.URNetworkTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A task file that can't be read is named under the counts, also where too few tasks stop the teaching. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w400dp-h1600dp")
class TeachUnreadTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val blocked = TeachPlan(
        library = "example.org/ratelimit", skillPaths = emptyList(), minedCount = 1, ownCount = 0, draftedFromCount = 0, measuredOnCount = 1,
        neededCount = 6, runCount = 0, costNanoUsd = 0, asksOverNanoUsd = 0, ownTasksPath = ".ur/evals/tasks/",
    )

    private fun show(teach: TeachPlan) = compose.setContent { URNetworkTheme { Column { TeachRows(teach) } } }

    private fun has(text: String, count: Int = 1) = compose.onAllNodesWithText(text, substring = true).assertCountEquals(count)

    @Test
    fun theFilesAreNamed() {
        show(blocked.copy(unreadTasks = listOf("broken.yaml")))
        has(application.getString(R.string.templates_teach_unread))
        has("broken.yaml")
        has(application.getString(R.string.templates_teach_unread_how))
    }

    @Test
    fun withNoneNothingIsSaid() {
        show(blocked)
        has(application.getString(R.string.templates_teach_unread), 0)
    }
}

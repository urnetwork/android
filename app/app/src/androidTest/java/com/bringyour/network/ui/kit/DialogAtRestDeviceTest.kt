package com.bringyour.network.ui.kit

import android.view.View
import android.view.ViewTreeObserver
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.bringyour.network.ui.account.team.TeamDeletionQuestion
import com.bringyour.network.ui.account.team.TeamDeletionUi
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A dialog that nobody touches asks for no layout and draws nothing: one that
 * went round and round would drain the battery while it stands there. The
 * phone's own clock runs it, not a test's.
 */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class DialogAtRestDeviceTest {

    @Test
    fun theQuestionWithAFieldRests() = rests { Question(networkName = "Example Team") }

    // its words are cut, so "More below" lies over them
    @Test
    fun aQuestionThatIsCutRests() = rests { Question(networkName = "Example Team ".repeat(120)) }

    @Composable
    private fun Question(networkName: String) = TeamDeletionQuestion(
        TeamDeletionUi(1, Sdk.SidecarTeamStepConfirm, "00000000-0000-4000-8000-000000000001", networkName, canConfirm = false, error = null),
        needsBackup = false, onBackUp = {}, onName = {}, onCancel = {}, onConfirm = {},
    )

    private fun rests(question: @Composable () -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { it.setContent { URNetworkTheme { question() } } }
            val until = System.currentTimeMillis() + OPEN_MILLIS
            var dialog: View? = null
            while (dialog == null && System.currentTimeMillis() < until) {
                Thread.sleep(200)
                // its window, over the page's
                instrumentation.runOnMainSync { dialog = WindowInspector.getGlobalWindowViews().getOrNull(1)?.takeIf { it.isLaidOut } }
            }
            assertTrue("the dialog opened", dialog != null)
            Thread.sleep(SETTLE_MILLIS)
            var layouts = 0
            var draws = 0
            val laidOut = ViewTreeObserver.OnGlobalLayoutListener { layouts++ }
            val drawn = ViewTreeObserver.OnDrawListener { draws++ }
            instrumentation.runOnMainSync { dialog!!.viewTreeObserver.run { addOnGlobalLayoutListener(laidOut); addOnDrawListener(drawn) } }
            Thread.sleep(REST_MILLIS)
            assertEquals("layouts and draws in ${REST_MILLIS / 1000} s", "0 and 0", "$layouts and $draws")
            // and what is asked for is counted
            instrumentation.runOnMainSync { dialog!!.run { requestLayout(); invalidate() } }
            Thread.sleep(REST_MILLIS)
            assertTrue("one layout asked for: $layouts and $draws", layouts in 1..2 && draws in 1..3)
        }
    }

    private companion object {
        const val OPEN_MILLIS = 60_000L
        const val SETTLE_MILLIS = 5_000L
        const val REST_MILLIS = 5_000L
    }
}

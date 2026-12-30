package com.bringyour.network.ui.bot.tuning

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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

/** A tuning after an update, and one without a result, whose measures can still be sent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w400dp-h2400dp")
class TuningUnfinishedTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private val sent = mutableListOf<String>()

    private val actions = object : ModelTuningActions {
        override fun refresh() = Unit
        override fun openStart() = Unit
        override fun closeStart() = Unit
        override fun begin(limit: String) = Unit
        override fun stop(tuningId: String) = Unit
        override fun goOn(tuningId: String, limit: String) = Unit
        override fun use(tuningId: String) = Unit
        override fun goBack(tuningId: String) = Unit
        override fun forget(tuningId: String) = Unit
        override fun openSend(tuningId: String) { sent += tuningId }
        override fun closeSend() = Unit
        override fun setWithName(withName: Boolean) = Unit
        override fun setText(text: String) = Unit
        override fun send(digest: String) = Unit
        override fun sendAnyway(digest: String) = Unit
        override fun clearFailed() = Unit
    }

    private fun words(id: Int) = application.getString(id)

    private fun has(id: Int, count: Int = 1) = compose.onAllNodesWithText(words(id)).assertCountEquals(count)

    private fun show(ui: ModelTuningUi) = compose.setContent {
        URNetworkTheme { ModelTuningPage(ui, actions, openSupport = null, SidecarHostState.Online, named = false) }
    }

    private val paused = ModelTuningUi(
        PageRead(KitShown(KitBody.Content)), "DeepSeek R2", state = Sdk.SidecarTuningPaused, tuningId = "t1",
        firstActId = Sdk.SidecarTuningActGoOn, canGoOn = true,
    )

    @Test
    fun afterAnUpdateWhatWasMeasuredCanBeSent() {
        show(paused.copy(updated = true, unfinished = TuningUnfinishedUi(runs = 4, canSend = true)))
        has(R.string.tuning_updated_app)
        has(R.string.tuning_unfinished)
        compose.onNodeWithText(words(R.string.tuning_send_title)).performClick()
        assertEquals(listOf("t1"), sent)
    }

    @Test
    fun aPauseWithNothingMeasuredSaysNeither() {
        show(paused)
        has(R.string.tuning_updated_app, 0)
        has(R.string.tuning_unfinished, 0)
        has(R.string.tuning_send_title, 0)
    }
}

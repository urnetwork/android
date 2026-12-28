package com.bringyour.network.ui.account.storage

import android.app.Application
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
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

/** The Go compiler that an app without one downloaded, on Storage: what it is for, and Delete. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS-w840dp-h1600dp")
class GoCompilerRowTest {
    @get:Rule val compose = createComposeRule()
    private val application = ApplicationProvider.getApplicationContext<Application>()
    private var removed = 0
    private val actions = object : StorageActions {
        override fun removeCompiler() { removed += 1 }
    }
    private val kept = GoCompilerUi(PageRead(KitShown(KitBody.Content)), byteCount = 48_000_000, canRemove = true)
    private var compiler by mutableStateOf<GoCompilerUi?>(kept)

    private fun words(@StringRes id: Int) = application.getString(id)
    private fun row() = compose.onNodeWithText(words(R.string.go_app_compiler))
    private fun delete() = compose.onNode(hasText(words(R.string.delete)) and hasClickAction())
    private fun says(@StringRes id: Int) = compose.onNodeWithText(words(id), substring = true).assertExists()

    private fun show(read: KitBody = KitBody.Content) = compose.setContent {
        URNetworkTheme {
            StorageFrame(
                StorageUi(PageRead(KitShown(read)), StoragePlace(Sdk.SidecarStorageWhereHosted)), SidecarHostState.Online, actions, StorageLinks(), onBack = {}, compiler = compiler,
            )
        }
    }

    private fun change(next: GoCompilerUi?) {
        compose.runOnIdle { compiler = next }
        compose.waitForIdle()
    }

    @Test
    fun itIsDeletedAtOnceAsTheNextBuildAsksForItAgain() {
        show()
        says(R.string.go_app_tools_kept_device)
        delete().performClick()
        compose.runOnIdle { assertEquals(1, removed) }
        change(kept.copy(canRemove = false, removing = true))
        delete().assertDoesNotExist()
    }

    @Test
    fun whyItStaysIsSaidInItsRow() {
        show()
        change(kept.copy(errorId = Sdk.SidecarGoAppErrorNotAllowed))
        says(R.string.go_app_compiler_busy)
        change(kept.copy(errorId = Sdk.SidecarStaleOffline))
        says(R.string.connected_apps_unconfirmed)
        change(kept.copy(errorId = Sdk.SidecarGoAppErrorFailed, errorText = "remove: busy"))
        compose.onNodeWithText("remove: busy", substring = true).assertExists()
    }

    // the space it takes is this phone's, whatever the storage says
    @Test
    fun itIsThereWhileTheStorageCannotBeRead() {
        show(KitBody.Failed)
        row().assertExists()
    }

    @Test
    fun anAppThatBroughtItsOwnHasNoRow() {
        show()
        for (body in listOf(KitBody.Empty, KitBody.Unavailable, KitBody.Skeleton)) {
            change(kept.copy(read = PageRead(KitShown(body))))
            row().assertDoesNotExist()
        }
        change(null)
        row().assertDoesNotExist()
    }
}

package com.bringyour.network.ui.kit

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.programs.reviewProblemWords
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/** Where a person's storage can't be used, a page and a review say why in place of their own words. */
@Config(qualifiers = WindowSizes.COMPACT)
class StorageWordsTest : ScreenshotTest() {

    private val reasons = mapOf(
        Sdk.SidecarVaultNotReady to R.string.storage_being_set_up,
        Sdk.SidecarVaultOtherDevice to R.string.storage_finish_first_device,
        Sdk.SidecarVaultKeyWaiting to R.string.storage_key_other_device,
        Sdk.SidecarVaultKeyNoDevice to R.string.storage_key_no_device,
        Sdk.SidecarStorageSwitching to R.string.storage_moving,
        Sdk.SidecarStorageSwitchingWaits to R.string.storage_moving_waits_unnamed,
    )

    @Test
    fun aPageAndAReviewSayTheStoragesReason() {
        val pages = mutableMapOf<String, KitReadWords>()
        val reviews = mutableMapOf<String, String?>()
        val texts = mutableMapOf<String, String>()
        compose.setContent {
            for ((id, words) in reasons) {
                pages[id] = pageWordsOf(id)
                reviews[id] = reviewProblemWords(id)
                texts[id] = stringResource(words)
            }
        }
        compose.runOnIdle {
            for (id in reasons.keys) {
                val words = checkNotNull(pages[id])
                assertEquals(id, listOf(texts[id], texts[id]), listOf(words.failed, words.unavailable))
                assertEquals(id, "Not allowed.", words.notAllowed)
                assertEquals(id, texts[id], reviews[id])
            }
        }
    }

    @Test
    fun anyOtherReasonKeepsThePagesOwnWords() {
        var words: KitReadWords? = null
        compose.setContent { words = pageWordsOf("limit_storage") }
        compose.runOnIdle { assertEquals(listOf("Couldn’t load it.", "It isn’t here."), listOf(words?.failed, words?.unavailable)) }
    }

    @Test
    fun aMoveNamesTheDeviceThatItWaitsForAndCutsALongName() {
        val names = listOf("Kitchen laptop", "n".repeat(200))
        val said = mutableListOf<String?>()
        val expected = mutableListOf<String>()
        compose.setContent {
            for (name in names) said += storageWords(Sdk.SidecarStorageSwitchingWaits, name)
            for (name in listOf(names[0], "n".repeat(39) + "…")) {
                expected += stringResource(R.string.storage_moving_waits, pageName(name))
            }
        }
        compose.runOnIdle { assertEquals(expected, said) }
    }

    @Composable
    private fun pageWordsOf(errorId: String) = pageWords(
        PageRead(KitShown(KitBody.Failed), errorId = errorId),
        SidecarHostState.Online,
        empty = "",
        failed = "Couldn’t load it.",
        notAllowed = "Not allowed.",
        unavailable = "It isn’t here.",
    )
}

package com.bringyour.network.ui.bot.kept

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Unsaved work: what is said of each refusal of a push or a delete. */
class KeptWordsTest {

    private val ownIds = listOf(
        Sdk.SidecarKeptRefusedBusy, Sdk.SidecarKeptRefusedNotListed, Sdk.SidecarKeptRefusedNothing, Sdk.SidecarKeptRefusedChanged,
        Sdk.SidecarKeptRefusedHost, Sdk.SidecarKeptRefusedUncertain,
    )

    // those of a git host that a push from here can meet
    private val hostIds = listOf(
        Sdk.SidecarGitRefusedCantRead, Sdk.SidecarGitRefusedHostChanged, Sdk.SidecarGitRefusedKeyWaiting, Sdk.SidecarGitRefusedNoKey,
        Sdk.SidecarGitRefusedNotFound, Sdk.SidecarGitRefusedOff, Sdk.SidecarGitRefusedUnavailable, Sdk.SidecarGitRefusedUnreachable,
    )

    @Test
    fun eachRefusalHasWordsOfItsOwn() {
        val words = (ownIds + hostIds).map(::keptRefusalWords)
        assertEquals(words.size, words.toSet().size)
        // a word that names a host has no id of its own here
        assertFalse(words.contains(0))
        assertFalse(words.contains(R.string.something_went_wrong))
        for (id in listOf(Sdk.SidecarGitRefusedFailed, "a newer one")) assertEquals(R.string.something_went_wrong, keptRefusalWords(id))
    }
}

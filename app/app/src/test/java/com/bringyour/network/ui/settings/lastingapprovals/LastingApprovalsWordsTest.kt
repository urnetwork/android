package com.bringyour.network.ui.settings.lastingapprovals

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Lasting approvals: every kind, group and outcome that the sdk can name has words, and a newer one says nothing untrue. */
class LastingApprovalsWordsTest {

    private val kinds = listOf(
        Sdk.SidecarStandingKindProgramShare, Sdk.SidecarStandingKindProgramSchedule, Sdk.SidecarStandingKindRepository,
        Sdk.SidecarStandingKindAlwaysFinish, Sdk.SidecarStandingKindListen, Sdk.SidecarStandingKindPublish, Sdk.SidecarStandingKindForward,
        Sdk.SidecarStandingKindRoute, Sdk.SidecarStandingKindDevice, Sdk.SidecarStandingKindNetwork, Sdk.SidecarStandingKindAccess,
        // what a person started themselves (d3a39e5ac), mail to an unverified server (4d3f7f12b) and the outside assistants (156fb3fe1)
        Sdk.SidecarStandingKindExpose, Sdk.SidecarStandingKindEgress, Sdk.SidecarStandingKindGroupAddress,
        Sdk.SidecarStandingKindSpendingLimit, Sdk.SidecarStandingKindMailServer, Sdk.SidecarStandingKindAssistant,
    )

    @Test
    fun eachKindHasWordsOfItsOwn() {
        assertEquals(kinds.toSet(), lastingKinds.keys)
        assertEquals(kinds.size, lastingKinds.values.toSet().size)
        // a template is named by the act it repeats
        assertNull(lastingKinds[Sdk.SidecarStandingKindTemplate])
    }

    @Test
    fun eachGroupHasWordsOfItsOwn() {
        val groups = listOf(
            Sdk.SidecarStandingGroupPrograms, Sdk.SidecarStandingGroupRepositories, Sdk.SidecarStandingGroupRepeated,
            Sdk.SidecarStandingGroupDevices, Sdk.SidecarStandingGroupNetworks, Sdk.SidecarStandingGroupAssistants,
        )
        assertEquals(groups.size, groups.map(::lastingGroupWords).toSet().size)
    }

    // only the ids that mean it say that something was taken back
    @Test
    fun onlyWhatWasTakenBackSaysSo() {
        val done = listOf(Sdk.SidecarStandingOutcomeDone, Sdk.SidecarStandingOutcomeDoneUntold, Sdk.SidecarStandingOutcomeGone).map(::lastingOutcomeWords)
        assertEquals(done.size, done.toSet().size)
        val others = listOf(
            Sdk.SidecarStandingOutcomeElsewhere, Sdk.SidecarStandingOutcomeDevice, Sdk.SidecarStandingOutcomeUnread,
            Sdk.SidecarStandingOutcomeOffline, Sdk.SidecarStandingOutcomeNotConfirmed, Sdk.SidecarStandingOutcomeNoKey,
            Sdk.SidecarStandingOutcomeUnsure, Sdk.SidecarStandingOutcomeStillThere, "a newer one", "",
        )
        for (id in others) for (words in done) assertNotEquals(id, words, lastingOutcomeWords(id))
        assertEquals(R.string.approvals_lasting_still, lastingOutcomeWords("a newer one"))
        assertNotEquals(lastingOutcomeWords(Sdk.SidecarStandingOutcomeUnsure), lastingOutcomeWords(Sdk.SidecarStandingOutcomeStillThere))
    }
}

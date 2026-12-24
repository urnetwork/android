package com.bringyour.network.ui.bot.programs

import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test

/** T15 and T16: what the page shows, and where Back goes, in each state the sdk's controller gives. */
class ArchiveStepTest {
    private val contents = ArchiveContents(
        name = "Weekly report", description = "", goal = "", agents = listOf("writer" to "claude"), history = false, counts = emptyList(),
        binary = emptyList(), removed = emptyList(), removedCount = 0, byteCount = 1, audienceId = "", link = "", warningId = "", untilIndexer = false,
        lines = emptyList(), servers = emptyList(),
    )
    private val proposal = Proposal(
        version = 1, name = "Report", description = "", goal = "Report", model = "claude", untrusted = true, agents = emptyList(), edges = emptyList(),
        citations = emptyList(), canAccept = true, accepted = false,
    )
    private val terms = EditorTerms(goal = "Report", model = "claude", allowHistory = false)

    private fun review(stageId: String) = ReviewUi(stageId = stageId, version = 1)

    @Test
    fun `the whole program's choices stay above what leaves until it is sent`() {
        val opened = ArchiveUi()
        val reviewed = opened.copy(review = review(Sdk.SidecarReviewStageReview), contents = contents)
        for (ui in listOf(opened, reviewed, reviewed.copy(history = true), reviewed.copy(review = review(Sdk.SidecarReviewStageForm), contents = null))) {
            assertEquals(ArchiveStep.Choices, ui.step)
            assertEquals(true, ui.leaves)
        }
        for (stageId in listOf(Sdk.SidecarReviewStagePending, Sdk.SidecarReviewStageDone)) {
            val sent = reviewed.copy(review = review(stageId))
            assertEquals(ArchiveStep.Contents, sent.step)
            assertEquals(true, sent.leaves)
        }
    }

    @Test
    fun `a smaller program takes its steps in turn and Back goes to the one before`() {
        val form = ArchiveUi(forGoal = true, goal = "Report")
        assertEquals(ArchiveStep.Choices to true, form.step to form.leaves)
        val editor = form.copy(editorTerms = terms)
        assertEquals(ArchiveStep.Editor to false, editor.step to editor.leaves)
        val proposed = editor.copy(proposal = proposal)
        assertEquals(ArchiveStep.Proposal to false, proposed.step to proposed.leaves)
        val reviewed = proposed.copy(review = review(Sdk.SidecarReviewStageReview), contents = contents)
        assertEquals(ArchiveStep.Contents to false, reviewed.step to reviewed.leaves)
        val done = reviewed.copy(review = review(Sdk.SidecarReviewStageDone))
        assertEquals(ArchiveStep.Contents to true, done.step to done.leaves)
    }

    @Test
    fun `whom the link is for is picked until it is sent and only where the network allows more than one`() {
        val members = ArchiveUi(audienceId = Sdk.SidecarShareTeam, audienceIds = listOf(Sdk.SidecarShareTeam))
        assertEquals(false, members.picksAudience)
        val both = members.copy(audienceIds = listOf(Sdk.SidecarShareTeam, Sdk.SidecarShareAnyone), review = review(Sdk.SidecarReviewStageReview))
        assertEquals(true, both.picksAudience)
        for (stageId in listOf(Sdk.SidecarReviewStagePending, Sdk.SidecarReviewStageDone)) {
            assertEquals(false, both.copy(review = review(stageId)).picksAudience)
        }
    }

    @Test
    fun `no one is named and no choice is left where the review names someone this version has no word for`() {
        val unknown = ArchiveUi(review = ReviewUi(problemId = Sdk.SidecarReviewProblemRefused))
        assertEquals(false, unknown.picksAudience)
        assertEquals(LinkFor.Unsaid, unknown.linkFor)
        assertEquals(LinkFor.Unsaid, unknown.copy(contents = contents.copy(audienceId = "partners")).linkFor)
    }

    @Test
    fun `what was picked claims nothing until its review says it`() {
        val picked = ArchiveUi(
            audienceId = Sdk.SidecarShareAnyone, audienceIds = listOf(Sdk.SidecarShareTeam, Sdk.SidecarShareAnyone), review = ReviewUi(reviewing = true),
        )
        assertEquals(LinkFor.Unsaid, picked.linkFor)
        assertEquals(LinkFor.AnyAccount, picked.copy(contents = contents.copy(audienceId = Sdk.SidecarShareAnyone)).linkFor)
    }

    @Test
    fun `only the core's two words say whom a link is for`() {
        assertEquals(LinkFor.Members, linkFor(Sdk.SidecarShareTeam))
        assertEquals(LinkFor.AnyAccount, linkFor(Sdk.SidecarShareAnyone))
        for (audienceId in listOf(null, "", "friends", "Team", "anyone ")) assertEquals(LinkFor.Unsaid, linkFor(audienceId))
        assertEquals(LinkFor.Unsaid, ArchiveUi().linkFor)
        assertEquals(LinkFor.Members, ArchiveUi(contents = contents.copy(audienceId = Sdk.SidecarShareTeam)).linkFor)
    }
}

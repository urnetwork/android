package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.settings.lastingapprovals.LastingApproval
import com.bringyour.network.ui.settings.lastingapprovals.LastingApprovalFrame
import com.bringyour.network.ui.settings.lastingapprovals.LastingApprovalsActions
import com.bringyour.network.ui.settings.lastingapprovals.LastingApprovalsFrame
import com.bringyour.network.ui.settings.lastingapprovals.LastingApprovalsPage
import com.bringyour.network.ui.settings.lastingapprovals.LastingApprovalsUi
import com.bringyour.network.ui.settings.lastingapprovals.LastingEnded
import com.bringyour.network.ui.settings.lastingapprovals.LastingGroup
import com.bringyour.network.ui.settings.lastingapprovals.LastingNotice
import com.bringyour.network.ui.settings.lastingapprovals.LastingReview
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** Settings > Lasting approvals (owner decision 1277), over sample values: no computer, host or repository here is anybody's. */
class LastingApprovalsScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun empty() = list("lasting-approvals-empty", LastingApprovalsUi(PageRead(kitShown("empty", "", false))))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun everyKind() = list("lasting-approvals-kinds", sample)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-" + WindowSizes.COMPACT)
    fun everyKindRightToLeft() = list("lasting-approvals-rtl", sample)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT, fontScale = 2f)
    fun largestText() = list("lasting-approvals-large-text", sample.copy(approvals = sample.approvals.take(4)))

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun inGroups() = page("lasting-approvals-groups", many(40).copy(grouped = true, selected = many(40).approvals[1]))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun searched() = list(
        "lasting-approvals-large",
        many(180).let { ui ->
            ui.copy(large = true, more = true, filterId = Sdk.SidecarStandingGroupPrograms, query = "report", matchCount = 60, approvals = ui.approvals.take(20))
        },
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun noneFound() = list("lasting-approvals-none-found", many(180).copy(large = true, query = "nothing like it", matchCount = 0, approvals = emptyList()))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun offline() = list(
        "lasting-approvals-offline",
        sample.copy(read = PageRead(kitShown("content", "offline", false), AT), approvals = sample.approvals.take(3)),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun someUnread() = list("lasting-approvals-some-unread", sample.copy(someUnread = true, cut = true, approvals = sample.approvals.take(3)))

    // nothing stands, and what was taken back is still there to read
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun takenBack() = list(
        "lasting-approvals-ended",
        LastingApprovalsUi(
            PageRead(kitShown("empty", "", false)),
            ended = sample.approvals.take(3).map { LastingEnded("e" + it.key, it, "Studio Mac", AT) } +
                LastingEnded("e9", sample.approvals[4], "", AT),
            moreEnded = true,
            notice = LastingNotice(Sdk.SidecarStandingOutcomeDone, sample.approvals[0]),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun question() = page("lasting-approvals-question", sample.copy(review = LastingReview("r1", sample.approvals[0])))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun questionOfARepository() = page("lasting-approvals-question-repository", sample.copy(review = LastingReview("r2", sample.approvals[2])))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun questionOfAccess() = page("lasting-approvals-question-access", sample.copy(review = LastingReview("r3", sample.approvals[9])))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun openedOne() = detail("lasting-approvals-one", sample.approvals[5].copy(tainted = true))

    // approved on the computer that asked, with the key it holds
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun ownKey() = detail("lasting-approvals-own-key", sample.approvals[9].copy(approvedOnName = "Dana’s laptop", ownKey = true))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun takingBack() = detail("lasting-approvals-taking-back", sample.approvals[1].copy(canTakeBack = false, takingBack = true))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unsure() = detail("lasting-approvals-unsure", sample.approvals[0].copy(outcomeId = Sdk.SidecarStandingOutcomeUnsure))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun notConfirmed() = detail("lasting-approvals-not-confirmed", sample.approvals[0].copy(outcomeId = Sdk.SidecarStandingOutcomeNotConfirmed))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun endsElsewhere() = detail(
        "lasting-approvals-elsewhere",
        sample.approvals[3].copy(canTakeBack = false, blockedId = Sdk.SidecarStandingBlockedElsewhere, endsOnName = "Studio Mac"),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun adminEndsIt() = detail("lasting-approvals-admin", sample.approvals[10].copy(canTakeBack = false, blockedId = Sdk.SidecarStandingBlockedAdmin))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun approverEndsIt() = detail("lasting-approvals-approver", sample.approvals[9].copy(canTakeBack = false, blockedId = Sdk.SidecarStandingBlockedApprover))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun notFromHere() = detail(
        "lasting-approvals-device",
        sample.approvals[8].copy(
            canTakeBack = false, blockedId = Sdk.SidecarStandingBlockedDevice, outcomeId = Sdk.SidecarStandingOutcomeDevice, approvedAtMillis = 0,
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun unavailable() = list("lasting-approvals-failed", LastingApprovalsUi(PageRead(KitShown(KitBody.Failed, retry = true))))

    /** Owner decision 1472: what lasts and is approved with the computer's own unlock too. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun whatThePersonStarted() = list(
        "lasting-approvals-started",
        sample.copy(
            count = 4, matchCount = 4,
            groups = listOf(LastingGroup(Sdk.SidecarStandingGroupDevices, 5)),
            approvals = listOf(
                one("m", Sdk.SidecarStandingKindExpose, Sdk.SidecarStandingGroupDevices, "8080, 192.0.2.0/24"),
                one("n", Sdk.SidecarStandingKindEgress, Sdk.SidecarStandingGroupDevices).copy(egressModeId = Sdk.SidecarStandingEgressExits),
                one("o", Sdk.SidecarStandingKindGroupAddress, Sdk.SidecarStandingGroupDevices, "billing@dana.example"),
                one("p", Sdk.SidecarStandingKindSpendingLimit, Sdk.SidecarStandingGroupDevices, "$10.00")
                    .copy(periodId = Sdk.SidecarStandingPeriodDay, forAgentName = "Researcher"),
                one("q", Sdk.SidecarStandingKindMailServer, Sdk.SidecarStandingGroupDevices, "mail.example"),
            ),
        ),
    )

    private fun list(name: String, ui: LastingApprovalsUi) =
        window(name) { LastingApprovalsFrame(ui, SidecarHostState.Online, NoLastingActions, onBack = {}) }

    private fun page(name: String, ui: LastingApprovalsUi) =
        window(name) { LastingApprovalsPage(ui, SidecarHostState.Online, NoLastingActions, onBack = {}) }

    private fun detail(name: String, approval: LastingApproval) = window(name) { LastingApprovalFrame(approval, NoLastingActions) }

    private fun window(name: String, content: @Composable () -> Unit) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.ACCOUNT_CONTAINER, tabs = TopLevelTabs.open) { content() } }
        compose.captureWindow(name)
    }

    private companion object {
        const val AT = 1_772_444_460_000L
        const val DAY = 86_400_000L
        val content = PageRead(KitShown(KitBody.Content), AT)

        fun one(
            key: String, kindId: String, groupId: String, name: String = "", device: String = "Dana’s laptop", target: String = "",
            action: String = "", host: String = "", until: Long = 0, uses: Long = 0, left: Long = 0, cloud: Boolean = false, agent: String = "",
        ) = LastingApproval(
            key = key, kindId = kindId, groupId = groupId, name = name, hostName = host, actionId = action, deviceName = device,
            targetDeviceName = target, agentName = agent, approvedOnName = "Studio Mac", approvedAtMillis = AT - DAY, expiresAtMillis = until,
            useCount = uses, useLeftCount = left, cloudComputers = cloud, canTakeBack = true,
        )

        val sample = LastingApprovalsUi(
            read = content,
            count = 12,
            matchCount = 12,
            groups = listOf(
                LastingGroup(Sdk.SidecarStandingGroupPrograms, 2), LastingGroup(Sdk.SidecarStandingGroupRepositories, 2),
                LastingGroup(Sdk.SidecarStandingGroupRepeated, 1), LastingGroup(Sdk.SidecarStandingGroupDevices, 6),
                LastingGroup(Sdk.SidecarStandingGroupNetworks, 1),
            ),
            approvals = listOf(
                one("a", Sdk.SidecarStandingKindProgramShare, Sdk.SidecarStandingGroupPrograms, "Weekly report", host = "report.dana.example"),
                one("b", Sdk.SidecarStandingKindProgramSchedule, Sdk.SidecarStandingGroupPrograms, "Tidy the notes"),
                one("c", Sdk.SidecarStandingKindRepository, Sdk.SidecarStandingGroupRepositories, "git.example/dana/notes", cloud = true),
                one("d", Sdk.SidecarStandingKindAlwaysFinish, Sdk.SidecarStandingGroupRepositories, "git.example/dana/site"),
                one(
                    "e", Sdk.SidecarStandingKindTemplate, Sdk.SidecarStandingGroupRepeated, "mail.example", action = "mail_send",
                    until = AT + 7 * DAY, uses = 20, left = 12, agent = "Researcher",
                ),
                one("f", Sdk.SidecarStandingKindListen, Sdk.SidecarStandingGroupDevices, "preview", until = AT + DAY, agent = "Builder"),
                one("g", Sdk.SidecarStandingKindPublish, Sdk.SidecarStandingGroupDevices, "site.dana.example"),
                one("h", Sdk.SidecarStandingKindForward, Sdk.SidecarStandingGroupDevices, target = "Studio Mac"),
                one("i", Sdk.SidecarStandingKindRoute, Sdk.SidecarStandingGroupDevices, target = "Studio Mac"),
                one("j", Sdk.SidecarStandingKindDevice, Sdk.SidecarStandingGroupDevices, target = "Studio Mac", until = AT + DAY),
                one("k", Sdk.SidecarStandingKindNetwork, Sdk.SidecarStandingGroupNetworks),
                one("l", "a newer kind", Sdk.SidecarStandingGroupDevices, target = "Studio Mac"),
            ),
        )

        fun many(count: Int): LastingApprovalsUi {
            val approvals = (0 until count).map { index ->
                when (index * 3 / count) {
                    0 -> one("p$index", Sdk.SidecarStandingKindProgramSchedule, Sdk.SidecarStandingGroupPrograms, "Report ${index + 1}")
                    1 -> one("r$index", Sdk.SidecarStandingKindRepository, Sdk.SidecarStandingGroupRepositories, "git.example/dana/notes-${index + 1}")
                    else -> one("d$index", Sdk.SidecarStandingKindListen, Sdk.SidecarStandingGroupDevices, "preview-${index + 1}")
                }
            }
            return LastingApprovalsUi(
                read = content, count = count.toLong(), matchCount = count.toLong(), approvals = approvals,
                groups = approvals.groupBy { it.groupId }.map { (id, rows) -> LastingGroup(id, rows.size.toLong()) },
            )
        }
    }
}

private object NoLastingActions : LastingApprovalsActions

package com.bringyour.network.ui.kit

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.bringyour.network.screenshots.ScreenshotTest
import com.bringyour.network.screenshots.WindowSizes
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.account.team.TeamPeopleActions
import com.bringyour.network.ui.account.team.TeamRemovalSheet
import com.bringyour.network.ui.account.team.TeamRemovalUi
import com.bringyour.network.ui.account.team.TeamSignsOut
import com.bringyour.network.ui.account.team.TeamWaitingActions
import com.bringyour.network.ui.account.team.TeamWaitingDevice
import com.bringyour.network.ui.account.team.TeamWaitingRequest
import com.bringyour.network.ui.account.team.TeamWaitingRequestFrame
import com.bringyour.network.ui.bot.git.GitActions
import com.bringyour.network.ui.bot.git.GitAsk
import com.bringyour.network.ui.bot.git.GitAskSheet
import com.bringyour.network.ui.bot.git.GitFingerprint
import com.bringyour.network.ui.bot.git.GitUi
import com.bringyour.network.ui.bot.models.ModelReset
import com.bringyour.network.ui.bot.models.ModelResetRowUi
import com.bringyour.network.ui.bot.models.ModelResetUi
import com.bringyour.network.ui.bot.models.ModelSettingsActions
import com.bringyour.network.ui.bot.models.modelTasks
import com.bringyour.network.ui.bot.programs.ImportActions
import com.bringyour.network.ui.bot.programs.ImportAgent
import com.bringyour.network.ui.bot.programs.ImportFile
import com.bringyour.network.ui.bot.programs.ImportFrame
import com.bringyour.network.ui.bot.programs.ImportUi
import com.bringyour.network.ui.bot.programs.ProgramActions
import com.bringyour.network.ui.bot.programs.ProgramRefineTerms
import com.bringyour.network.ui.bot.programs.ProgramUi
import com.bringyour.network.ui.bot.programs.RefineSheet
import com.bringyour.network.ui.bot.programs.ReviewUi
import com.bringyour.network.ui.bot.programs.Skill
import com.bringyour.network.ui.bot.programs.SkillFact
import com.bringyour.network.ui.bot.programs.SkillGetActions
import com.bringyour.network.ui.bot.programs.SkillGetFrame
import com.bringyour.network.ui.bot.programs.SkillGetUi
import com.bringyour.network.ui.bot.programs.SkillImport
import com.bringyour.network.ui.bot.programs.SkillImportActions
import com.bringyour.network.ui.bot.programs.SkillImportFrame
import com.bringyour.network.ui.bot.programs.SkillImportUi
import com.bringyour.network.ui.bot.programs.SkillOffer
import com.bringyour.network.ui.bot.programs.SkillPreview
import com.bringyour.network.ui.bot.programs.SkillTerms
import com.bringyour.network.ui.bot.programs.SkillUpdate
import com.bringyour.network.ui.bot.programs.SkillValues
import com.bringyour.network.ui.bot.review.DeliveriesActions
import com.bringyour.network.ui.bot.review.Delivery
import com.bringyour.network.ui.bot.review.DeliveryAct
import com.bringyour.network.ui.bot.review.DeliveryCard
import com.bringyour.network.ui.bot.review.DeliveryVerdict
import com.bringyour.network.ui.bot.sessions.BotSessionSwitch
import com.bringyour.network.ui.bot.sessions.BotSessionsActions
import com.bringyour.network.ui.bot.sessions.BotSwitchSheet
import com.bringyour.network.ui.burner.records.DnsRecord
import com.bringyour.network.ui.burner.records.FixSheet
import com.bringyour.network.ui.burner.records.RecordsActions
import com.bringyour.network.ui.burner.records.RecordsFix
import com.bringyour.network.ui.burner.records.RecordsUi
import com.bringyour.network.ui.settings.approvals.ApprovalField
import com.bringyour.network.ui.settings.approvals.ApprovalNote
import com.bringyour.network.ui.settings.approvals.ApprovalValue
import com.bringyour.network.ui.theme.URNetworkTheme
import com.bringyour.sdk.Sdk
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

/**
 * Each page and sheet whose yes is to words of another, or to what a thing
 * costs and who sees what, waits for their end (decisions 1155 and 1156;
 * PORTING-PROGRAMS.md and PORTING-GIT.md list the places). What the person
 * sets on it starts nothing again, and other words do.
 */
@Config(qualifiers = WindowSizes.COMPACT)
class KitYesWaitsTest : ScreenshotTest() {
    private val more get() = compose.onNodeWithText("More below")
    private val decided = mutableListOf<String>()
    private val read = PageRead(KitShown(KitBody.Content), updatedAtMillis = 1)
    private val reviewed = ReviewUi(stageId = Sdk.SidecarReviewStageReview, version = 1, canAct = true)

    // a title may have the same words
    private fun button(label: String) = compose.onNode(hasText(label) and hasClickAction())

    private fun show(content: @Composable () -> Unit) = compose.setContent { URNetworkTheme { Box(Modifier.fillMaxSize()) { content() } } }

    private fun waits(label: String) {
        button(label).assertIsNotEnabled().performClick()
        assertEquals(emptyList<String>(), decided)
        more.assertIsDisplayed()
    }

    private fun readsAndDecides(label: String, decision: String) {
        more.performClick()
        more.assertDoesNotExist()
        button(label).assertIsEnabled().performClick()
        assertEquals(listOf(decision), decided)
        decided.clear()
    }

    private fun agent(name: String) = ImportAgent(
        name = name, role = "Reads release notes", model = "model-a", needsModel = true, needsPlan = false, chosenModel = "", checkId = "", checkText = "",
        disclosureId = "", profile = "research", fileProfile = "research", tools = listOf("Web"), profileTools = false, droppedTools = emptyList(),
        fileBudget = null, budget = null, budgetLowered = false,
    )

    @Test
    fun anImportedProgramIsAddedOnceAllOfItWasShown() {
        val file = ImportFile(
            name = "Dependency watch", description = "Reads each new release.", templateOrigin = "", sha256 = "3f1c", agents = (1..12).map { agent("agent-$it") },
            models = listOf("model-b"), trigger = null, historyByteCount = null,
        )
        var ui by mutableStateOf(ImportUi(review = reviewed, file = file))
        show {
            ImportFrame(ui, object : ImportActions {
                override fun add(reviewVersion: Long) {
                    decided += "add $reviewVersion"
                }
            }, onBack = {})
        }
        waits("Add to programs")
        readsAndDecides("Add to programs", "add 1")
        // a model that the person picks is none of the file's words
        compose.runOnIdle { ui = ui.copy(review = reviewed.copy(version = 2), file = file.copy(agents = file.agents.map { it.copy(chosenModel = "model-b") })) }
        button("Add to programs").assertIsEnabled()
        compose.runOnIdle { ui = ui.copy(file = file.copy(sha256 = "77aa")) }
        waits("Add to programs")
    }

    private val values = SkillValues(
        name = "pdf-forms", source = "github.com/example/pdf-skills", ref = "main", commit = "9b1f2c4", harness = "claude", model = "model-a", size = "4 CPU, 8 GB",
        setupHosts = emptyList(), egress = "hosts", runtimeHosts = emptyList(), env = emptyList(), repository = "", onCount = 1, offCount = 0, idleStopMinutes = 15,
        setupMinutes = 20,
        budgetMonthNanoUsd = 20_000_000_000, licences = emptyList(), featured = false,
    )
    private val preview = SkillPreview(
        values = values, offer = SkillOffer("URnetwork", "Confidential", 42_000_000, "model-a", 180_000_000, 700_000_000, 40_000_000), groups = emptyList(), itemCount = 0,
        setupSites = (1..30).map { SkillFact("site-$it.example", "Packages") }, notices = emptyList(), reach = null,
    )
    private val skill = Skill(
        key = "pdf", name = "PDF forms", summary = "Fills, splits and reads PDF files.", detail = "", repository = "github.com/example/pdf-skills", commit = "9b1f2c4",
        date = "2026-12-19", harness = "claude", commands = emptyList(), sites = emptyList(), setupHosts = emptyList(), licences = emptyList(),
        pricePerHourNanoUsd = 42_000_000, imported = false, hasUpdate = false,
    )

    @Test
    fun aSkillIsTakenOnceAllOfItWasShown() {
        // before the review there is nothing to agree to
        var ui by mutableStateOf(SkillGetUi(read = read, skill = skill, preview = preview, review = ReviewUi(stageId = Sdk.SidecarReviewStageForm, canReview = true)))
        show {
            SkillGetFrame(ui, SidecarHostState.Online, object : SkillGetActions {
                override fun get(reviewVersion: Long) {
                    decided += "get $reviewVersion"
                }
            }, onBack = {})
        }
        more.assertDoesNotExist()
        button("Review").assertIsEnabled()
        compose.runOnIdle { ui = ui.copy(review = reviewed) }
        waits("Get")
        readsAndDecides("Get", "get 1")
        compose.runOnIdle { ui = ui.copy(review = reviewed.copy(version = 2), preview = preview.copy(values = values.copy(budgetMonthNanoUsd = 5_000_000_000))) }
        button("Get").assertIsEnabled()
        compose.runOnIdle { ui = ui.copy(preview = preview.copy(values = values.copy(commit = "77aa01b"))) }
        waits("Get")
    }

    @Test
    fun aSkillIsUpdatedOnceAllThatChangesWasShown() {
        val item = SkillImport(
            key = "i1", name = "pdf-forms", phaseId = Sdk.SidecarSkillPhaseRunning, values = values, spentNanoUsd = 0, limitNanoUsd = 20_000_000_000, period = "2026-12",
            pricePerHourNanoUsd = 42_000_000, commands = emptyList(), branches = emptyList(), usage = emptyList(), setupStep = "", log = "", warning = null,
            hasUpdate = true, canTalk = true, canStop = true, canRetry = false, canRaise = false,
        )
        val terms = SkillTerms(
            actId = Sdk.SidecarSkillActUpdate, name = "pdf-forms", commit = "9b1f2c4", pull = null, period = "2026-12", spentNanoUsd = 0, limitNanoUsd = 20_000_000_000,
            newLimitNanoUsd = 0, warning = null,
            update = SkillUpdate(after = preview, changes = emptyList(), itemsOn = emptyList(), itemsOff = emptyList(), licences = emptyList(), commits = emptyList(), files = emptyList()),
        )
        show {
            SkillImportFrame(
                SkillImportUi(read = read, item = item, actId = Sdk.SidecarSkillActUpdate, terms = terms, review = reviewed), SidecarHostState.Online,
                object : SkillImportActions {
                    override fun confirm(reviewVersion: Long) {
                        decided += "update $reviewVersion"
                    }
                },
                onBack = {},
            )
        }
        waits("Update")
        readsAndDecides("Update", "update 1")
    }

    private fun refine(terms: ProgramRefineTerms) = show {
        RefineSheet(ProgramUi("p1", read, refine = terms, review = reviewed), object : ProgramActions {
            override fun confirm(reviewVersion: Long) {
                decided += "confirm $reviewVersion"
            }
        })
    }

    private val refined = ProgramRefineTerms(
        on = true, model = "model-b", label = "No TEE", disclosure = (1..60).joinToString("\n") { "It sees line $it" }, termsId = "", cost = "About $0.02 a run", approval = "",
    )

    @Test
    fun refiningIsTurnedOnOnceItsNoticeWasShown() {
        refine(refined)
        waits("Turn on")
        readsAndDecides("Turn on", "confirm 1")
    }

    // a no never waits, in the lowest window either
    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun refiningIsTurnedOffAtOnce() {
        refine(refined.copy(on = false))
        more.assertDoesNotExist()
        button("Turn off").assertIsEnabled()
    }

    @Test
    fun theModelsAreResetOnceEachOfThemWasShown() {
        val rows = modelTasks.map { task ->
            ModelResetRowUi(task, "model-$task", "$2 a million", "No TEE", local = false, free = false, disclosures = (1..6).map { "What its provider can see, part $it, is said in a line of its own" })
        }
        val actions = Proxy.newProxyInstance(ModelSettingsActions::class.java.classLoader, arrayOf(ModelSettingsActions::class.java)) { self, method, given ->
            if (method.name == "confirmReset") decided += "reset ${given[0]}"
            if (method.name == "equals") self === given[0] else null
        } as ModelSettingsActions
        show { ModelReset(ModelResetUi(read, rows, revision = "r1", changed = false, saving = false), "", actions, SidecarHostState.Online) }
        waits("Reset to recommended")
        readsAndDecides("Reset to recommended", "reset r1")
        button("Cancel").assertIsEnabled()
    }

    // where a low window or a large text cuts it, a key is compared to its last letter first
    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun aHostsKeyMatchesOnceAllOfItWasShown() {
        val key = GitFingerprint("ED25519", "SHA256:" + "q7Zt".repeat(11))
        show {
            GitAskSheet(GitAsk(Sdk.SidecarGitAskHostKey, "git.example", "git.example/dana/notes", key), GitUi(read), object : GitActions {
                override fun confirmHost(fingerprint: String) {
                    decided += "confirm $fingerprint"
                }
            })
        }
        waits("It matches")
        button("Cancel").assertIsEnabled()
        readsAndDecides("It matches", "confirm " + key.text)
    }

    // of a card's four actions only the one that sends waits
    @Test
    fun aDeliveryIsSentAnywayOnceItsWordsWereShown() {
        val subject = (1..40).joinToString("\n") { "Line $it of what it sends" }
        val delivery = Delivery(
            key = "q1", revision = 1, runId = "run-1",
            review = DeliveryVerdict(Sdk.SidecarReviewSeverityMajor, "model-b", emptyList(), listOf(DeliveryAct("Mail", emptyList(), subject, emptyList(), emptyList())), "Mail", emptyList()),
            text = "", expiresAtMillis = 0, canSend = true, canRefuse = true, acting = false, problemId = "",
        )
        show {
            CompositionLocalProvider(LocalKitCardRoom provides 320.dp) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    DeliveryCard(delivery, object : DeliveriesActions {
                        override fun send(key: String, revision: Long) {
                            decided += "send $key $revision"
                        }
                    })
                }
            }
        }
        button("Send anyway").performScrollTo()
        waits("Send anyway")
        button("Don’t send").assertIsEnabled()
        readsAndDecides("Send anyway", "send q1 1")
    }

    // the number is compared to its last group, and that it doesn't match can be said at once
    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun aDeviceIsApprovedOnceItsWholeNumberWasShown() {
        val device = TeamWaitingDevice("d1", "m1", "kim@example.test", mine = true, raisedMillis = 0, signatures = 0, signaturesNeeded = 1, reasonId = "")
        var request by mutableStateOf(
            TeamWaitingRequest(
                id = 1, device = device, safetyNumber = (1..12).map { it.toString().padStart(5, '0') }, canApprove = true, readsId = Sdk.SidecarTeamDeviceReadsAll,
                mismatch = false, canRefuse = false, sending = false, error = null,
            ),
        )
        show {
            TeamWaitingRequestFrame(request, object : TeamWaitingActions {
                override fun approve(id: Long) {
                    decided += "approve $id"
                }
            }, onBack = {})
        }
        waits("It matches. Approve")
        button("It doesn’t match").assertIsEnabled()
        readsAndDecides("It matches. Approve", "approve 1")
        compose.runOnIdle { request = request.copy(safetyNumber = request.safetyNumber.reversed()) }
        waits("It matches. Approve")
        // it only warns then
        compose.runOnIdle { request = request.copy(mismatch = true) }
        more.assertDoesNotExist()
    }

    /** A browser: the page says that it shows what the site's code can do, and only then, with all of it read, can it be let in. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun aBrowserIsLetInOnlyAfterWhatItsCodeCanDo() {
        val device = TeamWaitingDevice("d1", "m1", "", mine = true, raisedMillis = 0, signatures = 0, signaturesNeeded = 1, reasonId = "", browser = true)
        val number = (1..12).map { it.toString().padStart(5, '0') }
        val said = mutableListOf<Long>()
        var request by mutableStateOf(
            TeamWaitingRequest(
                id = 1, device = device, safetyNumber = number, canApprove = false, readsId = Sdk.SidecarTeamDeviceReadsAll,
                mismatch = false, canRefuse = false, sending = false, error = null, browserNoteId = "does_admit_browser", browserNoteText = "This is a browser.",
            ),
        )
        show {
            TeamWaitingRequestFrame(request, object : TeamWaitingActions {
                override fun approve(id: Long) {
                    decided += "approve $id"
                }

                override fun browserNoteShown(id: Long) {
                    said += id
                    request = request.copy(canApprove = true)
                }
            }, onBack = {})
        }
        compose.onNodeWithText("This is a browser. While ur.io is open in it", substring = true).assertExists()
        compose.runOnIdle { assertEquals(listOf(1L), said) }
        waits("It matches. Approve")
        readsAndDecides("It matches. Approve", "approve 1")
        // the next request is said of anew, and a note that this build has no words for stands in English
        compose.runOnIdle { request = request.copy(id = 2, canApprove = false, browserNoteId = "made_up") }
        compose.onNodeWithText("This is a browser.").assertExists()
        compose.runOnIdle { assertEquals(listOf(1L, 2L), said) }
        // no other device has a word of it
        compose.runOnIdle { request = request.copy(id = 3, canApprove = false, browserNoteId = "", browserNoteText = "") }
        compose.onNodeWithText("This is a browser", substring = true).assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf(1L, 2L), said) }
    }

    /** One that only reads has no word of its code, but what letting it in signs out is said, and waited for, in the same way. */
    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun aBrowserIsLetInOnlyAfterWhichOnesItSignsOut() {
        val device = TeamWaitingDevice("d1", "m1", "", mine = true, raisedMillis = 0, signatures = 0, signaturesNeeded = 1, reasonId = "", browser = true)
        val gone = listOf("Firefox on sam-laptop", "Chrome on sam-desk").map {
            ApprovalField(
                Sdk.SidecarApprovalFieldSignsOut, "",
                values = listOf(ApprovalValue("device", Sdk.SidecarApprovalValueDevice, it), ApprovalValue("day", Sdk.SidecarApprovalValueDay, number = 1_766_059_200_000)),
            )
        }
        val note = ApprovalNote(
            "Two go.", Sdk.SidecarApprovalNoteSignsOutBrowsers,
            values = listOf(ApprovalValue("count", Sdk.SidecarApprovalValueCount, number = 2), ApprovalValue("days", Sdk.SidecarApprovalValueCount, number = 90)),
        )
        val said = mutableListOf<Long>()
        var request by mutableStateOf(
            TeamWaitingRequest(
                id = 1, device = device, safetyNumber = (1..12).map { it.toString().padStart(5, '0') }, canApprove = false, readsId = Sdk.SidecarTeamDeviceReadsAll,
                mismatch = false, canRefuse = false, sending = false, error = null, signsOut = TeamSignsOut(note, gone),
            ),
        )
        show {
            TeamWaitingRequestFrame(request, object : TeamWaitingActions {
                override fun approve(id: Long) {
                    decided += "approve $id"
                }

                override fun browserNoteShown(id: Long) {
                    said += id
                    request = request.copy(canApprove = true)
                }
            }, onBack = {})
        }
        compose.onNodeWithText("This also signs out 2 browsers you haven't used for 90 days.").assertExists()
        for (name in listOf("Firefox on sam-laptop", "Chrome on sam-desk")) compose.onNodeWithText(name).assertExists()
        compose.runOnIdle { assertEquals(listOf(1L), said) }
        waits("It matches. Approve")
        readsAndDecides("It matches. Approve", "approve 1")
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun aSessionIsSwitchedOnceAllThatComesWithItWasShown() {
        var switching by mutableStateOf(BotSessionSwitch("s1", label = "release-notes", state = "planning"))
        show {
            BotSwitchSheet(switching, onModel = {}, object : BotSessionsActions {
                override fun switch(plan: Long) {
                    decided += "switch $plan"
                }
            })
        }
        val planned = BotSessionSwitch(
            "s1", label = "release-notes", state = "planned", plan = 1, canSwitch = true, deviceName = "workshop", model = "model-a", oldModel = "model-a", tainted = true,
            private = true, limitedUse = true, cut = true,
        )
        compose.runOnIdle { switching = planned }
        waits("Switch this device to it")
        button("Cancel").assertIsEnabled()
        readsAndDecides("Switch this device to it", "switch 1")
        // another model makes another plan, and nothing else comes over
        compose.runOnIdle { switching = planned.copy(plan = 2, model = "model-b") }
        button("Switch this device to it").assertIsEnabled()
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun aPersonIsRemovedOnceAllThatGoesWasShown() {
        val checking = TeamRemovalUi(
            id = 1, memberId = "m1", email = "kim@example.test", stateId = Sdk.SidecarTeamStepChecking, signaturesNeeded = 2, deviceCount = 3, agentCount = 4, projectCount = 5,
            signatureId = "", keyStillAdmits = false, error = null,
        )
        var removal by mutableStateOf(checking)
        show {
            TeamRemovalSheet(removal, object : TeamPeopleActions {
                override fun confirmRemoval(id: Long) {
                    decided += "remove $id"
                }
            })
        }
        button("Remove").assertIsNotEnabled()
        compose.runOnIdle { removal = checking.copy(stateId = Sdk.SidecarTeamStepConfirm, canConfirm = true) }
        waits("Remove")
        button("Cancel").assertIsEnabled()
        readsAndDecides("Remove", "remove 1")
    }

    // first a key that differs, then every change, each waiting for its own end
    @Test
    @Config(qualifiers = WindowSizes.COMPACT_HEIGHT, fontScale = 2f)
    fun aDomainIsFixedOnceEachOfItsStepsWasShown() {
        fun record(key: String) = DnsRecord(key, Sdk.SidecarMailRecordSigning, Sdk.SidecarMailRecordMissing, "$key._domainkey.mail.example", "TXT", "v=DKIM1; p=" + "q7Zt".repeat(40), have = "v=DKIM1; p=" + "A9bc".repeat(40))
        val first = RecordsFix(read, id = "f1", step = Sdk.SidecarMailFixStepKey, key = record("a1"), keyNumber = 1, keyCount = 1, canReplace = true)
        var fix by mutableStateOf(first)
        show {
            FixSheet(fix, RecordsUi(read, fix = fix), SidecarHostState.Online, object : RecordsActions {
                override fun replaceKey(id: String, key: String) {
                    decided += "replace $key"
                }

                override fun applyFix(id: String) {
                    decided += "apply $id"
                }
            })
        }
        waits("Replace key")
        button("Not now").assertIsEnabled()
        readsAndDecides("Replace key", "replace a1")
        compose.runOnIdle { fix = RecordsFix(read, id = "f1", changes = listOf(record("b1"), record("b2")), canApply = true) }
        waits("Fix")
        readsAndDecides("Fix", "apply f1")
    }
}

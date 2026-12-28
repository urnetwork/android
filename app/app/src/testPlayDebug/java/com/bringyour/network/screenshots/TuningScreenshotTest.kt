package com.bringyour.network.screenshots

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.TopLevelScaffoldRoutes
import com.bringyour.network.ui.bot.tuning.ModelTuningActions
import com.bringyour.network.ui.bot.tuning.ModelTuningUi
import com.bringyour.network.ui.bot.tuning.StartFoot
import com.bringyour.network.ui.bot.tuning.StartForm
import com.bringyour.network.ui.bot.tuning.TuningActions
import com.bringyour.network.ui.bot.tuning.TuningCarefulUi
import com.bringyour.network.ui.bot.tuning.TuningDeviceChoice
import com.bringyour.network.ui.bot.tuning.TuningDeviceUi
import com.bringyour.network.ui.bot.tuning.TuningFrame
import com.bringyour.network.ui.bot.tuning.TuningGroupUi
import com.bringyour.network.ui.bot.tuning.TuningInUseUi
import com.bringyour.network.ui.bot.tuning.TuningProgressUi
import com.bringyour.network.ui.bot.tuning.TuningResultUi
import com.bringyour.network.ui.bot.tuning.TuningRowUi
import com.bringyour.network.ui.bot.tuning.TuningSendUi
import com.bringyour.network.ui.bot.tuning.TuningSettingUi
import com.bringyour.network.ui.bot.tuning.TuningStartUi
import com.bringyour.network.ui.bot.tuning.TuningUi
import com.bringyour.network.ui.kit.KitSheetContent
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.kitShown
import com.bringyour.network.ui.shell.TopLevelTabs
import com.bringyour.sdk.Sdk
import org.junit.Test
import org.robolectric.annotation.Config

/** Settings > Models > Tuning over sample values: the models, one model's tuning, its form, and the sending of a result. */
class TuningScreenshotTest : ScreenshotTest() {

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun list() = page("tuning-compact", null)

    @Test
    @Config(qualifiers = WindowSizes.EXPANDED)
    fun listBesideARunningTuning() = page("tuning-expanded", running)

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun paused() = page(
        "tuning-paused",
        running.copy(
            state = Sdk.SidecarTuningPaused, pauseId = Sdk.SidecarTuningPauseLimit, canForget = true, canGoOn = true, firstActId = Sdk.SidecarTuningActGoOn, needsLimit = true, goOnLimitText = "14.5",
            progress = running.progress?.copy(used = 8_000_000_000),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun better() = page("tuning-better", better)

    /** The longest words beside the most figures. */
    @Test
    @Config(qualifiers = "de-" + WindowSizes.COMPACT)
    fun lessCarefulInGerman() = page(
        "tuning-better-de",
        better.copy(
            result = better.result?.copy(carefulLost = true, careful = TuningCarefulUi(24, 15, 21, rough = true)),
            inUse = TuningInUseUi("t0", "2026-11-02", settings, staleId = Sdk.SidecarTuningStaleDevice),
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun cannot() = page("tuning-cannot", ModelTuningUi(content, "Contoso Agent", state = Sdk.SidecarTuningCannot, whyNotId = Sdk.SidecarTuningWhyNotProgram))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun form() = draw("tuning-form") {
        Column {
            KitSheetContent(
                "Tune DeepSeek R2",
                foot = { StartFoot(ready, start, start.limitText, NoModelTuningActions) },
            ) {
                StartForm(ready, start, start.limitText, NoModelTuningActions, SidecarHostState.Online, onLimit = {})
            }
        }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun send() = page("tuning-send", better.copy(send = send))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun sendAfterTheNotice() = page("tuning-send-notice", better.copy(send = send.copy(ownName = "", asksNotice = true)))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anotherComputer() = page("tuning-device", null, sample.copy(devices = devices, device = devices[0]))

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun chooseAComputer() = draw("tuning-devices") {
        Column { KitSheetContent("Runs on") { TuningDeviceChoice(sample.copy(devices = devices, device = devices[0])) {} } }
    }

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun anotherComputerDoesNotAnswer() = page(
        "tuning-device-away",
        running.copy(
            device = devices[0].copy(status = Sdk.SidecarHarnessNotAnswering), pausesAway = false,
            failedAct = Sdk.SidecarTuningActStop, failedReason = Sdk.SidecarTuningUnreachable,
        ),
    )

    @Test
    @Config(qualifiers = WindowSizes.COMPACT)
    fun formForAnotherComputer() = draw("tuning-device-form") {
        val there = ready.copy(device = devices[0], pausesAway = false)
        Column {
            KitSheetContent("Tune DeepSeek R2", foot = { StartFoot(there, start, start.limitText, NoModelTuningActions) }) {
                StartForm(there, start, start.limitText, NoModelTuningActions, SidecarHostState.Online, onLimit = {})
            }
        }
    }

    private fun page(name: String, opened: ModelTuningUi?, list: TuningUi = sample) = draw(name) {
        TuningFrame(list, NoTuningActions, opened, NoModelTuningActions, if (opened == null) "" else "r2", onOpen = {}, onBack = {}, openSupport = {})
    }

    private fun draw(name: String, content: @Composable () -> Unit) {
        compose.setContent { AppWindow(viewModels, TopLevelScaffoldRoutes.BOT_CONTAINER, tabs = TopLevelTabs.open, screen = content) }
        compose.captureWindow(name)
    }

    private companion object {
        val content = PageRead(kitShown("content", "", false))
        val devices = listOf(
            TuningDeviceUi("d1", "Studio", Sdk.SidecarHarnessReady),
            TuningDeviceUi("d2", "Office", Sdk.SidecarHarnessDenied),
            TuningDeviceUi("d3", "", Sdk.SidecarHarnessNotAnswering),
        )
        val settings = listOf(
            TuningSettingUi("effort", effort = "medium"),
            TuningSettingUi("parse_gates", on = true),
            TuningSettingUi("tuned_prompt", on = true),
        )
        val sample = TuningUi(
            read = content,
            groups = listOf(
                TuningGroupUi("active", Sdk.SidecarTuningGroupActive, count = 1),
                TuningGroupUi("plan:contoso", Sdk.SidecarTuningGroupPlan, "Contoso Pro", 1),
                TuningGroupUi("key", Sdk.SidecarTuningGroupKey, count = 2),
                TuningGroupUi("computer", Sdk.SidecarTuningGroupComputer, count = 1),
                TuningGroupUi("cannot", Sdk.SidecarTuningGroupCannot, count = 1),
            ),
            rows = listOf(
                TuningRowUi("r2", "active", "DeepSeek R2", "Northwind", Sdk.SidecarTuningRunning, runs = 84, likelyAll = 240),
                TuningRowUi("opus", "plan:contoso", "Contoso Large", state = Sdk.SidecarTuningReady),
                TuningRowUi("k1", "key", "Qwen4 Coder", "Fabrikam", Sdk.SidecarTuningBetter),
                TuningRowUi("k2", "key", "Qwen4 Mini", "Fabrikam", Sdk.SidecarTuningReady, inUseDay = "2026-12-20"),
                TuningRowUi("gemma", "computer", "Gemma 4 27B", state = Sdk.SidecarTuningReady),
                TuningRowUi("cc", "cannot", "Contoso Agent", state = Sdk.SidecarTuningCannot, whyNotId = Sdk.SidecarTuningWhyNotProgram),
            ),
        )
        val ready = ModelTuningUi(content, "DeepSeek R2", pays = Sdk.SidecarTuningPaysKey, firstActId = Sdk.SidecarTuningActBegin, pausesAway = true)
        val running = ready.copy(
            state = Sdk.SidecarTuningRunning, tuningId = "t1", firstActId = Sdk.SidecarTuningActStop,
            progress = TuningProgressUi(
                84, 156, 90 * 60, charged = true, used = 2_140_000_000, limit = 8_000_000_000,
                likelyNanoUsd = 3_300_000_000, mostNanoUsd = 9_000_000_000,
            ),
        )
        val better = ready.copy(
            state = Sdk.SidecarTuningBetter, tuningId = "t1", canForget = true, secondActId = Sdk.SidecarTuningActBegin, firstActId = Sdk.SidecarTuningActUse,
            result = TuningResultUi(
                "t1", Sdk.SidecarTuningBetter, settings = settings, runs = 96, solved = 74, solvedBefore = 61, hasChange = true, costPercent = -25,
                timePercent = 4, careful = TuningCarefulUi(24, 21, 21, rough = true), canUse = true, canSend = true,
            ),
        )
        val start = TuningStartUi(content, charged = true, guess = true, 240, 528, 5_300_000_000, 12_000_000_000, 90 * 60, "8", canStart = true)
        val send = TuningSendUi(
            content, "t1", "ur-tuning.json",
            "{\n  \"schema\": \"ur-tuning-1\",\n  \"covers\": \"file work without commands\",\n  \"model\": {\n    \"kind\": \"key\",\n" +
                "    \"provider\": \"own_address\",\n    \"model\": \"unlisted\"\n  },\n  \"days\": [\"2026-12-23\", \"2026-12-24\"]\n}",
            digest = "d1", message = "A tuning's result for DeepSeek R2", ownName = "coder-large", canSend = true,
        )
    }
}

private object NoTuningActions : TuningActions {
    override fun refresh() = Unit
    override fun setQuery(query: String) = Unit
    override fun setDevice(key: String) = Unit
    override fun loadOlder() = Unit
}

private object NoModelTuningActions : ModelTuningActions {
    override fun refresh() = Unit
    override fun openStart() = Unit
    override fun closeStart() = Unit
    override fun begin(limit: String) = Unit
    override fun stop(tuningId: String) = Unit
    override fun goOn(tuningId: String, limit: String) = Unit
    override fun use(tuningId: String) = Unit
    override fun goBack(tuningId: String) = Unit
    override fun forget(tuningId: String) = Unit
    override fun openSend(tuningId: String) = Unit
    override fun closeSend() = Unit
    override fun setWithName(withName: Boolean) = Unit
    override fun setText(text: String) = Unit
    override fun send(digest: String) = Unit
    override fun sendAnyway(digest: String) = Unit
    override fun clearFailed() = Unit
}

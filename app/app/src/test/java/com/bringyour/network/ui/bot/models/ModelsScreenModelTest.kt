package com.bringyour.network.ui.bot.models

import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.BotRead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * T4's state machine over a fake Models(): every call is recorded and
 * answered by the test, a pull's statuses are the test's to tell, and every
 * answer reaches the model through the posted queue, as the main thread
 * would run it. Nothing here loads the sdk.
 */
class ModelsScreenModelTest {

    private class FakeModels : ModelsController {
        val calls = mutableListOf<String>()
        private val pending = mutableMapOf<String, ArrayDeque<(BotRead<*>) -> Unit>>()
        val statuses = mutableMapOf<String, (ModelPull) -> Unit>()

        @Suppress("UNCHECKED_CAST")
        private fun <T> hold(call: String, answer: (BotRead<T>) -> Unit) {
            calls += call
            pending.getOrPut(call) { ArrayDeque() }.addLast { answer(it as BotRead<T>) }
        }

        fun waiting(call: String): Int = pending[call]?.size ?: 0

        fun answer(call: String, read: BotRead<*>) = pending.getValue(call).removeFirst()(read)

        override fun catalog(answer: (BotRead<ModelsCatalog>) -> Unit) = hold("catalog", answer)
        override fun settings(answer: (BotRead<ModelsSettings>) -> Unit) = hold("settings", answer)
        override fun pulls(answer: (BotRead<List<ModelPull>>) -> Unit) = hold("pulls", answer)
        override fun pull(name: String, onStatus: (ModelPull) -> Unit, answer: (BotRead<Unit>) -> Unit) {
            statuses[name] = onStatus
            hold("pull:$name", answer)
        }
        override fun remove(name: String, answer: (BotRead<Unit>) -> Unit) = hold("remove:$name", answer)
        override fun setSettings(change: ModelsChange, answer: (BotRead<Unit>) -> Unit) = hold("set:$change", answer)
        override fun close() {
            calls += "close"
        }
    }

    private val posted = ArrayDeque<() -> Unit>()
    // the key's bound made small, so a few models pass it: qwen's three names and glm's one fill it
    private val model = ModelsScreenModel(post = { posted += it }, settings = ModelsScreenSettings.default().copy(allowMaxCount = 4))

    private fun drain() {
        while (posted.isNotEmpty()) posted.removeFirst()()
    }

    private fun entry(
        name: String,
        kind: ModelKind,
        label: String,
        names: List<String> = listOf(name),
        alias: String = "",
        efforts: List<String> = listOf(),
        defaultEffort: String = "",
        unavailable: String = "",
        local: ModelLocal? = null,
    ) = ModelEntry(
        name = name,
        names = names,
        alias = alias,
        provider = if (kind == ModelKind.LOCAL) "" else "chutes",
        kind = kind,
        label = label,
        efforts = efforts,
        defaultEffort = defaultEffort,
        contextWindow = 131_072,
        unavailable = unavailable,
        disclosureLine = "",
        local = local,
        remote = if (kind == ModelKind.LOCAL) null else ModelPrices(600_000_000, 2_400_000_000, 0, false),
        signed = true,
    )

    private val absent = entry(
        "gemma-3-4b", ModelKind.LOCAL, "local",
        local = ModelLocal(byteCount = 2_500_000_000, state = ModelFileState.ABSENT, minMemoryByteCount = 0, decodeRates = listOf()),
    )
    private val whole = entry(
        "gemma-3-1b", ModelKind.LOCAL, "local",
        local = ModelLocal(byteCount = 600_000_000, state = ModelFileState.WHOLE, minMemoryByteCount = 0, decodeRates = listOf()),
    )
    private val qwen = entry(
        "chutes-qwen3.8-27b", ModelKind.TEE, "A1",
        names = listOf("chutes-qwen3.8-27b-low", "chutes-qwen3.8-27b", "chutes-qwen3.8-27b-high"),
        alias = "qwen3.8-27b",
        efforts = listOf("low", "medium", "high"),
        defaultEffort = "medium",
    )
    private val glm = entry("nearai-glm-5", ModelKind.TEE, "AP")
    private val kimi = entry("openrouter-kimi-k3", ModelKind.DIRECT, "none")
    private val busy = entry("chutes-deepseek-v4", ModelKind.TEE, "A2", unavailable = "Not on this network's plan")

    private val catalog = ModelsCatalog(listOf(absent, whole, qwen, glm, kimi, busy), recommended = "gemma-3-4b", "", "")

    private fun settings(default: String = "chutes-qwen3.8-27b", allow: List<String>? = null, teeOnly: Boolean = false) =
        ModelsSettings(defaultModel = default, allow = allow, teeOnly = teeOnly, unreadable = false)

    // shown over models, with every read answered
    private fun ready(models: FakeModels, settings: ModelsSettings = settings(), pulls: List<ModelPull> = listOf()) {
        model.setTarget(SidecarHostState.Online, models)
        model.setVisible(true)
        models.answer("catalog", BotRead.Ok(catalog))
        models.answer("settings", BotRead.Ok(settings))
        models.answer("pulls", BotRead.Ok(pulls))
        drain()
        models.calls.clear()
    }

    @Test
    fun readsTheCatalogTheKeyAndThePullsWhileItShows() {
        val models = FakeModels()
        model.setTarget(SidecarHostState.Online, models)
        assertEquals(listOf<String>(), models.calls)
        model.setVisible(true)
        assertEquals(listOf("catalog", "settings", "pulls"), models.calls)
        models.answer("catalog", BotRead.Ok(catalog))
        models.answer("settings", BotRead.Failed(""))
        models.answer("pulls", BotRead.Ok(listOf<ModelPull>()))
        drain()
        assertEquals(ModelsPart.Ready(catalog), model.ui.catalog)
        assertEquals(ModelsPart.Failed, model.ui.settings)
        models.calls.clear()
        model.retry()
        assertEquals(listOf("settings"), models.calls)
        // a read asked while one is on its way runs once more after it
        model.listener.onModelsChanged()
        drain()
        assertEquals(listOf("settings", "pulls"), models.calls)
        models.answer("settings", BotRead.Ok(settings()))
        drain()
        assertEquals(listOf("settings", "pulls", "settings"), models.calls)
    }

    @Test
    fun theListenerReadsNothingWhileTheScreenIsAway() {
        val models = FakeModels()
        ready(models)
        model.setVisible(false)
        model.listener.onModelsChanged()
        drain()
        assertEquals(listOf<String>(), models.calls)
    }

    @Test
    fun anAnswerForAnEarlierSidecarIsDroppedAndASignOutForgets() {
        val first = FakeModels()
        val second = FakeModels()
        model.setTarget(SidecarHostState.Online, first)
        model.setVisible(true)
        model.setMode(ModelsMode.TEE)
        model.setTarget(SidecarHostState.Online, second)
        first.answer("catalog", BotRead.Ok(catalog))
        drain()
        assertEquals(ModelsPart.Loading, model.ui.catalog)
        // the person's segment outlives the change
        assertEquals(ModelsMode.TEE, model.ui.mode)
        model.setTarget(SidecarHostState.NotSignedIn, null)
        assertEquals(ModelsUi(host = SidecarHostState.NotSignedIn, mode = ModelsMode.TEE), model.ui)
    }

    @Test
    fun theDefaultIsOnlyAModelThisDeviceMayUseAllowedAndWholeHere() {
        val models = FakeModels()
        ready(models, settings(allow = listOf("chutes-*", "nearai-glm-5", "gemma-*")))
        // allowed and usable
        model.choose("nearai-glm-5")
        assertEquals(listOf("set:${ModelsChange.Default("nearai-glm-5")}"), models.calls)
        assertTrue(model.ui.changing)
        models.answer("set:${ModelsChange.Default("nearai-glm-5")}", BotRead.Ok(Unit))
        drain()
        assertFalse(model.ui.changing)
        assertEquals("settings", models.calls.last())
        models.answer("settings", BotRead.Ok(settings(allow = listOf("chutes-*", "nearai-glm-5", "gemma-*"))))
        drain()
        models.calls.clear()
        // not allowed, unavailable, or a local model not on this phone: no change
        for (name in listOf("openrouter-kimi-k3", "chutes-deepseek-v4", "gemma-3-4b")) model.choose(name)
        assertEquals(listOf<String>(), models.calls)
        // a local model whole here, by its name
        model.choose("gemma-3-1b")
        assertEquals(listOf("set:${ModelsChange.Default("gemma-3-1b")}"), models.calls)
    }

    @Test
    fun teeOnlyLeavesTheDirectModelsOutAndKeepsAp() {
        val models = FakeModels()
        ready(models, settings(teeOnly = true))
        val choosable = catalog.entries.filter(model::choosable).map { it.name }
        // the sdk's gate: local, AP, A1 and A2 run under tee_only
        assertEquals(listOf("gemma-3-1b", "chutes-qwen3.8-27b", "nearai-glm-5"), choosable)
        model.setTeeOnly(false)
        assertEquals(listOf("set:${ModelsChange.TeeOnly(false)}"), models.calls)
        // the switch as it stands sends nothing
        models.answer("set:${ModelsChange.TeeOnly(false)}", BotRead.Failed(""))
        drain()
        assertEquals(ModelsAct.TEE_ONLY, model.ui.failed)
        model.dismissFailure()
        assertNull(model.ui.failed)
        model.setTeeOnly(true)
        assertEquals(listOf("set:${ModelsChange.TeeOnly(false)}", "settings"), models.calls)
    }

    @Test
    fun anEffortIsTheDefaultModelsNameAtIt() {
        val models = FakeModels()
        ready(models)
        model.setEffort("high")
        assertEquals(listOf("set:${ModelsChange.Default("chutes-qwen3.8-27b-high")}"), models.calls)
        assertEquals("high", modelsEffortOf(qwen, "chutes-qwen3.8-27b-high"))
        assertEquals("medium", modelsEffortOf(qwen, "chutes-qwen3.8-27b"))
    }

    @Test
    fun theAllowListSavesEachChosenModelsEveryNameOrEveryModel() {
        val models = FakeModels()
        ready(models, settings(allow = listOf("chutes-qwen3.8-27b", "gemma-3-1b")))
        model.editAllow()
        assertEquals(setOf("chutes-qwen3.8-27b", "gemma-3-1b"), model.ui.allowEdit)
        model.toggleAllow("gemma-3-1b")
        model.toggleAllow("nearai-glm-5")
        // a name the catalog lacks is not chosen
        model.toggleAllow("unknown-model")
        assertEquals(setOf("chutes-qwen3.8-27b", "nearai-glm-5"), model.ui.allowEdit)
        model.saveAllow()
        val change = ModelsChange.Allow(listOf("chutes-qwen3.8-27b-low", "chutes-qwen3.8-27b", "chutes-qwen3.8-27b-high", "nearai-glm-5"))
        assertEquals(listOf("set:$change"), models.calls)
        // saved: the editor closes and the key is read again
        models.answer("set:$change", BotRead.Ok(Unit))
        drain()
        assertNull(model.ui.allowEdit)
        assertEquals("settings", models.calls.last())
        models.answer("settings", BotRead.Ok(settings(allow = change.globs)))
        drain()
        model.editAllow()
        model.allowEvery()
        assertEquals("set:${ModelsChange.Allow(listOf("*"))}", models.calls.last())
        models.answer("set:${ModelsChange.Allow(listOf("*"))}", BotRead.Failed(""))
        drain()
        // refused: the editor stays with what the person chose
        assertEquals(ModelsAct.ALLOW, model.ui.failed)
        assertEquals(setOf("chutes-qwen3.8-27b", "nearai-glm-5"), model.ui.allowEdit)
        model.cancelAllow()
        assertNull(model.ui.allowEdit)
    }

    @Test
    fun anAllowListPastTheKeysBoundIsSaidAndNotSent() {
        val models = FakeModels()
        ready(models, settings(allow = listOf("chutes-qwen3.8-27b", "nearai-glm-5")))
        model.editAllow()
        // four names: at the bound
        assertNull(model.ui.allowOver)
        // five: past it, said before saving, and nothing is sent
        model.toggleAllow("gemma-3-1b")
        assertEquals(ModelsAllowOver(count = 5, maxCount = 4), model.ui.allowOver)
        model.saveAllow()
        assertEquals(listOf<String>(), models.calls)
        // every model is one name, whatever the catalog holds
        model.allowEvery()
        assertEquals(listOf("set:${ModelsChange.Allow(listOf("*"))}"), models.calls)
        models.answer("set:${ModelsChange.Allow(listOf("*"))}", BotRead.Ok(Unit))
        drain()
        assertNull(model.ui.allowEdit)
        assertNull(model.ui.allowOver)
        models.answer("settings", BotRead.Ok(settings(allow = listOf("*"))))
        drain()
        models.calls.clear()
        // fewer chosen: within it again, and sent
        model.editAllow()
        assertEquals(ModelsAllowOver(count = 8, maxCount = 4), model.ui.allowOver)
        for (name in listOf("gemma-3-4b", "gemma-3-1b", "openrouter-kimi-k3", "chutes-deepseek-v4")) model.toggleAllow(name)
        assertNull(model.ui.allowOver)
        model.saveAllow()
        val change = ModelsChange.Allow(listOf("chutes-qwen3.8-27b-low", "chutes-qwen3.8-27b", "chutes-qwen3.8-27b-high", "nearai-glm-5"))
        assertEquals(listOf("set:$change"), models.calls)
        // a list the save failed stays to edit, and Cancel forgets it
        models.answer("set:$change", BotRead.Failed(""))
        drain()
        model.toggleAllow("gemma-3-1b")
        assertEquals(ModelsAllowOver(count = 5, maxCount = 4), model.ui.allowOver)
        model.cancelAllow()
        assertNull(model.ui.allowOver)
    }

    @Test
    fun aCatalogReadWhileTheListIsEditedCountsItsNamesAgain() {
        val models = FakeModels()
        ready(models, settings(allow = listOf("chutes-qwen3.8-27b")))
        model.editAllow()
        assertNull(model.ui.allowOver)
        model.toggleAllow("nearai-glm-5")
        assertNull(model.ui.allowOver)
        // shown again, the catalog is read: qwen now runs at two more efforts, past the bound
        model.setVisible(false)
        model.setVisible(true)
        val wider = qwen.copy(names = qwen.names + listOf("chutes-qwen3.8-27b-max", "chutes-qwen3.8-27b-min"))
        models.answer("catalog", BotRead.Ok(catalog.copy(entries = listOf(absent, whole, wider, glm, kimi, busy))))
        drain()
        assertEquals(ModelsAllowOver(count = 6, maxCount = 4), model.ui.allowOver)
    }

    @Test
    fun theKeysBoundIsTheCoresByDefault() {
        assertEquals(64, ModelsScreenSettings.default().allowMaxCount)
    }

    @Test
    fun aPullShowsItsProgressAndTheCatalogIsReadOnceItEnds() {
        val models = FakeModels()
        ready(models)
        // a model whole here is not pulled again
        model.pull("gemma-3-1b")
        assertEquals(listOf<String>(), models.calls)
        model.pull("gemma-3-4b")
        assertEquals(listOf("pull:gemma-3-4b"), models.calls)
        assertEquals(ModelPullState.RUNNING, model.ui.pulls.getValue("gemma-3-4b").state)
        // one pull of a model at a time
        model.pull("gemma-3-4b")
        assertEquals(1, models.waiting("pull:gemma-3-4b"))
        val tell = models.statuses.getValue("gemma-3-4b")
        tell(ModelPull("gemma-3-4b", ModelPullState.RUNNING, 1_000_000_000, 2_500_000_000, "model", ""))
        drain()
        assertEquals(40, modelsPullPercent(model.ui.pulls.getValue("gemma-3-4b")))
        // a pull's news comes with the listener's: the pulls this screen follows keep their own status
        model.listener.onModelsChanged()
        drain()
        models.answer("pulls", BotRead.Ok(listOf(ModelPull("gemma-3-4b", ModelPullState.RUNNING, 500, 2_500_000_000, "model", ""))))
        drain()
        assertEquals(1_000_000_000L, model.ui.pulls.getValue("gemma-3-4b").doneByteCount)
        assertFalse(models.calls.contains("catalog"))
        tell(ModelPull("gemma-3-4b", ModelPullState.DONE, 2_500_000_000, 2_500_000_000, "model", ""))
        drain()
        assertEquals("catalog", models.calls.last())
    }

    @Test
    fun aPullThatCouldNotStartOrFailedSaysSo() {
        val models = FakeModels()
        ready(models)
        model.pull("gemma-3-4b")
        models.answer("pull:gemma-3-4b", BotRead.Failed(""))
        drain()
        assertNull(model.ui.pulls["gemma-3-4b"])
        assertEquals(ModelsAct.PULL, model.ui.failed)
        model.pull("gemma-3-4b")
        models.statuses.getValue("gemma-3-4b")(ModelPull("gemma-3-4b", ModelPullState.FAILED, 0, 0, "", "download_no_space"))
        drain()
        assertEquals("download_no_space", model.ui.pulls.getValue("gemma-3-4b").errorCode)
        assertEquals("catalog", models.calls.last())
    }

    @Test
    fun aPullAnotherScreenStartedReadsTheCatalogWhenItEnds() {
        val models = FakeModels()
        ready(models, pulls = listOf(ModelPull("gemma-3-4b", ModelPullState.RUNNING, 100, 2_500_000_000, "model", "")))
        assertEquals(ModelPullState.RUNNING, model.ui.pulls.getValue("gemma-3-4b").state)
        model.listener.onModelsChanged()
        drain()
        assertEquals(listOf("pulls", "settings"), models.calls)
        models.answer("pulls", BotRead.Ok(listOf(ModelPull("gemma-3-4b", ModelPullState.DONE, 2_500_000_000, 2_500_000_000, "model", ""))))
        drain()
        assertEquals(ModelPullState.DONE, model.ui.pulls.getValue("gemma-3-4b").state)
        assertEquals("catalog", models.calls.last())
    }

    @Test
    fun removeAsksFirstAndReadsTheCatalogAfter() {
        val models = FakeModels()
        ready(models)
        // nothing here to remove
        model.askRemove("gemma-3-4b")
        assertNull(model.ui.confirmRemove)
        model.askRemove("gemma-3-1b")
        assertEquals("gemma-3-1b", model.ui.confirmRemove)
        model.cancelRemove()
        assertNull(model.ui.confirmRemove)
        assertEquals(listOf<String>(), models.calls)
        model.askRemove("gemma-3-1b")
        model.confirmRemove()
        assertEquals(listOf("remove:gemma-3-1b"), models.calls)
        assertEquals(setOf("gemma-3-1b"), model.ui.removing)
        models.answer("remove:gemma-3-1b", BotRead.Failed(""))
        drain()
        assertEquals(setOf<String>(), model.ui.removing)
        assertEquals(ModelsAct.REMOVE, model.ui.failed)
        assertEquals("catalog", models.calls.last())
    }

    @Test
    fun anUnreadableKeyLetsNothingBeChosen() {
        val models = FakeModels()
        ready(models, settings().copy(unreadable = true))
        assertEquals(listOf<ModelEntry>(), catalog.entries.filter(model::choosable))
    }

    @Test
    fun olderDaemonOffersNoNewSwitches() {
        val models = FakeModels()
        ready(models)
        model.setResidency(ModelResidency("custodian"))
        model.setSeller(qwen.name, true)
        model.setCacheLonger("off")
        assertTrue(models.calls.isEmpty())
    }

    @Test
    fun refuseUnsignedEditsAndKeepWithdrawalAvailable() {
        val models = FakeModels()
        ready(models, settings().copy(placement = true, anySeller = setOf("gone-high")))
        model.setSeller(qwen.name, true)
        model.setSeller("other", true)
        model.setSeller("gone-high", false)
        model.setResidency(ModelResidency("custodian"))
        assertEquals(listOf("set:${ModelsChange.Seller("gone-high", false)}"), models.calls)
    }

    @Test
    fun cacheEditUsesOnlyAdvertisedModes() {
        val models = FakeModels()
        ready(models, settings().copy(cacheLonger = "auto", cacheLongerLine = "Where it pays"))
        model.setCacheLonger("always")
        model.setCacheLonger("auto")
        model.setCacheLonger("off")
        assertEquals(listOf("set:${ModelsChange.CacheLonger("off")}"), models.calls)
    }
}

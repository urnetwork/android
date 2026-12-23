package com.bringyour.network.screenshots

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.bot.run.BotRunActions
import com.bringyour.network.ui.bot.run.BotRunFrame
import com.bringyour.network.ui.bot.run.BotRunModel
import com.bringyour.network.ui.bot.run.BotRunRoutes
import com.bringyour.network.ui.bot.run.BotRunSession
import com.bringyour.network.ui.bot.run.BotRunUi
import com.bringyour.network.ui.bot.run.BotThreadLinks
import com.bringyour.network.ui.bot.run.BotThreadRow
import com.bringyour.network.ui.bot.run.BotThreadUi
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitShown
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.sdk.Sdk

/** A short run (T1), for the pictures of what stands beside it or over it. */
@Composable
internal fun BotRunSample() = BotRunFrame(
    ui = BotRunUi(
        read = sampleRead,
        session = BotRunSession("a1", "r1", "limiter-fix", state = "open", contextTokens = 81_000, contextWindow = 131_072, contextPercent = 62),
        model = BotRunModel("engy/qwen3.8-27b", "Qwen3.8 27B", seen = Sdk.SidecarBotModelSeenTee),
        agentCount = 4, agentsWait = true, balanceNanoUsd = 12_400_000_000,
    ),
    host = SidecarHostState.Online,
    thread = BotThreadUi(
        read = sampleRead,
        follow = Sdk.SidecarThreadLive,
        window = KitWindow(
            listOf(BotThreadRow("1", 1, Sdk.SidecarThreadUser, 0, person = true), BotThreadRow("2", 1, Sdk.SidecarThreadAnswer, 0)), KitNewest.Last,
        ),
        texts = mapOf("1" to "Fix the flaky limiter test", "2" to "The test slept on the wall clock; it uses the fake clock now.").mapValues { KitText(it.value) },
    ),
    draft = TextFieldValue(),
    onDraft = {},
    routes = BotRunRoutes(sessions = {}, harnesses = {}, models = {}, agents = {}, balance = {}, programs = {}, leftOpen = {}, details = {}),
    actions = object : BotRunActions {},
    links = object : BotThreadLinks {},
    disclosures = { null },
)

private val sampleRead = PageRead(KitShown(KitBody.Content))

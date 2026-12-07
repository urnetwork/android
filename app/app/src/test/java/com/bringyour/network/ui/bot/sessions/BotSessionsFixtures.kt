package com.bringyour.network.ui.bot.sessions

import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.sidecar.SidecarHostState
import kotlinx.coroutines.flow.MutableStateFlow

internal fun sessionFixtureId(id: Int): String = "12345678-1234-0000-8000-${id.toString(16).padStart(12, '0')}"

internal class FakeBotSessionsOwner(sidecar: Any) : BotSessionsOwner {
    private var live: BotSessionsScope? = BotSessionsScope(sidecar, "fixture-network", "fixture-member", 1L, Any())
    override val state = MutableStateFlow(live?.let { BotSessionsOwnerState(it) })
    val reads = mutableListOf<String>()
    var reply: () -> BotSessionsReply = {
        BotSessionsReply.Json("""{"runs":[{"run":"${sessionFixtureId(1)}","last_millis":1735948800000}]}""")
    }

    fun replaceMember(publish: Boolean = true) {
        val former = requireNotNull(live)
        live = BotSessionsScope(former.foregroundSidecar, former.networkId, "replacement-member", 2L, former.harness)
        if (publish) state.value = BotSessionsOwnerState(requireNotNull(live))
    }

    fun retire() {
        live = null
        state.value = null
    }

    override fun isCurrent(scope: BotSessionsScope): Boolean = live === scope

    override fun searchVerified(scope: BotSessionsScope, queryJson: String): BotSessionsReply {
        check(isCurrent(scope))
        reads += queryJson
        return reply()
    }
}

internal class BotSessionsFixture {
    var host: SidecarHostState = SidecarHostState.Online
    var sidecar: Any? = Any()
    val owner = FakeBotSessionsOwner(requireNotNull(sidecar))
    val worker = ArrayDeque<() -> Unit>()
    val main = ArrayDeque<() -> Unit>()
    val model = BotSessionsScreenModel(
        host = { host },
        foregroundSidecar = { sidecar },
        dispatch = {
            worker.addLast(it)
            true
        },
        post = { main.addLast(it) },
    )
    var visit = model.bind(owner)
        private set

    fun enter(source: BotSessionsOwner = owner) {
        visit = model.bind(source)
    }

    fun leave() = model.unbind(visit)

    fun presentation(onBack: () -> Unit = {}) = model.presentation(visit.owner, visit, onBack)

    fun edit(query: TextFieldValue) = presentation().onEdit(query)
    fun submit() = presentation().onSearch()
    fun retry() = presentation().onRetry()

    fun finish() {
        while (worker.isNotEmpty()) worker.removeFirst()()
        while (main.isNotEmpty()) main.removeFirst()()
    }
}

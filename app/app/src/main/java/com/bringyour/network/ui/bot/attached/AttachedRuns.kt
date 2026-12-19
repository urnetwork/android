package com.bringyour.network.ui.bot.attached

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** All capabilities and explanations come from the member's SDK, never the task text. */
@Serializable
internal data class HarnessDisclosure(
    val id: String,
    val version: Long,
    val text: String,
    val acknowledged: Boolean = false,
    val revision: Long = 0,
    val locale: String = "",
) {
    override fun toString() = "HarnessDisclosure"
}

@Serializable
internal data class HarnessOffer(
    val id: String,
    val model: String,
    val binary: String,
    val harness: String,
    val device: String,
    val session: String,
    @SerialName("updated_ms") val updated: Long,
    val name: String = "",
    val project: String = "",
    val plan: String = "",
    val path: String = "",
    val permission: String,
    val effort: String,
    val busy: Boolean,
    val closed: Boolean,
    @SerialName("when_busy") val whenBusy: String = "auto",
    val disclosure: HarnessDisclosure? = null,
) {
    override fun toString() = "HarnessOffer"

    fun visible(now: Long) = updated > 0 && now - updated < DAY

    fun available(now: Long) = visible(now) && now - updated in 0 until OFFER_LIFETIME &&
        !closed && listOf(id, model, binary, harness, device, session, effort, permission).all { it.isNotBlank() } &&
        whenBusy in BUSY_CHOICES && disclosure != null && disclosure.id == "harness:$binary" &&
        disclosure.version > 0 && disclosure.text.isNotBlank()

    companion object {
        const val DAY = 86_400_000L
        const val OFFER_LIFETIME = 75 * 60_000L
        val BUSY_CHOICES = listOf("auto", "queue", "new_session")
    }
}

@Serializable
internal data class HarnessPrompt(
    val id: String,
    val text: String,
    val personal: Boolean = false,
    val local: Boolean = false,
    val relayed: Boolean = false,
    val device: String = "",
    @SerialName("deadline_ms") val deadline: Long = 0,
) {
    override fun toString() = "HarnessPrompt"
}

@Serializable
internal data class AttachedRun(
    val id: String,
    val device: String,
    val session: String,
    val harness: String,
    val state: String,
    @SerialName("sent_ms") val sent: Long,
    val acknowledged: Boolean = false,
    val position: Int = 0,
    val reason: String = "",
    @SerialName("after_turn") val afterTurn: Boolean = false,
    val plan: String = "",
    val project: String = "",
    val tool: String = "",
    @SerialName("last_words") val lastWords: String = "",
    val result: String = "",
    val stopped: String = "",
    val open: List<String> = emptyList(),
    val prompt: HarnessPrompt? = null,
    val stoppable: Boolean = false,
    val steer: String = "",
    @SerialName("switch_to") val switchTo: String = "",
) {
    override fun toString() = "AttachedRun"

    val active get() = state in setOf("started", "waiting", "queued")
    val canSteer get() = state in setOf("started", "waiting") && steer in setOf("immediate", "after_turn")
    val canSwitch get() = state == "queued" && acknowledged && position > 0 && stoppable &&
        switchTo in setOf("queue", "new_session")
    fun away(now: Long) = state == "queued" && !acknowledged && sent > 0 && now - sent >= 60_000
    fun question(now: Long) = prompt?.takeIf {
        state == "waiting" && it.id.matches(PROMPT_ID) && it.personal && it.local && it.relayed &&
            it.text.isNotBlank() && it.deadline > now
    }

    companion object {
        private val PROMPT_ID = Regex("[0-9a-f]{32}")
    }
}

@Serializable
internal data class StartReceipt(val run: String = "", val matches: List<String> = emptyList()) {
    override fun toString() = "StartReceipt"
}

internal enum class HarnessActivity { WORKING, WAITING, IDLE, OFFLINE }

internal data class AttachedRuns(
    val offers: List<HarnessOffer> = emptyList(),
    val runs: List<AttachedRun> = emptyList(),
) {
    init {
        require(offers.distinctBy { it.id }.size == offers.size)
        require(runs.distinctBy { it.id }.size == runs.size)
        require(runs.all { it.id.isNotBlank() && it.device.isNotBlank() && it.session.isNotBlank() })
    }

    fun activity(now: Long) = when {
        runs.any { it.state == "started" } -> HarnessActivity.WORKING
        runs.any { it.state == "waiting" || it.question(now) != null } -> HarnessActivity.WAITING
        offers.any { it.available(now) } -> HarnessActivity.IDLE
        else -> HarnessActivity.OFFLINE
    }

    fun needsYou(now: Long) = runs.filter { it.question(now) != null }.sortedBy { it.sent }
    fun choices(model: String, now: Long) = offers.filter {
        (model.isBlank() || it.name == model || it.model == model) && it.visible(now)
    }

    /** An attached catalog id identifies one reviewed session and effort. Never fall back to a model name. */
    fun listedOffer(id: String, now: Long): HarnessOffer? = offers.singleOrNull { it.id == id }?.takeIf {
        id.matches(OFFER_ID) && it.path.isNotBlank() && it.available(now)
    }

    companion object {
        private val OFFER_ID = Regex("[0-9a-f]{64}")

        fun read(offers: String, runs: String) = AttachedRuns(
            SidecarJson.decodeFromString(offers),
            SidecarJson.decodeFromString(runs),
        )
    }
}

/** Re-read and compare the exact row before any write, including the disclosure and prompt. */
internal sealed class AttachAction {
    class Start(
        val offer: HarnessOffer,
        val task: String,
        val busy: String,
        val reviewed: Boolean,
    ) : AttachAction()

    class Answer(val run: AttachedRun, val allow: Boolean) : AttachAction()
    class Steer(val run: AttachedRun, val text: String) : AttachAction()
    class Switch(val run: AttachedRun) : AttachAction()
    class Stop(val run: AttachedRun) : AttachAction()

    /** Read the SDK's live admission list last, without waiting for the unrelated run history. */
    fun request(offers: () -> String, runs: () -> String, now: () -> Long): String {
        val snapshot = when (this) {
            is Start -> AttachedRuns(offers = SidecarJson.decodeFromString(offers()))
            else -> AttachedRuns(runs = SidecarJson.decodeFromString(runs()))
        }
        return request(snapshot, now())
    }

    fun request(snapshot: AttachedRuns, now: Long): String {
        fun current(run: AttachedRun) = require(run.active && snapshot.runs.singleOrNull { it.id == run.id } == run)
        return when (this) {
            is Start -> {
                require(snapshot.offers.singleOrNull { it.id == offer.id } == offer && offer.available(now))
                val notice = requireNotNull(offer.disclosure)
                require((notice.acknowledged || reviewed) && task.isNotBlank() && busy in HarnessOffer.BUSY_CHOICES)
                buildJsonObject {
                    put("offer", offer.id)
                    put("task", task)
                    put("when_busy", busy)
                    putJsonObject("disclosure") {
                        put("id", notice.id)
                        put("version", notice.version)
                    }
                }.toString()
            }
            is Answer -> {
                current(run)
                val question = requireNotNull(run.question(now))
                buildJsonObject {
                    put("run", run.id)
                    put("prompt", question.id)
                    put("allow", allow)
                }.toString()
            }
            is Stop -> {
                current(run)
                require(run.stoppable)
                run.id
            }
            is Steer -> {
                current(run)
                require(run.canSteer && text.isNotBlank())
                buildJsonObject {
                    put("run", run.id)
                    put("text", text)
                }.toString()
            }
            is Switch -> {
                current(run)
                require(run.canSwitch)
                buildJsonObject {
                    put("run", run.id)
                    put("when_busy", run.switchTo)
                }.toString()
            }
        }
    }
}

internal class AttachPage(
    val owner: Any,
    val rows: AttachedRuns,
    val current: () -> Boolean,
    val sent: String? = null,
    val matches: List<String> = emptyList(),
    val answered: Set<String> = emptySet(),
    val failed: Boolean = false,
)

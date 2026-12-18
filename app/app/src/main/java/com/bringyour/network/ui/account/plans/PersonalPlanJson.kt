package com.bringyour.network.ui.account.plans

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotRunJson
import com.bringyour.network.ui.bot.botSanitize
import java.util.UUID
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString

/** The personal login rows of Plans.List. Machine-scoped Google offers have their own reader. */
@Serializable
private class LoginRow(
    val id: String,
    val account: String,
    val state: String,
    val waiting: String = "",
    val limit: Limit? = null,
    val reports: List<Report> = emptyList(),
) {
    @Serializable
    class Limit(val plan: String, @SerialName("reset_at_ms") val reset: Long)

    @Serializable
    class Report(@SerialName("device_id") val device: String, val harnesses: List<String>?)

    fun status(): PlanStatus {
        require(waiting.isEmpty() || waiting == "Waiting for another of your devices")
        require((limit != null) == (state == "limited"))
        val status = when (state) {
            "active" -> PlanStatus.Active
            "rejected" -> PlanStatus.Rejected
            "off", "suspended" -> PlanStatus.Off
            "limited" -> {
                val current = requireNotNull(limit)
                require(current.plan == id && current.reset >= 0)
                PlanStatus.Limited(current.reset)
            }
            else -> error("unknown plan state")
        }
        return if (waiting.isNotEmpty() && status != PlanStatus.Off) PlanStatus.WaitingForCopy else status
    }

    fun switches(deviceName: (String) -> String?): List<PlanGatewaySwitch> {
        require(reports.distinctBy { it.device }.size == reports.size)
        val apps = mapOf("codex" to "Codex", "claude" to "Claude Code")
        return reports.flatMap { report ->
            val id = UUID.fromString(report.device)
            require(id.toString() == report.device && id != UUID(0, 0))
            val name = deviceName(report.device)?.let(::botSanitize).orEmpty()
            val enabled = report.harnesses.orEmpty()
            require(enabled.all { it in apps } && enabled.distinct().size == enabled.size)
            apps.map { (app, label) -> PlanGatewaySwitch(name, label, app in enabled) }
        }
    }
}

internal fun personalPlans(
    list: String,
    disclosures: String,
    grokNotice: String,
    deviceName: (String) -> String?,
): PlansList.Ready {
    val logins = SidecarJson.decodeFromString<List<LoginRow>>(list).filter { it.id != "google" }
    require(logins.distinctBy { it.id }.size == logins.size)
    val providers = PlanProvider.entries
    require(logins.all { row -> providers.any { it.id == row.id } })
    val terms = BotRunJson.disclosures(disclosures)
    return PlansList.Ready(providers.map { provider ->
        val login = logins.singleOrNull { it.id == provider.id }
        val disclosure = terms.single { it.id == "plan:${provider.id}" }
        require(disclosure.version > 0 && disclosure.revision >= 0 && disclosure.locale.isNotBlank())
        require(disclosure.summary.isNotBlank())
        val notice = if (provider == PlanProvider.GROK) {
            require(grokNotice.isNotBlank() && botSanitize(grokNotice) == grokNotice)
            grokNotice
        } else null
        Plan(
            provider,
            login?.status() ?: PlanStatus.NotConnected,
            botSanitize(login?.account.orEmpty()),
            login?.switches(deviceName).orEmpty(),
            PlanDisclosure(
                disclosure.id, disclosure.version, disclosure.revision, disclosure.locale,
                disclosure.summary, disclosure.exposedLines, disclosure.privateLines,
            ),
            notice,
        )
    })
}

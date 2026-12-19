package com.bringyour.network.ui.burner.actions

import android.os.SystemClock
import com.bringyour.sdk.SidecarMail
import com.bringyour.sdk.SidecarMailRecords
import com.bringyour.sdk.SidecarMailRecordsCallback
import com.bringyour.sdk.SidecarResult
import com.bringyour.sdk.SidecarResultCallback
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.URI
import java.net.URLDecoder

/** The approved display limit and the server's authoritative observation cadence. */
internal data class BurnerRecordSettings(
    val providerNameMaxBytes: Int,
    val proofWaitMillis: Long,
    val refreshMillis: Long,
    val refreshCount: Int,
    val guidedDisplayMillis: Long,
) {
    companion object {
        fun default() = BurnerRecordSettings(
            providerNameMaxBytes = 80,
            proofWaitMillis = 10_000L,
            refreshMillis = 30_000L,
            refreshCount = 20,
            guidedDisplayMillis = 5 * 60_000L,
        )
    }
}

/** The app retains only the currently presented DNS facts. No key material is collected here. */
@Serializable
internal data class MailDnsRow(
    val owner: String,
    val type: String,
    val state: String,
    val reason: String = "",
    val want: String = "",
    val have: String = "",
    @SerialName("fixed_by") val fixedBy: String = "",
    val fixed: Long = 0,
    val replacement: String = "",
) {
    val proposal get() = owner + " " + type + "  " + have + " → " + want
    val problem get() = state in setOf("missing", "wrong", "bogus", "unreachable")
    override fun toString() = "MailDnsRow"
}

internal data class RecordHistory(val owner: String, val type: String, val action: String, val time: Long) {
    override fun toString() = "RecordHistory"
}

internal data class MailDnsZone(
    val domain: String,
    val kind: String,
    val prompt: String,
    val device: String,
    val checked: Long,
    val rows: List<MailDnsRow>,
    val departed: Long = 0,
    val management: String = "",
    val stage: String = "",
    val since: Long = 0,
    val hold: String = "",
    val history: List<RecordHistory> = emptyList(),
) {
    val custom get() = kind == "custom"
    val managed get() = management == "managed"
    val action get() = departed == 0L && prompt == "fix"
    val needsDelegation get() = rows.any { it.problem && it.type in setOf("NS", "CNAME") && !it.owner.startsWith("_dmarc.") }
    /** Never include an existing provider's MX or a strict receiver in a template. */
    val canIncludeMx get() = custom && departed == 0L &&
        rows.none { it.type in setOf("A", "AAAA") && it.owner == "mta-sts." + domain + "." } &&
        rows.singleOrNull { it.type == "MX" && it.owner == domain + "." }?.let {
            it.state == "missing" && it.have.isBlank() && it.want.startsWith("10 mx.")
        } == true
    override fun toString() = "MailDnsZone"
}

internal data class MailDnsSnapshot(
    val version: Long,
    val domains: List<MailDnsZone>,
    val fixes: List<String>,
    val canApply: Boolean,
) {
    val announced get() = domains.firstOrNull { it.prompt != "hidden" }
    val changes get() = domains.filter { it.action }.flatMap { zone ->
        zone.rows.filter { it.problem && it.replacement.isEmpty() && it.proposal in fixes }
    }
    val reviewed get() = canApply && version > 0 && fixes.isNotEmpty() &&
        changes.map { it.proposal }.sorted() == fixes.sorted()
    val replacements get() = domains.filter { it.action }.flatMap { zone -> zone.rows.filter { it.replacement.isNotEmpty() } }
    override fun toString() = "MailDnsSnapshot"
}

/** The server chooses each record value. The app can request one group or explicitly change DMARC management. */
internal enum class MailDomainAction { Delegate, DelegateDelivery, Policy, Delivery, Manage, ManagedConsent, Stop }

@Serializable
private data class DomainRequest(
    val domain: String,
    val groups: List<String> = emptyList(),
    val manage: Boolean? = null,
)

internal fun domainRequest(domain: String, action: MailDomainAction): String {
    val request = when (action) {
        MailDomainAction.Manage -> DomainRequest(domain, manage = true)
        MailDomainAction.Stop -> DomainRequest(domain, manage = false)
        MailDomainAction.Delegate -> DomainRequest(domain, groups = listOf("delegate"))
        MailDomainAction.DelegateDelivery -> DomainRequest(domain, groups = listOf("delegate", "mx"))
        MailDomainAction.ManagedConsent -> DomainRequest(domain, groups = listOf("managed"))
        MailDomainAction.Policy -> DomainRequest(domain, groups = listOf("dmarc"))
        MailDomainAction.Delivery -> DomainRequest(domain, groups = listOf("mx"))
    }
    return Json.encodeToString(request)
}

@Serializable
internal data class MailDomainChange(
    val ok: Boolean,
    val domain: String,
    @SerialName("apply_url") val applyUrl: String = "",
    val provider: String = "",
    val records: List<MailDnsRow> = emptyList(),
) {
    override fun toString() = "MailDomainChange"
}

private val domainAnswers = Json { ignoreUnknownKeys = true }

/** Keep copy and provider consent separate. Both answers must refer to the exact verified domain. */
internal fun domainAnswer(
    domain: String,
    action: MailDomainAction,
    text: String,
    settings: BurnerRecordSettings = BurnerRecordSettings.default(),
): MailDomainChange? = runCatching {
    val result = domainAnswers.decodeFromString<MailDomainChange>(text)
    require(result.ok && result.domain == domain && domain.isNotBlank())
    val manage = action == MailDomainAction.Manage || action == MailDomainAction.Stop
    require(result.records.isNotEmpty() != result.applyUrl.isNotEmpty())
    require(result.provider.encodeToByteArray().size <= settings.providerNameMaxBytes && result.provider.none { it.isISOControl() })
    require(result.records.all {
        ("." + it.owner).endsWith("." + domain + ".") && it.type.isNotBlank() &&
            it.want.isNotBlank() && it.replacement.isEmpty()
    })
    if (manage) {
        val record = result.records.single()
        require(record.owner == "_dmarc." + domain + ".")
        require(record.type == if (action == MailDomainAction.Manage) "CNAME" else "TXT")
    }
    if (result.applyUrl.isNotEmpty()) {
        val target = URI(requireNotNull(mailWebsite(result.applyUrl)))
        require(!manage && target.fragment == null)
        require(target.path.endsWith("/v2/domainTemplates/providers/bringyour.com/services/mail/apply"))
        val fields = target.rawQuery.split('&').map { URLDecoder.decode(it, "UTF-8") }
        require(fields.count { it.startsWith("domain=") } == 1 && "domain=" + domain in fields)
        val group = when (action) {
            MailDomainAction.Delegate -> "delegate"
            MailDomainAction.DelegateDelivery -> "delegate,mx"
            MailDomainAction.ManagedConsent -> "managed"
            MailDomainAction.Policy -> "dmarc"
            MailDomainAction.Delivery -> "mx"
            else -> return null
        }
        require(fields.count { it.startsWith("groupId=") } == 1 && "groupId=" + group in fields)
        require(fields.singleOrNull { it.startsWith("sig=") }?.length?.let { it > 4 } == true)
    }
    result
}.getOrNull()

private fun SidecarMailRecords.copyForScreen(): MailDnsSnapshot? {
    if (!ok || version <= 0) return null
    val zones = domains ?: return null
    val proposals = fixes ?: return null
    val all = List(zones.len().toInt()) { i ->
        val zone = zones.get(i.toLong())
        val records = zone.records
        val rows = List(records.len().toInt()) { j ->
            val row = records.get(j.toLong())
            MailDnsRow(
                row.owner, row.type, row.state, row.reason.orEmpty(), row.want.orEmpty(), row.have.orEmpty(),
                row.fixedBy.orEmpty(), row.fixed, row.replacement.orEmpty(),
            )
        }
        val events = zone.history
        val history = if (events == null) emptyList() else List(events.len().toInt()) { j ->
            val event = events.get(j.toLong())
            RecordHistory(event.owner, event.type, event.action, event.time)
        }
        MailDnsZone(
            zone.domain.removeSuffix("."), zone.kind, zone.prompt, zone.device.orEmpty(), zone.checked, rows,
            zone.departed, zone.management.orEmpty(), zone.stage.orEmpty(), zone.since, zone.hold.orEmpty(), history,
        )
    }
    require(all.map { it.domain }.distinct().size == all.size)
    val priority = all.sortedWith(compareByDescending<MailDnsZone> { it.action }.thenBy { it.kind }.thenBy { it.domain })
    return MailDnsSnapshot(version, priority, List(proposals.len().toInt()) { proposals.get(it.toLong()) }, canApply)
}

internal class BurnerRecords(private val visit: BurnerMailVisit) {
    private suspend fun request(start: (SidecarMail, SidecarMailRecordsCallback) -> Unit) = visit.call { mail ->
        mailReply<SidecarMailRecords> { reply -> start(mail) { answer, error -> reply(answer, error) } }?.copyForScreen()
    }

    private suspend fun status(start: (SidecarMail, SidecarResultCallback) -> Unit) = visit.call { mail ->
        mailReply<SidecarResult> { reply -> start(mail) { answer, error -> reply(answer, error) } }
            ?.takeIf { it.ok }?.value
    }

    suspend fun read(refresh: Boolean = false) = request { mail, answer -> mail.getMailRecords(refresh, answer) }
    suspend fun check() = request { mail, answer -> mail.checkMailRecords(answer) }
    suspend fun preview() = request { mail, answer -> mail.fixMailRecords(true, answer) }

    suspend fun apply(review: MailDnsSnapshot): MailDnsSnapshot? {
        if (!review.reviewed) return null
        return request { mail, answer -> mail.applyReviewedMailRecords(review.version, answer) }
    }

    suspend fun replace(review: MailDnsSnapshot, row: MailDnsRow): MailDnsSnapshot? {
        if (row !in review.replacements) return null
        return request { mail, answer -> mail.replaceMailRecordKey(row.replacement, answer) }
    }

    suspend fun proofs() = visit.proofs()

    suspend fun state() = status { mail, answer -> mail.getNetworkMailState(answer) }
    suspend fun enable() = status { mail, answer -> mail.enableNetworkMail(answer) }

    suspend fun admin() = visit.canChangeMailDomain()

    fun guided(zone: MailDnsZone, visible: () -> Boolean) =
        GuidedPolicy(
            zone, { visit.current() && visible() }, SystemClock::elapsedRealtime,
            visit.recordSettings.guidedDisplayMillis, visit::domain,
        )

    fun policy(zone: MailDnsZone, visible: () -> Boolean) =
        MailPolicyCheck(zone, { visit.current() && visible() }, visit::domain)

    suspend fun change(
        zone: MailDnsZone,
        action: MailDomainAction,
        policy: MailPolicyCheck?,
    ): MailDomainChange? {
        if (!zone.custom || zone.departed != 0L || zone.prompt == "ask_admin") return null
        if (action in setOf(MailDomainAction.DelegateDelivery, MailDomainAction.Delivery) && !zone.canIncludeMx) return null
        if (action == MailDomainAction.ManagedConsent) return null
        val request = domainRequest(zone.domain, action)
        val text = if (action.delegates) {
            if (policy == null || !policy.recheck(zone)) return null
            visit.domain(request, policy::visible)
        } else visit.domain(request)
        if (text == null) return null
        val result = domainAnswer(zone.domain, action, text, visit.recordSettings) ?: return null
        if (action.delegates) return result.takeIf { policy?.permits(it) == true }
        if (result.records.any { it.owner == "mta-sts." + zone.domain + "." }) return null
        if (action != MailDomainAction.Manage) return result

        // First commit the explicit management choice and publish the backing policy.
        // The only next consent is its CNAME. The original copy instruction works without a provider.
        val consent = MailDomainAction.ManagedConsent
        val answer = visit.domain(domainRequest(zone.domain, consent)) ?: return result.takeIf { visit.current() }
        return domainAnswer(zone.domain, consent, answer, visit.recordSettings)?.takeIf { it.applyUrl.isNotEmpty() } ?: result
    }
}

@Serializable
internal data class DomainProof(
    val domain: String,
    val verified: Boolean,
    @SerialName("txt_name") val txtName: String = "",
    @SerialName("txt_value") val txtValue: String = "",
    @SerialName("fail_millis") val failing: Long = 0,
    @SerialName("check_millis") val checked: Long = 0,
    @SerialName("acme_challenge_target") val acme: String = "",
    @SerialName("dkim_cnames") val aliases: List<Alias> = emptyList(),
) {
    @Serializable
    data class Alias(val name: String, val target: String)

    /** TXT has its own verification result. ACME and DKIM require their own checked DNS observations. */
    fun rows(zone: MailDnsZone?): List<MailDnsRow> {
        if (!verified || zone != null && (!zone.custom || zone.domain != domain || zone.departed > 0)) return emptyList()
        val rows = mutableListOf<MailDnsRow>()
        val scope = "." + domain
        if (txtName.removeSuffix(".").let { it == domain || it.endsWith(scope) } && txtValue.isNotBlank()) {
            rows += MailDnsRow(txtName, "TXT", if (failing == 0L) "ok" else "wrong", want = txtValue)
        }
        fun alias(name: String, target: String) {
            if (target.isBlank() || !name.removeSuffix(".").endsWith("." + domain)) return
            val actual = zone?.rows?.singleOrNull {
                it.type == "CNAME" && it.owner.removeSuffix(".") == name.removeSuffix(".") &&
                    it.want.removeSuffix(".") == target.removeSuffix(".")
            }
            rows += actual ?: MailDnsRow(name, "CNAME", "unknown", want = target)
        }
        alias("_acme-challenge." + domain, acme)
        aliases.forEach { alias(it.name, it.target) }
        return rows
    }

    override fun toString() = "DomainProof"
}

@Serializable
private data class TeamProofs(
    @SerialName("signed_in") val signedIn: Boolean = false,
    @SerialName("member_id") val memberId: String = "",
    val team: Boolean = false,
    val role: String = "",
    val domains: List<DomainProof> = emptyList(),
)

internal fun verifiedDomains(text: String, expectedMember: String): Map<String, DomainProof>? = runCatching {
    val state = domainAnswers.decodeFromString<TeamProofs>(text)
    require(state.signedIn && state.team && expectedMember.isNotBlank() && state.memberId == expectedMember)
    require(state.role in setOf("owner", "admin"))
    val visible = state.domains.filter { it.verified && it.domain.isNotBlank() }
    require(visible.distinctBy { it.domain }.size == visible.size)
    visible.associateBy { it.domain }
}.getOrNull()

/** A verified Team name remains visible when the separate mail read cannot answer.
 * Departed names have a cleanup view only. Never infer verification from a mail result. */
internal class TeamDomainEntry(val domain: String, val proof: DomainProof?, val zone: MailDnsZone?)

internal fun teamDomains(
    proofs: Map<String, DomainProof>,
    snapshot: MailDnsSnapshot?,
): List<TeamDomainEntry> {
    val zones = snapshot?.domains.orEmpty().filter { it.custom }.associateBy { it.domain }
    val entries = proofs.values.mapNotNull { proof ->
        val zone = zones[proof.domain]
        if (!proof.verified || zone != null && zone.departed > 0) null
        else TeamDomainEntry(proof.domain, proof, zone)
    }
    val departed = zones.values.filter { it.departed > 0 }.map { TeamDomainEntry(it.domain, null, it) }
    return (entries + departed).sortedBy { it.domain }
}

/** A Team admin and an owner have separate authority from a personal owner. */
internal fun mayChangeMailDomain(role: String, personal: Boolean) =
    role == "owner" || !personal && role == "admin"

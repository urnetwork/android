package com.bringyour.network.ui.burner.actions

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

// Exact native disclosure. The screen presents the corresponding localized catalog entry.
private const val weakDisclosure = "Weak mode points this host into URnetwork's zone by CNAME. CAA discovery " +
    "follows the CNAME, so URnetwork could publish a CAA record there admitting its own certificate authority " +
    "account and obtain certificates for this host."

@Serializable
private class PolicyRequest(
    val domain: String,
    @SerialName("mail_policy") val action: String,
    val accepted: Boolean = false,
    val host: String = "",
    val owner: String = "",
    val challenge: String = "",
)

@Serializable
private class PolicyAnswer(
    val ok: Boolean,
    val domain: String,
    val state: String,
    val host: String,
    val owner: String,
    val challenge: String = "",
    val disclosure: String = "",
)

private fun dnsName(name: String): Boolean {
    val parts = name.split('.')
    return name.length <= 253 && parts.size >= 2 && parts.all { part ->
        part.length in 1..63 && part.first() != '-' && part.last() != '-' &&
            part.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }
    }
}

internal val MailDomainAction.delegates get() =
    this == MailDomainAction.Delegate || this == MailDomainAction.DelegateDelivery

/** Keep departure cleanup, domain proof, MX and DMARC independent from the delegation step. */
internal fun MailDnsZone.canCopy(row: MailDnsRow, review: MailPolicyCheck.View?): Boolean {
    if (!custom || row !in rows) return false
    if (departed > 0) return true
    if (prompt == "ask_admin") return false
    if (row.owner == domain + "." && row.type in setOf("MX", "TXT") || row.owner == "_dmarc." + domain + ".") return true
    return review?.allows(this) == true
}

/** Only the current normal-mode CNAME, or the strict address pair, may accompany this policy. */
private fun PolicyAnswer.matches(rows: List<MailDnsRow>): Boolean {
    val records = rows.filter { it.owner == host + "." }
    val marker = rows.singleOrNull { it.owner == "_" + host + "." } ?: return false
    if (marker.type != "CNAME" || marker.want != "_" + owner) return false
    if (state == "strict") {
        return records.map { it.type }.sorted() == listOf("A", "AAAA") && records.all { it.want.isNotBlank() }
    }
    return records.singleOrNull()?.let { it.type == "CNAME" && it.want == owner } == true
}

/** A fresh SDK read withdraws the previous review even if its version and contents compare equal. */
internal class MailRecordRead(val snapshot: MailDnsSnapshot?)

/** One visible visit owns the challenge. Only its presented review can be consumed, once. */
internal class MailPolicyCheck(
    private val zone: MailDnsZone,
    private val current: () -> Boolean,
    private val request: suspend (String, () -> Boolean) -> String?,
) {
    inner class View(val host: String, val owner: String, val state: String) {
        val ready get() = state == "approved" || state == "strict"
        fun allows(candidate: MailDnsZone) = ready && candidate === zone && offered === this && current()
    }

    private var offered: View? = null
    private var answer: PolicyAnswer? = null
    private var generation = 0L

    fun visible() = current()

    private suspend fun exchange(message: PolicyRequest): PolicyAnswer? {
        generation++
        val attempt = generation
        offered = null
        answer = null
        if (!current() || !zone.custom || zone.departed != 0L || zone.prompt == "ask_admin") return null
        val raw = request(Json.encodeToString(message), current) ?: return null
        if (!current() || attempt != generation) return null
        val result = runCatching { Json.decodeFromString<PolicyAnswer>(raw) }.getOrNull() ?: return null
        // The SDK emits a fixed, compact object. Reject duplicates, extra fields and empty optionals.
        if (Json.encodeToString(result) != raw || !result.ok || result.domain != zone.domain) return null
        if (!dnsName(zone.domain) || result.host != "mta-sts." + zone.domain || !dnsName(result.host)) return null
        if (!result.owner.startsWith("mta-sts.") || !result.owner.endsWith('.') ||
            !dnsName(result.owner.dropLast(1)) || !dnsName(result.owner.removePrefix("mta-sts.").dropLast(1)) ||
            !result.matches(zone.rows)
        ) return null
        when (result.state) {
            "review" -> if (result.disclosure != weakDisclosure || !result.challenge.matches(Regex("[a-f0-9]{32}"))) return null
            "approved", "strict" -> if (result.challenge.isNotEmpty() || result.disclosure.isNotEmpty()) return null
            else -> return null
        }
        return result
    }

    suspend fun preview(): View? {
        val result = exchange(PolicyRequest(zone.domain, "preview")) ?: return null
        answer = result
        return View(result.host, result.owner, result.state).also { offered = it }
    }

    suspend fun accept(shown: View): Boolean {
        val prior = answer ?: return false
        if (offered !== shown || prior.state != "review") return false
        val accepted = exchange(
            PolicyRequest(
                zone.domain, "accept", accepted = true, host = prior.host,
                owner = prior.owner, challenge = prior.challenge,
            ),
        ) ?: return false
        return accepted.state == "approved" && accepted.host == prior.host && accepted.owner == prior.owner
    }

    suspend fun recheck(candidate: MailDnsZone): Boolean =
        candidate === zone && offered?.ready == true && preview()?.ready == true

    fun permits(change: MailDomainChange): Boolean {
        val proof = answer ?: return false
        return current() && offered?.ready == true && change.domain == zone.domain &&
            (change.applyUrl.isNotEmpty() || proof.matches(change.records))
    }
}

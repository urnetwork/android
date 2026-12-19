package com.bringyour.network.ui.burner.actions

private const val checksPerRecord = 32
private const val historyMillis = 30L * 24 * 60 * 60 * 1_000

private val mailRecordTypes = setOf("A", "AAAA", "CNAME", "MX", "NS", "TLSA", "TXT")
private val checkResults = setOf(
    "check.ok", "check.propagating", "check.missing", "check.wrong",
    "check.unreachable", "check.bogus", "check.by_design", "check.note",
)
private val managedChanges = setOf("manage", "leave", "removed", "changed", "reports", "unsigned", "resume", "step", "stop")

/** The SDK joins public checks and repairs to records still visible in this network.
 * A check carries only the row name, type, time and a closed result code. */
internal fun MailDnsZone.visibleHistory(admin: Boolean, now: Long): List<RecordHistory> {
    if (departed != 0L || history.isEmpty()) return emptyList()
    val visible = rows.groupingBy { it.owner to it.type }.eachCount()
    val checks = history.asSequence().filter { it.action.startsWith("check.") }
        .groupingBy { Triple(it.owner, it.type, it.time) }.eachCount()
    val accepted = history.filter { event ->
        if (event.owner.isBlank() || event.owner.any { it.isISOControl() } || event.type !in mailRecordTypes ||
            event.time <= 0 || visible[event.owner to event.type] != 1
        ) return@filter false
        if (event.action == "repair") return@filter true
        val ownPolicy = admin && prompt != "ask_admin" && custom && event.owner == "_dmarc." + domain + "."
        if (event.action.startsWith("check.")) {
            if (event.time > checked || event.time > now || now - event.time > historyMillis ||
                checks[Triple(event.owner, event.type, event.time)] != 1
            ) return@filter false
            event.action in checkResults ||
                (ownPolicy && event.type == "TXT" && event.action == "check.dmarc_weakened")
        } else {
            ownPolicy && event.action.substringBefore('.') in managedChanges &&
                event.action.substringAfter('.', "") in setOf("none", "quarantine", "reject")
        }
    }
    // Preserve audit order and bound observations independently for each current record.
    val newest = accepted.filter { it.action.startsWith("check.") }.groupBy { it.owner to it.type }
        .values.flatMap { changes -> changes.sortedByDescending { it.time }.take(checksPerRecord) }.toSet()
    return accepted.filter { !it.action.startsWith("check.") || it in newest }
}

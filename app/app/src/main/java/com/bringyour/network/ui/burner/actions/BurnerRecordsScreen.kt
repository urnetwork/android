package com.bringyour.network.ui.burner.actions

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.bringyour.network.R
import com.bringyour.network.ui.burner.burnerLine
import com.bringyour.network.ui.burner.rememberBurnerCopier
import com.bringyour.network.ui.burner.sensitiveCodeClip
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.URI

/** The gear and home announcement refer to the same signed-in sidecar. */
internal class RecordMenu(val visit: BurnerMailVisit) {
    var open by mutableStateOf(false)
    var snapshot by mutableStateOf<MailDnsSnapshot?>(null)
}

@Composable
internal fun rememberRecordMenu(enabled: Boolean, indexer: () -> Unit): RecordMenu? {
    val visit = burnerMailVisit()?.takeIf { enabled } ?: return null
    val menu = remember(visit) { RecordMenu(visit) }
    LaunchedEffect(menu, menu.open) {
        if (!menu.open) menu.snapshot = BurnerRecords(visit).read(refresh = true)
    }
    if (menu.open) {
        RecordsDialog(visit, close = { menu.open = false }, indexer = {
            menu.open = false
            if (visit.current()) indexer()
        })
    }
    return menu
}

@Composable
internal fun RecordMenu.Gear() {
    IconButton(onClick = { if (visit.current()) open = true }) {
        Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.settings))
    }
}

@Composable
internal fun RecordMenu.Announcement() {
    val zone = snapshot?.announced ?: return
    TextButton(onClick = { if (visit.current()) open = true }) {
        Text(zone.domain + " · " + prompt(zone))
    }
}

/** TM9 is accessible only through the current account's Team screen. Recheck entitlement on every write. */
@Composable
internal fun CustomDomainEntry(current: () -> Boolean) {
    val visit = burnerMailVisit()
    if (visit == null || !current()) {
        Text(stringResource(R.string.burner_unavailable))
        return
    }
    var attempt by remember(visit) { mutableStateOf(0) }
    var selected by remember(visit) { mutableStateOf<String?>(null) }
    var loading by remember(visit) { mutableStateOf(true) }
    var entries by remember(visit) { mutableStateOf<List<TeamDomainEntry>?>(null) }
    LaunchedEffect(visit, attempt) {
        loading = true
        entries = null
        val source = BurnerRecords(visit)
        val proofs = source.proofs()
        if (proofs != null && current() && visit.current()) {
            entries = teamDomains(proofs, null)
            val latest = source.read(refresh = true)
            if (current() && visit.current()) entries = teamDomains(proofs, latest)
        }
        loading = false
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (loading) CircularProgressIndicator()
        if (!loading && entries.isNullOrEmpty()) {
            Text(stringResource(if (entries == null) R.string.burner_unavailable else R.string.burner_records_empty))
            TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.retry)) }
        }
        entries.orEmpty().forEach { entry ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(entry.domain, style = MaterialTheme.typography.titleMedium)
                    entry.proof?.let { proof ->
                        Text(stringResource(R.string.burner_cleanup_verified))
                        Text(stringResource(R.string.burner_records_uses))
                        proof.rows(entry.zone).forEach { record ->
                            Text(record.owner + " " + record.type + " · " + stringResource(stateText(record.state)))
                            CopyFields(record)
                        }
                    }
                    entry.zone?.let { Text(prompt(it)) }
                    TextButton(
                        enabled = !loading,
                        onClick = { if (current() && visit.current()) selected = entry.domain },
                    ) { Text(stringResource(R.string.burner_records_title)) }
                }
            }
        }
    }
    selected?.let { name ->
        if (current() && visit.current()) RecordsDialog(visit, domain = name, close = {
            selected = null
            attempt++
        })
    }
}

private sealed interface RecordPage {
    data object List : RecordPage
    data class Zone(val name: String) : RecordPage
    data class Preview(val offered: MailDnsSnapshot) : RecordPage
    data class Copy(val answer: MailDomainChange, val action: MailDomainAction) : RecordPage
}

/** Check now starts the server's own authoritative checks. Progress reads stop at ten minutes or on exit. */
@Composable
private fun RecordsDialog(
    visit: BurnerMailVisit,
    close: () -> Unit,
    domain: String? = null,
    indexer: (() -> Unit)? = null,
) {
    val source = remember(visit) { BurnerRecords(visit) }
    val scope = rememberCoroutineScope()
    var publication by remember(visit) { mutableStateOf(MailRecordRead(null)) }
    val start = domain?.let { RecordPage.Zone(it) } ?: RecordPage.List
    var screen by remember(visit, domain) { mutableStateOf<RecordPage>(start) }
    var busy by remember(visit) { mutableStateOf(false) }
    var admin by remember(visit) { mutableStateOf(false) }
    var status by remember(visit) { mutableStateOf<String?>(null) }
    var failed by remember(visit) { mutableStateOf(false) }
    var poll by remember(visit) { mutableStateOf(false) }

    var foreground by remember(visit) { mutableStateOf<Any?>(null) }
    LifecycleResumeEffect(visit) {
        foreground = Any()
        onPauseOrDispose { foreground = null }
    }

    fun submit(action: suspend () -> Boolean) {
        if (busy || !visit.current()) return
        busy = true
        failed = false
        poll = false
        scope.launch {
            failed = !action()
            busy = false
        }
    }

    fun open() = submit {
        admin = source.admin()
        if (domain == null) status = source.state()
        publication = MailRecordRead(source.read(refresh = true))
        publication.snapshot != null || domain == null && status == "off"
    }

    fun check() = submit {
        val answer = source.check() ?: return@submit false
        publication = MailRecordRead(answer)
        poll = true
        true
    }

    fun navigate(page: RecordPage) {
        poll = false
        failed = false
        screen = page
    }

    fun preview() = submit {
        val answer = source.preview() ?: return@submit false
        if (!answer.reviewed && answer.replacements.isEmpty()) return@submit false
        navigate(RecordPage.Preview(answer))
        true
    }

    fun approve(review: MailDnsSnapshot, row: MailDnsRow?) = submit {
        val changed = if (row == null) source.apply(review) else source.replace(review, row)
        publication = MailRecordRead(changed ?: return@submit false)
        navigate(start)
        poll = true
        true
    }

    fun change(zone: MailDnsZone, action: MailDomainAction, policy: MailPolicyCheck?) = submit {
        val answer = source.change(zone, action, policy) ?: return@submit false
        navigate(RecordPage.Copy(answer, action))
        true
    }

    LaunchedEffect(source) { open() }
    LaunchedEffect(poll, screen, source) {
        if (!poll) return@LaunchedEffect
        repeat(visit.recordSettings.refreshCount) {
            delay(visit.recordSettings.refreshMillis)
            if (!poll || !visit.current()) return@LaunchedEffect
            val latest = source.read()
            if (!poll || !visit.current()) return@LaunchedEffect
            if (latest != null) publication = MailRecordRead(latest)
        }
        poll = false
    }

    fun dismiss() {
        foreground = null
        close()
    }

    MailActionPanel(R.string.burner_records_title, ::dismiss) {
        val current = screen
        if (current != start) {
            TextButton(enabled = !busy, onClick = {
                navigate(start)
                open()
            }) { Text(stringResource(R.string.back)) }
        }
        when {
            !visit.current() -> Text(stringResource(R.string.burner_unavailable))
            busy -> CircularProgressIndicator()
            failed -> {
                Text(stringResource(R.string.burner_unavailable))
                TextButton(onClick = {
                    navigate(start)
                    open()
                }) { Text(stringResource(R.string.retry)) }
            }
            else -> key(current) {
                if (poll) Text(stringResource(R.string.burner_records_checking))
                val read = publication
                val zones = read.snapshot?.domains.orEmpty().filter { domain == null || it.custom && it.domain == domain }
                val activeDomain = when (current) {
                    is RecordPage.Zone -> current.name
                    is RecordPage.Copy -> current.answer.domain.takeIf { current.action.delegates }
                    else -> null
                }
                val zone = zones.singleOrNull { it.domain == activeDomain }
                val session = foreground
                val policy = remember(source, current, read, session, admin) {
                    if (session != null && admin && zone != null && zone.custom && zone.departed == 0L &&
                        zone.prompt != "ask_admin"
                    ) source.policy(zone) {
                        foreground === session && screen === current && publication === read && admin
                    } else null
                }
                val guided = remember(source, current, read, session, admin) {
                    if (current is RecordPage.Zone && session != null && admin && zone?.custom == true &&
                        zone.departed == 0L && zone.management.isEmpty() && zone.prompt != "ask_admin"
                    ) source.guided(zone) {
                        foreground === session && screen === current && publication === read && admin && !busy
                    } else null
                }
                var review by remember(policy) { mutableStateOf<MailPolicyCheck.View?>(null) }
                var loading by remember(policy) { mutableStateOf(policy != null) }
                LaunchedEffect(policy) {
                    review = policy?.preview()
                    loading = false
                }
                when (current) {
                    RecordPage.List -> ZoneList(
                        zones, status, admin, indexer, ::check,
                        enable = {
                            submit {
                                if (source.state() != "off" || !source.admin()) return@submit false
                                status = source.enable()
                                if (status != "on") return@submit false
                                publication = MailRecordRead(source.read(refresh = true))
                                true
                            }
                        },
                        select = { navigate(RecordPage.Zone(it.domain)) },
                    )
                    is RecordPage.Zone -> {
                        if (zone == null) {
                            Text(stringResource(R.string.burner_unavailable))
                        } else {
                            ZoneDetails(
                                zone, admin, ::check, ::preview, review, loading, guided,
                                retry = ::open,
                                accept = { shown ->
                                    submit {
                                        if (policy?.accept(shown) != true) return@submit false
                                        foreground = Any()
                                        true
                                    }
                                },
                                cancel = ::dismiss,
                                change = { change(zone, it, policy) },
                            )
                        }
                    }
                    is RecordPage.Preview -> FixPreview(current.offered) { approve(current.offered, it) }
                    is RecordPage.Copy -> CopyRecords(
                        current.answer,
                        current.action,
                        zones.singleOrNull { it.domain == current.answer.domain },
                        ::check,
                        allowed = !current.action.delegates || review?.ready == true && policy?.permits(current.answer) == true,
                        loading = loading,
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoneList(
    zones: List<MailDnsZone>,
    status: String?,
    admin: Boolean,
    indexer: (() -> Unit)?,
    check: () -> Unit,
    enable: () -> Unit,
    select: (MailDnsZone) -> Unit,
) {
    var confirming by remember { mutableStateOf(false) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(
                stringResource(
                    when (status) {
                        "on" -> R.string.burner_records_on
                        "off" -> R.string.burner_mail_off
                        else -> R.string.burner_unavailable
                    },
                ),
            )
            if (admin && status == "off") {
                if (confirming) {
                    Text(stringResource(R.string.burner_records_enable_note))
                    Button(onClick = enable) { Text(stringResource(R.string.burner_records_enable)) }
                    TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.cancel)) }
                } else {
                    TextButton(onClick = { confirming = true }) { Text(stringResource(R.string.burner_records_enable)) }
                }
            }
            if (indexer != null) TextButton(onClick = indexer) { Text(stringResource(R.string.burner_indexer)) }
        }
        item { Text(stringResource(R.string.team_custom_domain) + " · " + stringResource(R.string.included)) }
        if (zones.isEmpty()) item { Text(stringResource(R.string.burner_records_empty)) }
        items(zones, key = { it.domain }) { zone ->
            Card(onClick = { select(zone) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(zone.domain, style = MaterialTheme.typography.titleMedium)
                    Text(prompt(zone))
                    if (zone.checked > 0) Text(stringResource(R.string.burner_records_checked, whenChecked(zone.checked)))
                }
            }
        }
        item { TextButton(onClick = check) { Text(stringResource(R.string.burner_records_check)) } }
    }
}

private fun whenChecked(time: Long): String =
    DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

@Composable
private fun prompt(zone: MailDnsZone): String = when {
    zone.departed > 0 -> stringResource(R.string.burner_records_remove)
    zone.prompt == "hidden" -> stringResource(R.string.burner_records_ready)
    zone.prompt == "fix" -> stringResource(R.string.burner_records_fix_count, zone.rows.count { it.problem }.toString())
    zone.prompt == "another_device" -> stringResource(
        R.string.burner_records_device,
        burnerLine(zone.device).ifEmpty { stringResource(R.string.burner_provider_other_device) },
    )
    zone.prompt == "ask_admin" -> stringResource(R.string.burner_records_admin)
    zone.prompt == "checking" -> stringResource(R.string.burner_records_checking)
    zone.prompt == "ours" -> stringResource(R.string.burner_records_ours)
    else -> stringResource(R.string.burner_unavailable)
}

@Composable
private fun ZoneDetails(
    zone: MailDnsZone,
    admin: Boolean,
    check: () -> Unit,
    preview: () -> Unit,
    review: MailPolicyCheck.View?,
    loading: Boolean,
    guided: GuidedPolicy?,
    retry: () -> Unit,
    accept: (MailPolicyCheck.View) -> Unit,
    cancel: () -> Unit,
    change: (MailDomainAction) -> Unit,
) {
    val history = zone.visibleHistory(admin, System.currentTimeMillis())
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text(zone.domain, style = MaterialTheme.typography.titleLarge)
            Text(prompt(zone))
            if (zone.action && !zone.custom) {
                Button(onClick = preview) { Text(stringResource(R.string.burner_records_fix)) }
            }
        }
        if (zone.custom && zone.departed == 0L) {
            if (admin && zone.prompt != "ask_admin") {
                item {
                    when {
                        loading -> CircularProgressIndicator()
                        review == null -> {
                            Text(stringResource(R.string.burner_unavailable))
                            TextButton(onClick = retry) { Text(stringResource(R.string.retry)) }
                        }
                        review.state != "strict" -> PolicyHost(review, accept, cancel)
                    }
                }
                item { DomainOptions(zone, review?.ready == true, guided, change) }
            } else {
                item { Text(stringResource(R.string.burner_records_admin)) }
            }
        }
        items(zone.rows) { row ->
            val copy = zone.custom && admin && zone.canCopy(row, review)
            RecordRow(row, copy, zone.departed > 0)
        }
        if (zone.departed == 0L) {
            item { TextButton(onClick = check) { Text(stringResource(R.string.burner_records_check)) } }
            if (history.isNotEmpty()) {
                item { Text(stringResource(R.string.burner_records_history), style = MaterialTheme.typography.titleMedium) }
                items(history) { event ->
                    Text(event.owner + " " + event.type + " · " + eventText(event) + " · " + whenChecked(event.time))
                }
            }
        }
    }
}

@Composable
private fun PolicyHost(review: MailPolicyCheck.View, accept: (MailPolicyCheck.View) -> Unit, cancel: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.burner_records_secure), style = MaterialTheme.typography.titleMedium)
            Text(
                review.host + " → " + review.owner,
                style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
            )
            if (review.ready) {
                Text(stringResource(R.string.burner_records_policy_allowed))
            } else {
                Text(stringResource(R.string.burner_records_policy_disclosure))
                Button(onClick = { accept(review) }) { Text(stringResource(R.string.burner_records_policy_allow)) }
                TextButton(onClick = cancel) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
}

@Composable
private fun DomainOptions(
    zone: MailDnsZone,
    canDelegate: Boolean,
    guided: GuidedPolicy?,
    change: (MailDomainAction) -> Unit,
) {
    var manage by remember(zone) { mutableStateOf(false) }
    var includeDelivery by remember(zone) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (zone.needsDelegation && canDelegate) {
            Text(stringResource(R.string.burner_consent_setup, zone.domain))
            Text(stringResource(R.string.burner_records_delegate))
            if (zone.canIncludeMx) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeDelivery, onCheckedChange = { includeDelivery = it })
                    Text(stringResource(R.string.burner_consent_mx))
                }
            }
            Button(onClick = {
                change(if (includeDelivery && zone.canIncludeMx) MailDomainAction.DelegateDelivery else MailDomainAction.Delegate)
            }) { Text(stringResource(R.string.burner_records_setup)) }
        }
        if (!zone.needsDelegation && zone.canIncludeMx) {
            TextButton(onClick = { change(MailDomainAction.Delivery) }) {
                Text(stringResource(R.string.burner_records_mx_action, stringResource(R.string.copy)))
            }
        }
        Text(stringResource(R.string.burner_records_dmarc), style = MaterialTheme.typography.titleMedium)
        if (zone.managed || zone.management == "leaving") {
            Text(stringResource(R.string.burner_records_managed, zone.stage))
            if (zone.since > 0) Text(whenChecked(zone.since))
            if (zone.hold.isNotEmpty()) {
                Text(holdText(zone.hold))
            }
            if (zone.managed) {
                TextButton(onClick = { change(MailDomainAction.Stop) }) { Text(stringResource(R.string.burner_records_stop)) }
            }
        } else {
            for (choice in listOf(false, true)) {
                Row(
                    modifier = Modifier.fillMaxWidth().selectable(
                        selected = manage == choice,
                        role = Role.RadioButton,
                        onClick = { manage = choice },
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = manage == choice, onClick = null, modifier = Modifier.padding(12.dp))
                    Text(stringResource(if (choice) R.string.burner_records_manage else R.string.burner_records_approve))
                }
            }
            if (!manage && guided != null) GuidedStep(guided) { !manage }
            Text(stringResource(if (manage) R.string.burner_records_manage_note else R.string.burner_records_policy_note))
            Button(onClick = { change(if (manage) MailDomainAction.Manage else MailDomainAction.Policy) }) {
                Text(stringResource(R.string.continue_txt))
            }
        }
    }
}

/** A separate decision copies the proposed TXT only. DNS setup and managed policy stay independent. */
@Composable
private fun GuidedStep(guided: GuidedPolicy, selected: () -> Boolean) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val label = stringResource(R.string.burner_records_dmarc)
    var step by remember(guided) { mutableStateOf<GuidedPolicy.Step?>(null) }
    var copying by remember(guided) { mutableStateOf(false) }
    var done by remember(guided) { mutableStateOf<Boolean?>(null) }
    var attempt by remember(guided) { mutableStateOf(0) }
    LaunchedEffect(guided, attempt) {
        guided.present({ step = it })
    }
    val shown = step
    if (shown == null && done == null) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                done == true -> Text(stringResource(R.string.burner_records_guided_done))
                done == false -> {
                    Text(stringResource(R.string.burner_unavailable))
                    TextButton(onClick = {
                        done = null
                        attempt++
                    }) { Text(stringResource(R.string.retry)) }
                }
                shown != null -> {
                    val ltr = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr)
                    Text(shown.owner, style = ltr)
                    Text(shown.transition, style = ltr)
                    Text(stringResource(
                        if (shown.next == "quarantine") R.string.burner_records_guided_quarantine
                        else R.string.burner_records_guided_reject,
                    ))
                    Button(enabled = !copying, onClick = {
                        if (!copying && selected() && guided.current(shown)) {
                            copying = true
                            scope.launch {
                                val copied = try {
                                    guided.copy(shown) { record ->
                                        val entry = sensitiveCodeClip(label, record).toClipEntry()
                                        if (!isActive || !selected() || !guided.current(shown)) return@copy false
                                        clipboard.setClipEntry(entry)
                                        true
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    false
                                }
                                if (step === shown) {
                                    step = null
                                    copying = false
                                    done = copied
                                }
                            }
                        }
                    }) { Text(stringResource(R.string.burner_records_guided_approve)) }
                }
            }
        }
    }
}

@Composable
private fun eventText(event: RecordHistory): String {
    val change = event.action.substringBefore('.')
    val stage = event.action.substringAfter('.', "")
    return when (change) {
        "check" -> stringResource(
            when (stage) {
                "propagating" -> R.string.burner_records_history_pending
                "unreachable" -> R.string.burner_records_history_unreachable
                "bogus" -> R.string.burner_records_history_bogus
                "dmarc_weakened" -> R.string.burner_records_history_weakened
                else -> stateText(stage)
            },
        )
        "repair" -> stringResource(R.string.burner_records_fixed)
        "manage", "step", "resume" -> stringResource(R.string.burner_records_managed, stage)
        "leave", "stop" -> stringResource(R.string.burner_records_stopped)
        "removed", "changed" -> stringResource(R.string.burner_records_replaced)
        "reports", "unsigned" -> stringResource(R.string.burner_records_hold, stage)
        else -> stringResource(R.string.burner_unavailable)
    }
}

@Composable
private fun holdText(hold: String): String {
    val parts = hold.split(' ')
    return when {
        parts.size == 3 && parts.first() == "unsigned" -> stringResource(
            R.string.burner_records_unsigned,
            parts[1],
            parts[2],
        )
        hold == "removed" -> stringResource(R.string.burner_records_replaced)
        hold == "cache" -> stringResource(R.string.burner_records_checking)
        else -> stringResource(R.string.burner_records_reports)
    }
}

@Composable
private fun RecordRow(row: MailDnsRow, copy: Boolean, removing: Boolean) {
    var expanded by remember(row) { mutableStateOf(removing) }
    Card(onClick = { expanded = !expanded }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(recordPurpose(row)), style = MaterialTheme.typography.titleMedium)
            Text(row.type + " · " + stringResource(stateText(row.state)))
            if (expanded) {
                if (copy) {
                    CopyFields(row)
                } else {
                    Text(row.owner)
                    Text(row.want)
                }
                if (row.have != row.want && row.have.isNotEmpty()) {
                    Text(stringResource(R.string.burner_records_current, row.have))
                }
            }
        }
    }
}

private fun recordPurpose(row: MailDnsRow) = when {
    row.type == "MX" -> R.string.burner_records_delivery
    row.type == "TLSA" -> R.string.burner_records_encrypted
    row.owner.startsWith("_dmarc.") -> R.string.burner_records_policy
    row.owner.contains("._domainkey.") || row.owner.startsWith("_domainkey.") -> R.string.burner_records_signing
    row.owner.startsWith("_smtp._tls.") -> R.string.burner_records_tls
    row.owner.startsWith("_mta-sts.") || row.owner.startsWith("mta-sts.") -> R.string.burner_records_secure
    row.type == "TXT" -> R.string.burner_records_sender
    else -> R.string.burner_records_delivery
}

private fun stateText(state: String) = when (state) {
    "ok" -> R.string.burner_cleanup_verified
    "missing" -> R.string.burner_records_missing
    "wrong", "bogus" -> R.string.burner_records_wrong
    "propagating" -> R.string.burner_records_checking
    "by_design", "note" -> R.string.burner_records_note
    else -> R.string.burner_unavailable
}

/** Only an exact preview can be applied. Conflicting device keys need their own separate confirmation. */
@Composable
private fun FixPreview(snapshot: MailDnsSnapshot, approve: (MailDnsRow?) -> Unit) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (snapshot.reviewed) {
            item {
                Text(stringResource(R.string.burner_records_fix_count, snapshot.changes.size.toString()))
                Text(stringResource(R.string.burner_records_only))
            }
            items(snapshot.changes) { RecordRow(it, copy = false, removing = false) }
            item { Button(onClick = { approve(null) }) { Text(stringResource(R.string.burner_records_fix)) } }
        }
        items(snapshot.replacements) { row ->
            Text(stringResource(R.string.burner_records_replace))
            RecordRow(row, copy = false, removing = false)
            Button(onClick = { approve(row) }) { Text(stringResource(R.string.burner_records_replace_button)) }
        }
    }
}

@Composable
private fun CopyFields(row: MailDnsRow) {
    for (value in listOf(row.owner, row.type) + row.want.lines()) {
        if (value.isBlank()) continue
        val copy = rememberBurnerCopier(value, 1500L, R.string.burner_records_title)
        Text(value)
        TextButton(onClick = copy.copy) { Text(stringResource(if (copy.copied) R.string.copied else R.string.copy)) }
    }
}

/** Open a validated consent URL only on a tap. Copy remains available when provider setup is unprovisioned. */
@Composable
private fun CopyRecords(
    change: MailDomainChange,
    action: MailDomainAction,
    zone: MailDnsZone?,
    check: () -> Unit,
    allowed: Boolean,
    loading: Boolean,
) {
    val browser = LocalUriHandler.current
    var failed by remember(change) { mutableStateOf(false) }
    var awaitingReturn by remember(change) { mutableStateOf(false) }
    LifecycleResumeEffect(change) {
        if (awaitingReturn) {
            awaitingReturn = false
            check()
        }
        onPauseOrDispose { }
    }
    if (!allowed) {
        if (loading) CircularProgressIndicator() else Text(stringResource(R.string.burner_unavailable))
        return
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text(change.domain, style = MaterialTheme.typography.titleMedium) }
        if (change.provider.isNotEmpty()) {
            item { Text(stringResource(R.string.burner_consent_dns, change.provider)) }
        }
        if (change.applyUrl.isNotEmpty()) {
            item {
                val host = change.provider.ifEmpty { URI(change.applyUrl).host }
                Button(onClick = {
                    awaitingReturn = true
                    failed = runCatching { browser.openUri(change.applyUrl) }.isFailure
                    if (failed) awaitingReturn = false
                }) { Text(stringResource(R.string.burner_records_provider, host)) }
                if (failed) Text(stringResource(R.string.burner_unavailable))
            }
            if (zone != null) {
                items(zone.rows) { row ->
                    Text(row.owner + " " + row.type + " · " + stringResource(stateText(row.state)))
                }
            }
        } else {
            item { Text(stringResource(R.string.burner_consent_copy), style = MaterialTheme.typography.titleMedium) }
        }
        if (action == MailDomainAction.Stop) item { Text(stringResource(R.string.burner_records_replace_cname)) }
        items(change.records) { row ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(recordPurpose(row)), style = MaterialTheme.typography.titleMedium)
                    CopyFields(row)
                    val live = zone?.rows?.singleOrNull {
                        it.owner == row.owner && it.type == row.type && it.want == row.want
                    }
                    Text(stringResource(stateText(live?.state ?: row.state)))
                }
            }
        }
        item {
            Text(stringResource(R.string.burner_records_wait))
            Button(onClick = check) { Text(stringResource(R.string.burner_records_check)) }
        }
    }
}

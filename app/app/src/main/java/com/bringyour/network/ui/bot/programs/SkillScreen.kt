package com.bringyour.network.ui.bot.programs

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.bringyour.network.R
import com.bringyour.network.ui.bot.balance.computeBalanceMoney
import com.bringyour.network.ui.bot.botSanitize
import com.bringyour.network.ui.components.tabletReadableColumn
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** T54 through T59. Text and gestures remain private to the active enrollment. */
@Composable
internal fun SkillScreen(
    page: SkillPage,
    owner: SkillPageModel,
    talk: ((String) -> Unit)? = null,
) {
    BackHandler(onBack = owner::back)
    val locale = LocalConfiguration.current.locales[0]
    val wide = LocalConfiguration.current.screenWidthDp >= 720
    var query by remember(page) { mutableStateOf("") }
    var all by remember(page) { mutableStateOf(false) }
    var reviewed by remember(page) { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize().tabletReadableColumn().testTag("skill-screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TextButton(onClick = owner::back) { Text(stringResource(R.string.back)) }
            val header = when (page) {
                is SkillPage.Notices -> R.string.skills_reach
                is SkillPage.Link -> R.string.skills_link
                is SkillPage.Changes, is SkillPage.Compare -> R.string.update
                is SkillPage.Removal -> R.string.remove
                is SkillPage.Keep -> R.string.skills_keep
                is SkillPage.Detail, is SkillPage.Review, is SkillPage.Result -> R.string.skills_import
                else -> R.string.skills_featured
            }
            Text(stringResource(header), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
        }
        when (page) {
            SkillPage.Busy -> item { CircularProgressIndicator() }
            SkillPage.Failed -> item {
                Text(stringResource(R.string.programs_failed))
                TextButton(onClick = { owner.close(); owner.open() }) { Text(stringResource(R.string.retry)) }
            }
            SkillPage.Done -> item { Text(stringResource(R.string.done)) }
            is SkillPage.Gallery -> {
                item {
                    Text(stringResource(R.string.skills_intro))
                    OutlinedTextField(query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.bot_sessions_search_action)) }, singleLine = true)
                }
                val visible = page.cards.filter {
                    it.skill.name.contains(query, true) || it.skill.summary.contains(query, true) || it.skill.category.contains(query, true)
                }
                if (all) {
                    items(visible, key = { it.skill.name }) { SkillTile(it, page, owner, Modifier.fillMaxWidth()) }
                } else {
                    for ((category, rows) in visible.groupBy { it.skill.category }) {
                        item {
                            Text(botSanitize(category), style = MaterialTheme.typography.titleMedium)
                            if (wide) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (card in rows) SkillTile(card, page, owner, Modifier.width(256.dp))
                                }
                            } else {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(rows, key = { it.skill.name }) { SkillTile(it, page, owner, Modifier.width(256.dp)) }
                                }
                            }
                        }
                    }
                }
                item {
                    if (!all && visible.isNotEmpty()) {
                        TextButton(onClick = { all = true }) {
                            Text(stringResource(R.string.bot_agents_show_all) + " (" + visible.size + ")")
                        }
                    }
                    Button(onClick = { owner.act(page) { link(page) } }, modifier = Modifier.testTag("import-link")) {
                        Text(stringResource(R.string.skills_link))
                    }
                    if (visible.isNotEmpty()) Text(stringResource(R.string.skills_folder))
                }
                items(page.installed) { state ->
                    val ref = checkNotNull(state.reference)
                    TextButton(onClick = { owner.act(page) { detail(page, state) } }) {
                        Text(botSanitize(ref.name + " · " + state.phase))
                    }
                }
            }
            is SkillPage.Link -> item {
                var input by remember(page) { mutableStateOf(page.input) }
                OutlinedTextField(input, onValueChange = { input = it }, modifier = Modifier.fillMaxWidth().testTag("skill-source"),
                    label = { Text(stringResource(R.string.skills_paste)) }, singleLine = true)
                Button(enabled = input.isNotBlank(), onClick = {
                    val value = input.trim()
                    owner.act(page) { detect(page, value, null) }
                }) { Text(stringResource(R.string.migration_bar_review)) }
            }
            is SkillPage.Notices -> {
                items(page.shown) { notice ->
                    Text(botSanitize(notice.id + " · " + notice.version), style = MaterialTheme.typography.titleMedium)
                    Text(botSanitize(notice.summary))
                    Text(stringResource(R.string.bot_run_exposed), style = MaterialTheme.typography.titleSmall)
                    notice.exposed.forEach { Text(botSanitize(it)) }
                    Text(stringResource(R.string.bot_run_private), style = MaterialTheme.typography.titleSmall)
                    notice.privateLines.forEach { Text(botSanitize(it)) }
                }
                item {
                    Button(onClick = { owner.act(page) { acknowledge(page) } }, modifier = Modifier.testTag("skill-disclosures")) {
                        Text(stringResource(R.string.continue_txt))
                    }
                    TextButton(onClick = owner::back) { Text(stringResource(R.string.not_now)) }
                }
            }
            is SkillPage.Review -> {
                val review = page.preview.data
                page.card?.skill?.let { pin ->
                    item {
                        Text(botSanitize(pin.summary), style = MaterialTheme.typography.titleMedium)
                        Text(botSanitize(pin.detail))
                        pin.commands.forEach { (key, value) -> Text(botSanitize(key + " · " + value)) }
                        Text(botSanitize(pin.repo + " · " + pin.date))
                        pin.sites.forEach { Text(botSanitize(it)) }
                    }
                    items(pin.folders) { folder ->
                        Text(botSanitize(folder.path + " · " + folder.licence))
                        Text(botSanitize(folder.attribution))
                        if (folder.notice.isNotBlank()) Text(botSanitize(folder.notice))
                    }
                }
                item { SkillValuesView(review.reference, review.offer) }
                items(review.notices.orEmpty()) { Text(botSanitize(it)) }
                items(review.reasons.orEmpty().toList()) { (host, reason) -> Text(botSanitize(host + " · " + reason)) }
                items(review.items.orEmpty()) { choice ->
                    Row {
                        Column(Modifier.weight(1f)) {
                            Text(botSanitize(choice.kind + " · " + choice.name))
                            Text(botSanitize(choice.path), fontFamily = FontFamily.Monospace)
                            if (choice.reason.isNotEmpty()) Text(botSanitize(choice.reason))
                        }
                        Switch(checked = choice.enabled, enabled = !choice.blocked && page.card == null, onCheckedChange = { enable ->
                            val choices = review.items.orEmpty().filterNot { it.blocked }.associate {
                                it.path to JsonPrimitive(when {
                                    it.path == choice.path -> enable
                                    enable && it.kind == choice.kind && it.name == choice.name -> false
                                    else -> it.enabled
                                })
                            }
                            val updates = JsonObject(page.settings + ("items" to JsonObject(choices)))
                            owner.act(page) { detect(page, page.source, page.card, updates) }
                        })
                    }
                }
                item {
                    Button(onClick = { owner.act(page) { get(page) } }, modifier = Modifier.testTag("confirm-skill")) {
                        Text(stringResource(if (page.card == null) R.string.skills_import else R.string.skills_get))
                    }
                    TextButton(onClick = owner::back) { Text(stringResource(R.string.not_now)) }
                }
            }
            is SkillPage.Detail -> {
                val ref = checkNotNull(page.state.reference)
                item {
                    Text(botSanitize(page.state.phase))
                    Text(computeBalanceMoney(page.state.spent, locale))
                    SkillValuesView(ref, null)
                    if (talk != null && page.state.phase in setOf("ready", "stopped")) {
                        Button(onClick = { talk(ref.name) }) { Text(stringResource(R.string.skills_talk)) }
                    }
                }
                page.warning?.withdrawal?.let { warning ->
                    item {
                        Text(botSanitize(warning.date + " · " + warning.reason), color = MaterialTheme.colorScheme.error)
                        Text(botSanitize(warning.advice))
                        TextButton(onClick = { owner.act(page) { reviewKeep(page) } }) { Text(stringResource(R.string.skills_keep)) }
                    }
                }
                item {
                    TextButton(onClick = { owner.act(page) { changes(page) } }) { Text(stringResource(R.string.update)) }
                    TextButton(onClick = { owner.act(page) { removal(page) } }) { Text(stringResource(R.string.remove)) }
                }
            }
            is SkillPage.Changes -> {
                val update = page.update
                item {
                    SkillValuesView(update.before, null)
                    HorizontalDivider()
                    SkillValuesView(update.after.reference, update.after.offer)
                }
                items(update.commits.orEmpty()) { commit ->
                    Text(botSanitize(commit.commit + " · " + commit.date + " · " + commit.author))
                    Text(botSanitize(commit.message))
                }
                items(update.files.orEmpty()) { file ->
                    TextButton(onClick = { owner.act(page) { this.file(page, file) } }) {
                        Text(botSanitize(file.area + " · " + file.path))
                    }
                    Text(botSanitize(file.before + " → " + file.after), fontFamily = FontFamily.Monospace)
                }
                items(update.licences.orEmpty()) { licence ->
                    Text(botSanitize(licence.folder + " · " + licence.before + " → " + licence.after))
                }
                item {
                    if (update.needsLicence) {
                        Row {
                            Checkbox(checked = reviewed, onCheckedChange = { reviewed = it })
                            Text(stringResource(R.string.skills_terms))
                        }
                    }
                    Button(enabled = !update.needsLicence || reviewed, onClick = {
                        val accepted = reviewed
                        owner.act(page) { this.update(page, accepted) }
                    }) { Text(stringResource(R.string.update)) }
                    TextButton(onClick = owner::back) { Text(stringResource(R.string.not_now)) }
                }
            }
            is SkillPage.Compare -> item {
                Text(botSanitize(page.file.path))
                if (page.file.binary) Text(stringResource(R.string.skills_binary)) else {
                    Text(botSanitize(page.file.before.orEmpty()), fontFamily = FontFamily.Monospace)
                    HorizontalDivider()
                    Text(botSanitize(page.file.after.orEmpty()), fontFamily = FontFamily.Monospace)
                }
            }
            is SkillPage.Removal -> item {
                Text(botSanitize(page.action.name + " · " + page.action.enclave + " · " + page.action.commit))
                Text(stringResource(R.string.skills_remove))
                Button(onClick = { owner.act(page) { remove(page) } }) { Text(stringResource(R.string.remove)) }
                TextButton(onClick = owner::back) { Text(stringResource(R.string.cancel)) }
            }
            is SkillPage.Keep -> item {
                Text(botSanitize(page.current.name + " · " + page.warning.commit))
                Text(botSanitize(page.warning.withdrawal.reason))
                Button(onClick = { owner.act(page) { keep(page) } }) { Text(stringResource(R.string.skills_keep)) }
                TextButton(onClick = owner::back) { Text(stringResource(R.string.cancel)) }
            }
            is SkillPage.Result -> item { Text(botSanitize(page.receipt.phase)) }
        }
    }
}

@Composable
private fun SkillTile(card: SkillCard, page: SkillPage.Gallery, owner: SkillPageModel, modifier: Modifier) {
    val state = page.installed.singleOrNull { it.reference?.name == card.skill.name }
    Card(modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(botSanitize(card.skill.name), style = MaterialTheme.typography.titleMedium)
            Text(botSanitize(card.skill.summary))
            Text(botSanitize(card.skill.category))
            TextButton(onClick = {
                if (state == null) owner.act(page) { detect(page, card.skill.name, card) }
                else owner.act(page) { detail(page, state) }
            }) { Text(stringResource(if (state == null) R.string.skills_get else R.string.widget_open)) }
        }
    }
}

@Composable
private fun SkillValuesView(reference: SkillReference, offer: SkillOffer?) {
    val v = reference.values
    val locale = LocalConfiguration.current.locales[0]
    Text(botSanitize(reference.name), style = MaterialTheme.typography.titleMedium)
    Text(botSanitize(v.source), fontFamily = FontFamily.Monospace)
    Text(botSanitize(v.commit), fontFamily = FontFamily.Monospace)
    Text(botSanitize(v.formats.joinToString()))
    Text(botSanitize(v.harness + " · " + v.model + " · " + v.size))
    if (offer != null) {
        Text(botSanitize(offer.provider + " · " + offer.label))
        Text(computeBalanceMoney(offer.price, locale) + " · " + stringResource(R.string.skills_hour))
    }
    Text(stringResource(R.string.skills_limit) + " · " + computeBalanceMoney(v.budget, locale))
    Text(botSanitize(v.repo + " · " + v.egress + " · " + v.runtimeHosts.joinToString()))
    v.env.forEach { Text(botSanitize(it.name + "=" + it.value), fontFamily = FontFamily.Monospace) }
    v.licences.forEach { Text(stringResource(R.string.skills_licence) + " · " + botSanitize(it.path + " · " + it.spdx)) }
}

package com.bringyour.network.ui.burner.group

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.bringyour.network.R
import com.bringyour.network.ui.burner.taskWords
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSearch
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.sdk.Sdk

internal interface PeopleActions {
    fun refresh() = Unit
    fun choose(memberId: String, chosen: Boolean) = Unit
    fun search(query: String) = Unit
    fun more() = Unit
}

/** The people to choose for a group (B15, B17), or why there is nobody but the person. */
internal fun KitColumnScope.peoplePicker(people: PeopleUi, actions: PeopleActions, onTeam: () -> Unit) {
    when (people.scope) {
        Sdk.SidecarMailPeopleTeam -> {
            if (people.canSearch) block("people-search") { PeopleSearch(actions::search) }
            rows(people.rows, key = { "choose:" + it.key }) { person ->
                KitRow(
                    title = personName(person),
                    supporting = kitFacts(
                        personLine(person),
                        taskWords(person.task, R.string.burner_group_write_unknown) { R.string.burner_group_partial },
                    ),
                    end = KitEnd.Switch(person.chosen) { actions.choose(person.key, it) },
                )
            }
            more(people.more, "", key = "people-more", onMore = actions::more)
            if (people.count == 0) block("nobody") { KitMessage(stringResource(R.string.burner_group_nobody), inCard = true) }
            if (people.canInvite) {
                group("invite") {
                    KitRow(
                        title = stringResource(R.string.burner_group_invite),
                        supporting = stringResource(R.string.burner_group_invite_line),
                        end = KitEnd.Go(),
                        onClick = onTeam,
                    )
                }
            }
        }
        // the whole sentence shows, which a row's one line would cut
        Sdk.SidecarMailPeopleAlone, Sdk.SidecarMailPeopleNotSignedIn -> block("team") {
            KitMessage(
                stringResource(
                    if (people.scope == Sdk.SidecarMailPeopleAlone) {
                        R.string.burner_group_create_team_to_add_people
                    } else {
                        R.string.burner_group_member_sign_in
                    },
                ),
                action = KitAction(stringResource(R.string.account_team), onClick = onTeam),
                inCard = true,
            )
        }
        else -> block("team-unknown") {
            KitMessage(
                stringResource(R.string.burner_group_team_status_unavailable),
                action = if (people.read.shown.body == KitBody.Skeleton) {
                    null
                } else {
                    KitAction(stringResource(R.string.retry), onClick = actions::refresh)
                },
                inCard = true,
            )
        }
    }
}

@Composable
internal fun PeopleSearch(onSearch: (String) -> Unit) {
    var query by remember { mutableStateOf(TextFieldValue()) }
    KitSearch(
        value = query,
        onChange = { next ->
            query = next
            onSearch(next.text)
        },
        label = stringResource(R.string.burner_search_title),
    )
}

/** What a person is called: by the Team, else by their address, else by their role. */
@Composable
internal fun personName(person: Person): String {
    val name = person.name.ifEmpty { pageAddress(person.address) }.ifEmpty { roleWord(person.role) }
    return if (person.me) stringResource(R.string.route_you) else name
}

@Composable
internal fun personLine(person: Person): String? = kitFacts(
    pageAddress(person.address).takeIf { person.address.isNotEmpty() && (person.me || person.name.isNotEmpty()) },
    roleWord(person.role).takeIf { person.role.isNotEmpty() && (person.me || person.name.isNotEmpty() || person.address.isNotEmpty()) },
)

@Composable
private fun roleWord(role: String): String = when (role) {
    "owner" -> stringResource(R.string.team_people_role_owner)
    "admin" -> stringResource(R.string.team_people_role_admin)
    "guest" -> stringResource(R.string.guest)
    else -> stringResource(R.string.team_people_role_member)
}

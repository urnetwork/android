package com.bringyour.network.ui.burner

import androidx.annotation.StringRes
import com.bringyour.network.R
import kotlinx.serialization.Serializable

/**
 * Burner's screens under its home (Route.BurnerHome), as its navigation graph
 * names them (BurnerNavGraph.kt). Each is a type of its own here, not one of
 * ui/MainNavViewModel.kt's Route, so a Burner track adds a screen without
 * touching the app's navigation. Route.fromString knows none of them, which
 * the tab bar reads as a screen pushed on the selected tab.
 *
 * An address, a label or a message's id in a route goes in the navigation's
 * saved state, on the device alone; no code, password or text of a message
 * ever does.
 */
@Serializable
sealed interface BurnerRoute {
    // B3
    @Serializable
    data object AllInboxes : BurnerRoute

    // B4 and B20, one inbox by its address
    @Serializable
    data class Inbox(val address: String) : BurnerRoute

    // B12, a message by its id
    @Serializable
    data class Message(val id: String) : BurnerRoute

    // B5, of one inbox by its address, or of everything with ""
    @Serializable
    data class Search(val address: String = "") : BurnerRoute

    // B6, a category by its label
    @Serializable
    data class Category(val label: String) : BurnerRoute

    // B8's new category, inside the app
    @Serializable
    data object NewCategory : BurnerRoute

    // B15
    @Serializable
    data object NewGroup : BurnerRoute

    // B16, a group by its address
    @Serializable
    data class Group(val address: String) : BurnerRoute

    // B10 and B11
    @Serializable
    data object Indexer : BurnerRoute

    // a new message, from an inbox's address or "" for none
    @Serializable
    data class Compose(val from: String = "") : BurnerRoute

    // an answer to a message, by its id
    @Serializable
    data class Reply(val id: String) : BurnerRoute

    // a message passed on, by its id
    @Serializable
    data class Forward(val id: String) : BurnerRoute

    // what was written and not sent, and what is on its way
    @Serializable
    data object Outbox : BurnerRoute

    // one of those, by its id in the Outbox
    @Serializable
    data class Kept(val id: String) : BurnerRoute
}

/** A Burner screen that is not built yet: its name and one line on what it will do. */
internal data class BurnerComing(
    @StringRes val titleId: Int,
    @StringRes val lineId: Int,
)

/**
 * What each screen will be, until its track builds it and its line here goes
 * (.stack/plan/ANDROID-UI.md section 6, L7 to L10). Null for one that is built.
 */
internal fun burnerComing(route: BurnerRoute): BurnerComing? = when (route) {
    BurnerRoute.AllInboxes, is BurnerRoute.Inbox, is BurnerRoute.Message -> null
    is BurnerRoute.Compose, is BurnerRoute.Reply, is BurnerRoute.Forward, BurnerRoute.Outbox, is BurnerRoute.Kept -> null
    is BurnerRoute.Search -> BurnerComing(R.string.burner_search_title, R.string.burner_coming_search_line)
    is BurnerRoute.Category -> BurnerComing(R.string.burner_category, R.string.burner_coming_category_line)
    BurnerRoute.NewCategory -> BurnerComing(R.string.burner_new_category, R.string.burner_coming_new_category_line)
    BurnerRoute.NewGroup -> BurnerComing(R.string.burner_new_group, R.string.burner_coming_new_group_line)
    is BurnerRoute.Group -> BurnerComing(R.string.burner_group, R.string.burner_coming_group_line)
    BurnerRoute.Indexer -> BurnerComing(R.string.burner_indexer, R.string.burner_coming_indexer_line)
}

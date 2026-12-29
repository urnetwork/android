package com.bringyour.network.ui.burner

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
    data class Inbox(val address: String, val fromGroup: Boolean = false, val groupRepoId: String = "") : BurnerRoute

    // B12, a message by its id
    @Serializable
    data class Message(val id: String) : BurnerRoute

    // B5, of one inbox by its address, or of everything with ""
    @Serializable
    data class Search(val address: String = "", val category: String = "", val groupRepoId: String = "") : BurnerRoute

    // B6, a category by its label, with the form of a new login over it (B8)
    @Serializable
    data class Category(val label: String, val addSite: Boolean = false) : BurnerRoute

    // B14, every message under one burner's label
    @Serializable
    data class CategoryInbox(val label: String) : BurnerRoute

    // B8's new category, inside the app
    @Serializable
    data object NewCategory : BurnerRoute

    // B15
    @Serializable
    data object NewGroup : BurnerRoute

    // B16, a group by its address
    @Serializable
    data class Group(val address: String) : BurnerRoute

    // B18, of one inbox by its address, or the inboxes to choose from with ""
    @Serializable
    data class MailTools(val address: String = "", val groupRepoId: String = "") : BurnerRoute

    // B23 and B24, the senders of the inboxes, or of Spam
    @Serializable
    data class Cleanup(val spam: Boolean = false) : BurnerRoute

    // B26, who sent a message, by its id
    @Serializable
    data class BlockSender(val messageId: String) : BurnerRoute

    // B25, on one of its filters, or on all of it with ""
    @Serializable
    data class Blocked(val filter: String = "") : BurnerRoute

    // B18's Rules
    @Serializable
    data object Rules : BurnerRoute

    // B18's Spam
    @Serializable
    data object Spam : BurnerRoute

    // B18's Forwarding
    @Serializable
    data object Forwarding : BurnerRoute

    // one decision of B25 by its key, changed to choice
    @Serializable
    data class ChangeSender(val key: String, val choice: String) : BurnerRoute

    // B21 and B22
    @Serializable
    data object Records : BurnerRoute

    // what devices that were removed had deleted, for the person to delete or keep
    @Serializable
    data object RemovedDeletions : BurnerRoute

    // what devices that were removed erased of the conversations, for the person to erase for good or bring back
    @Serializable
    data object HiddenTexts : BurnerRoute

    // B10 and B11
    @Serializable
    data object Indexer : BurnerRoute

    // a new message, from an inbox's address or "" for none
    @Serializable
    data class Compose(val from: String = "") : BurnerRoute

    // a new message as a link of another asks for it, by that message's id and the link's number
    @Serializable
    data class ComposeLink(val id: String, val link: Int) : BurnerRoute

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

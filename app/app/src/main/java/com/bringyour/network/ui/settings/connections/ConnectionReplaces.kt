package com.bringyour.network.ui.settings.connections

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.bot.run.values
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarConnectionReplace
import com.bringyour.sdk.SidecarConnectionReplaceList
import com.bringyour.sdk.SidecarReadState

/**
 * What removed devices could still sign in to (sdk, sidecar_connection_replaces.go), on Connected services and on
 * Other devices. Removing a device ends nothing at the services, so each is listed until the person saw to it. Without
 * an answer it is not known, which is never told as nothing.
 */
@Immutable
internal data class ReplacesUi(val read: PageRead, val rows: List<ConnectionReplace> = emptyList())

@Immutable
internal data class ConnectionReplace(
    val key: String,
    // an Sdk.SidecarReplace*: an account at a service, or a calendar's own password or address
    val kindId: String,
    // the person's name for it
    val label: String,
    // an account's; the name is "" where the network's policy lists the service no more
    val serviceId: String = "",
    val serviceName: String = "",
    val accountName: String = "",
    // a calendar's: an Sdk.SidecarCalendarForm*, its server, and where its password is ended, an Sdk.SidecarCalendarReach*
    val formId: String = "",
    val host: String = "",
    val reachId: String = "",
    // the removed devices that had a name
    val deviceNames: List<String> = emptyList(),
    val lostOrStolen: Boolean = false,
    // one of them held it for certain; without it, it may have
    val held: Boolean = false,
    // signed in to again since, or a calendar removed since: the old sign-in or password may still work
    val renewed: Boolean = false,
    val gone: Boolean = false,
    // Replace can sign in again from here, else on another device that is signed in to it
    val canReplace: Boolean = false,
    // the service ends no single sign-in: the person ends the old one there before they sign in again. Without it Replace ends it
    val keepsOld: Boolean = false,
    // where they end it, "" where that isn't known
    val pageUrl: String = "",
)

internal fun replacesUi(read: SidecarReadState, replaces: SidecarConnectionReplaceList?) = ReplacesUi(
    read = read.toPage(),
    rows = replaces?.let { sdkValues(it.len(), it::get, ::connectionReplace) }.orEmpty(),
)

private fun connectionReplace(replace: SidecarConnectionReplace) = ConnectionReplace(
    key = replace.key,
    kindId = replace.kindId,
    label = replace.label,
    serviceId = replace.serviceId,
    serviceName = replace.serviceName,
    accountName = replace.accountName,
    formId = replace.formId,
    host = replace.host,
    reachId = replace.reachId,
    deviceNames = replace.deviceNames.values(),
    lostOrStolen = replace.lostOrStolen,
    held = replace.held,
    renewed = replace.renewed,
    gone = replace.gone,
    canReplace = replace.canReplace,
    keepsOld = replace.keepsOld,
    pageUrl = replace.pageUrl,
)

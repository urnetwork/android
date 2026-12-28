package com.bringyour.network.ui.burner.allowed

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.burner.MailTask
import com.bringyour.network.ui.burner.toUi
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarMailAllowedDomain
import com.bringyour.sdk.SidecarMailAllowedSnapshot
import com.bringyour.sdk.SidecarMailAllowedViewController

/**
 * The domains that mail goes to from this device although their mail server can't be authenticated (sdk,
 * sidecar_mail_allowed_view_controller.go). Whom the person writes to is theirs: no domain stands in a log, a crash
 * report or the saved state of a page.
 */
@Immutable
internal data class MailAllowedUi(
    val read: PageRead,
    val domains: List<AllowedDomain> = emptyList(),
    // the one that the page asked for, allowed or not
    val shown: AllowedDomain? = null,
) {
    /** Mail goes to [domain] now, as far as this page knows. */
    fun allows(domain: String): Boolean = domains.any { it.allowed && it.domain.equals(domain, ignoreCase = true) }
}

@Immutable
internal data class AllowedDomain(
    val domain: String,
    val allowed: Boolean = false,
    // 0 for no end
    val endMillis: Long = 0,
    val canAllow: Boolean = false,
    val canEnd: Boolean = false,
    // an Sdk.SidecarMailAllowedAct*, and what became of it
    val act: String = "",
    val task: MailTask = MailTask(),
) {
    override fun toString() = "AllowedDomain"
}

/** The person's choice of how long, the shortest first. */
internal val allowDays = listOf(Sdk.SidecarMailAllowDay, Sdk.SidecarMailAllowWeek, Sdk.SidecarMailAllowMonth)

internal fun mailAllowedController(controller: SidecarMailAllowedViewController) =
    object : KitController<SidecarMailAllowedSnapshot, MailAllowedUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarMailAllowedSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarMailAllowedSnapshot) = snapshot.version
        override fun close() = controller.close()
        override fun read(snapshot: SidecarMailAllowedSnapshot, previous: MailAllowedUi?) = MailAllowedUi(
            read = snapshot.read.toPage(),
            domains = sdkValues(snapshot.domains.len(), snapshot.domains::get, ::allowedDomain),
            shown = snapshot.shown?.let(::allowedDomain),
        )
    }

private fun allowedDomain(domain: SidecarMailAllowedDomain) = AllowedDomain(
    domain = domain.domain,
    allowed = domain.allowed,
    endMillis = domain.endMillis,
    canAllow = domain.canAllow,
    canEnd = domain.canEnd,
    act = domain.act,
    task = domain.task?.toUi() ?: MailTask(),
)

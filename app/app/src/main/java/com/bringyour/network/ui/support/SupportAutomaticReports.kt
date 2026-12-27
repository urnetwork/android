package com.bringyour.network.ui.support

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.sidecar.checkedSidecarReply
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.pageDate
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The person's grant of automatic failure reports for their network (§28.6, sdk sidecar_support_auto.go). */
@Immutable
internal data class SupportAutomatic(
    val on: Boolean,
    // when it ends by itself, 0 while it is off
    val untilMillis: Long,
    // the days it lasts once turned on
    val days: Int,
    // whether the network lets such a report go
    val allowed: Boolean,
    val busy: Boolean = false,
    // what the person set last wasn't kept
    val failed: Boolean = false,
)

@Serializable
private class SupportAutomaticJson(
    val on: Boolean? = null,
    @SerialName("expires_ms") val expiresMillis: Long = 0,
    @SerialName("default_days") val defaultDays: Int? = null,
    val network: Boolean = false,
)

/** AutomaticReports' and SetAutomaticReports' answer: the network's grant, or null for text that is not one, which is never taken for off. */
internal fun supportAutomaticOf(json: String): SupportAutomatic? = runCatching {
    val view = SidecarJson.decodeFromString(SupportAutomaticJson.serializer(), checkedSidecarReply(json))
    SupportAutomatic(
        on = requireNotNull(view.on) { "automatic reports without on" },
        untilMillis = view.expiresMillis,
        days = requireNotNull(view.defaultDays) { "automatic reports without default_days" },
        allowed = view.network,
    )
}.getOrNull()

/** SetAutomaticReports' request, for the sdk's own count of days. */
internal fun supportAutomaticRequest(on: Boolean): String = buildJsonObject { put("on", on) }.toString()

/**
 * The grant as the sheet of the person's agents shows it. [read] and [write]
 * are the sdk's calls on the open Sidecar: null where none is open, and they
 * throw where the device keeps no such grant. Main thread.
 */
internal class SupportAutomaticReports(private val read: suspend () -> String?, private val write: suspend (requestJson: String) -> String?) {
    /** Null until it is read, and on a device that keeps no such grant: then there is no switch. */
    var shown by mutableStateOf<SupportAutomatic?>(null)
        private set

    suspend fun load() {
        shown = null
        shown = answered(read)
    }

    /** The person's own act. What the switch shows after it is what the sdk holds, read back rather than assumed. */
    suspend fun set(on: Boolean) {
        val before = shown?.takeUnless { it.busy } ?: return
        shown = before.copy(busy = true, failed = false)
        val now = answered { write(supportAutomaticRequest(on)) }
        // the sheet was opened again meanwhile
        if (shown?.busy != true) return
        shown = now ?: before.copy(failed = true)
    }

    private suspend fun answered(ask: suspend () -> String?): SupportAutomatic? = try {
        ask()?.let(::supportAutomaticOf)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}

/** The switch, and what it lets go said before the person turns it on. */
@Composable
internal fun ColumnScope.SupportAutomaticContent(automatic: SupportAutomatic, onSet: (Boolean) -> Unit) {
    KitGroup(Modifier.padding(top = KitSpace.l)) {
        KitRow(
            title = stringResource(R.string.support_automatic),
            supporting = when {
                automatic.on -> stringResource(R.string.support_automatic_until, pageDate(automatic.untilMillis))
                !automatic.allowed -> stringResource(R.string.support_agents_policy)
                else -> null
            },
            enabled = !automatic.busy && (automatic.on || automatic.allowed),
            end = KitEnd.Switch(automatic.on, onSet),
        )
    }
    KitNote(stringResource(R.string.support_automatic_detail, automatic.days), Modifier.padding(top = KitSpace.s))
}

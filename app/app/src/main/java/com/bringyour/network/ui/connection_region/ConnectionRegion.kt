package com.bringyour.network.ui.connection_region

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.sdk.Sdk
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The connection region is the country the user says they connect from (the
 * ingress country). It only picks how the app resolves URnetwork's own names
 * (ingress DNS); the tunnel's traffic DNS settings (egress) never read it.
 * Stored as "" for "Other / Undisclosed".
 */
const val UNDISCLOSED_REGION = ""

/**
 * Where the connection region is kept: the network space values, local only.
 * The login control and the settings picker use the same store.
 */
interface ConnectionRegionStore {
    fun get(): String

    /**
     * Stores the region and returns the stored value; an unknown code is
     * stored as [UNDISCLOSED_REGION]
     */
    fun set(countryCode: String): String
}

/**
 * The regions with a recommendation and the resolvers each selects
 * (sdk `IngressCountryCodes`, `IngressDohUrls`, `IngressPlainDnsServers`)
 */
interface ConnectionRegionCatalog {
    fun countryCodes(): List<String>
    fun dohUrls(countryCode: String): List<String>
    fun plainDnsServers(countryCode: String): List<String>
    /**
     * The picker's codes in the sdk's order (`ConnectionRegionOrder`): Other /
     * Undisclosed ("") first, then [codes] by [names], their names in the
     * app's language paired by index, collated for it
     */
    fun order(codes: List<String>, names: List<String>): List<String>
}

/**
 * One picker row. [displayName] is null for "Other / Undisclosed", which the
 * ui shows from its string resource.
 */
data class ConnectionRegionOption(
    val countryCode: String,
    val displayName: String?,
) {
    val isUndisclosed: Boolean
        get() = countryCode == UNDISCLOSED_REGION
}

/**
 * The resolvers a region selects: encrypted DoH ahead of the defaults, and an
 * unencrypted last resort used only for URnetwork names. Both empty means the
 * default resolvers.
 */
data class ConnectionRegionResolvers(
    val dohUrls: List<String>,
    val plainDnsServers: List<String>,
) {
    val usesDefaults: Boolean
        get() = dohUrls.isEmpty() && plainDnsServers.isEmpty()
}

/**
 * Picker model shared by the login control and the dns settings screen.
 * Selecting writes the store, which applies in place from the next lookup.
 */
class ConnectionRegionModel(
    private val store: ConnectionRegionStore,
    private val catalog: ConnectionRegionCatalog,
    private val displayName: (String) -> String,
) {
    var selected by mutableStateOf(store.get())
        private set

    fun refresh() {
        selected = store.get()
    }

    /**
     * "Other / Undisclosed" first, then exactly the regions with a
     * recommendation, by localized name: the sdk's order
     * ([ConnectionRegionCatalog.order]) over the names the app gives
     */
    fun options(): List<ConnectionRegionOption> {
        val codes = catalog.countryCodes()
        return catalog.order(codes, codes.map { displayName(it) }).map { code ->
            if (code == UNDISCLOSED_REGION) {
                ConnectionRegionOption(UNDISCLOSED_REGION, null)
            } else {
                ConnectionRegionOption(code, displayName(code))
            }
        }
    }

    fun resolvers(countryCode: String = selected): ConnectionRegionResolvers {
        if (countryCode == UNDISCLOSED_REGION) {
            return ConnectionRegionResolvers(listOf(), listOf())
        }
        return ConnectionRegionResolvers(
            dohUrls = catalog.dohUrls(countryCode),
            plainDnsServers = catalog.plainDnsServers(countryCode),
        )
    }

    fun select(countryCode: String): String {
        selected = store.set(countryCode)
        return selected
    }
}

/**
 * The sdk's one rule for a failure's text (sdk cant_reach.go IsCantReachError):
 * whether it means URnetwork could not be reached at all, as against an http
 * status or an auth or validation answer. Every app asks the sdk, so the same
 * failure raises the prompt on every platform (support inbox 7956, 7973).
 */
internal fun sdkIsCantReachError(message: String): Boolean = Sdk.isCantReachError(message)

/**
 * The sdk's one rule for a signed-in connect (sdk cant_reach.go
 * CantReachOnStall): whether the window's diagnosis has just turned to the
 * platform being unreachable (WindowStatus.stallReason).
 */
internal fun sdkCantReachOnStall(previousStallReason: String, stallReason: String): Boolean =
    Sdk.cantReachOnStall(previousStallReason, stallReason)

/**
 * The person closed the prompt (sdk cant_reach.go NoteCantReachClosed): failed
 * calls don't raise it again until URnetwork answers, or a sign-in fails.
 */
internal fun sdkNoteCantReachClosed() = Sdk.noteCantReachClosed()

/**
 * Whether an api failure raises the prompt: the app could not reach URnetwork
 * (a network level failure), as opposed to the platform answering with an auth
 * or validation error, and not just once. The sdk decides (`cantReachText`,
 * [sdkIsCantReachError]), Android's own transport exceptions included, by
 * their text, which names their class: one failed call is not an outage, and
 * failures that last the sdk's hold are.
 */
fun isUrnetworkUnreachable(
    err: Throwable?,
    cantReachText: (String) -> Boolean = ::sdkIsCantReachError,
): Boolean {
    if (err == null) {
        return false
    }
    when (err) {
        is UnknownHostException,
        is SocketTimeoutException,
        is ConnectException,
        is NoRouteToHostException -> return cantReachText(err.toString())
    }
    val message = err.message ?: return false
    return cantReachText(message)
}

/**
 * "Can't reach URnetwork — choose where you're connecting from". Api call sites
 * report failures, and a signed-in connect reports its window's diagnosis; the
 * prompt opens the connection region picker. It never changes the region
 * itself. The rules are the sdk's (`cantReachText`, `cantReachOnStall`).
 *
 * The window reports with the app closed too, and the prompt shows when the app
 * is next in front. So a prompt the window raised goes once the window says
 * something else: the app opened hours later does not say what was over long
 * before.
 *
 * Any prompt goes once URnetwork was reached, as on Windows and Apple
 * (ConnectionRegion.h PromptEnd, CantReachPromptState.swift): a sign-in landed
 * ([dismiss]), or the connection turned connected with its window's diagnosis
 * not the platform being unreachable ([noteConnection]). A prompt a failed call
 * raised stayed up over a working connection until it was closed by hand. Its
 * region shortcut is part of it, and goes with it. Safe for concurrent use.
 */
class CantReachPrompt(
    private val cantReachText: (String) -> Boolean = ::sdkIsCantReachError,
    private val cantReachOnStall: (String, String) -> Boolean = ::sdkCantReachOnStall,
    private val noteCantReachClosed: () -> Unit = ::sdkNoteCantReachClosed,
) {
    private val visibleState = MutableStateFlow(false)
    val visible: StateFlow<Boolean> = visibleState.asStateFlow()

    // the window's diagnosis that alone raised the prompt, null while none did
    private var raisedByStallReason: String? = null

    // connected, with the window's diagnosis not the platform being unreachable
    private var reached = false

    /**
     * Shows the prompt when `err` is a network-level failure. True when shown.
     */
    fun report(err: Throwable?): Boolean {
        if (!isUrnetworkUnreachable(err, cantReachText)) {
            return false
        }
        synchronized(this) {
            raisedByStallReason = null
            visibleState.value = true
        }
        return true
    }

    /**
     * A signed-in connect's window report: shows the prompt when its
     * diagnosis has just turned to the platform being unreachable, once per
     * turn, as Windows does, and takes away the one it raised when its
     * diagnosis turns to anything else. `previousStallReason` is the diagnosis
     * of the report before. True when shown.
     */
    fun reportStall(previousStallReason: String, stallReason: String): Boolean {
        val shown = cantReachOnStall(previousStallReason, stallReason)
        synchronized(this) {
            if (shown) {
                if (!visibleState.value) {
                    raisedByStallReason = stallReason
                }
                visibleState.value = true
            } else if (raisedByStallReason != null && raisedByStallReason != stallReason) {
                dismiss()
            }
        }
        return shown
    }

    /**
     * A signed-in connect's connection and its window's diagnosis, as they are
     * now. The prompt goes when the connection turns connected with the
     * diagnosis not the platform being unreachable: URnetwork was reached.
     */
    fun noteConnection(connected: Boolean, stallReason: String) {
        // the sdk is asked only when connected: no sdk object is loaded before
        // first unlock, when the service reports no connection
        val reachedNow = connected && !cantReachOnStall("", stallReason)
        synchronized(this) {
            val wasReached = reached
            reached = reachedNow
            if (reachedNow && !wasReached) {
                dismiss()
            }
        }
    }

    /**
     * The user closed it. The balance is read every minute, so without a
     * connection the prompt was back over the page within a minute of a Close.
     */
    fun close() {
        noteCantReachClosed()
        dismiss()
    }

    /** It is over: a sign-in landed, or the user opened the picker. */
    fun dismiss() {
        synchronized(this) {
            raisedByStallReason = null
            visibleState.value = false
        }
    }

    companion object {
        /**
         * The app-wide prompt, shown by the login and main nav hosts
         */
        val shared = CantReachPrompt()
    }
}

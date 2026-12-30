package com.bringyour.network.ui.account.storage

import android.app.KeyguardManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTakeoutViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The copy's page, also for the row that leads to it. A copy that goes on writes into the picked folder through the app. */
internal fun ViewModel.takeoutPage(
    host: SidecarHost,
    access: SidecarSdkAccess,
    resolver: ContentResolver,
    // false where a page shows nothing of it: it opens nothing then
    wanted: Boolean = true,
): SidecarPage<*, SidecarTakeoutViewController, TakeoutUi> = sidecarPage(
    host,
    access,
    { sidecar, api ->
        if (!wanted) return@sidecarPage null
        sidecar.storage()?.setFolders(DocumentFolders(resolver))
        sidecar.openTakeoutViewController(api)
    },
    ::takeoutController,
    isLoading = { it.read.isLoading },
)

/** What a press goes by: never what an earlier controller showed, which had the folder and the logins that this one has yet to be told. */
internal fun takeoutNow(page: SidecarPage<*, *, TakeoutUi>): Flow<TakeoutUi?> = snapshotFlow { page.current }

@HiltViewModel
internal class TakeoutViewModel @Inject constructor(
    host: SidecarHost,
    access: SidecarSdkAccess,
    @ApplicationContext context: Context,
) : ViewModel() {
    val hostState = host.state
    private val resolver = context.contentResolver
    private val keyguard = context.getSystemService(KeyguardManager::class.java)

    // where the copy is, and the folder that only it may write to, until it is whole or given up
    private val kept = context.getSharedPreferences("takeout", Context.MODE_PRIVATE)
    val takeout = takeoutPage(host, access, resolver)

    val start = TakeoutStart(
        viewModelScope,
        ui = takeoutNow(takeout),
        calls = {
            takeout.controller?.let { controller ->
                object : TakeoutCalls {
                    override fun cannotUnlock() = controller.cannotUnlock()
                    override fun choosePlaceAndBegin(folder: String, name: String, logins: Boolean, word: String) =
                        controller.choosePlaceAndBegin(folder, name, logins, word)

                    override fun goOn(folder: String, name: String, word: String) = controller.goOn(folder, name, word)
                }
            }
        },
        keep = ::keep,
        nameOf = { folder -> withContext(Dispatchers.IO) { folderName(resolver, folder) } },
        canUnlock = ::canUnlock,
    )

    init {
        viewModelScope.launch {
            snapshotFlow { !start.busy && takeout.current?.let(::isDoneWithFolder) == true }
                .collect { if (it) letGo() }
        }
    }

    // no copy is on its way, waits to go on, or can begin in it
    private fun isDoneWithFolder(ui: TakeoutUi): Boolean =
        ui.actId.isEmpty() && (ui.stateId == Sdk.SidecarTakeoutStateDone || ui.stateId in BEGINS && ui.place != kept.getString(FOLDER, null))

    /** Whether the phone has a screen lock that the app can ask for. */
    fun canUnlock(): Boolean = keyguard?.isDeviceSecure == true

    /** Whether the app may still write where its copy is: the person can take that back in the phone's settings. */
    fun holdsCopy(): Boolean = holds(copyFolder())

    /** The folder of the copy that goes on, stopped or is whole, "" for none. The sdk has no address of it once it began. */
    fun copyFolder(): String = kept.getString(LAST, null).orEmpty()

    /** The person closed the result, or gave the copy up. */
    fun forgetFolder() = kept.edit().remove(LAST).apply()

    private fun holds(place: String): Boolean = resolver.persistedUriPermissions.any { it.uri.toString() == place && it.isWritePermission }

    private fun keep(folder: Uri) {
        val place = folder.toString()
        if (kept.getString(FOLDER, null) != place) {
            letGo()
            // one that the app may write to already is an export's, and stays the export's to let go
            if (!holds(place) && runCatching { resolver.takePersistableUriPermission(folder, GRANT) }.isSuccess) kept.edit().putString(FOLDER, place).apply()
        }
        kept.edit().putString(LAST, place).apply()
    }

    private fun letGo() {
        val folder = kept.getString(FOLDER, null) ?: return
        runCatching { resolver.releasePersistableUriPermission(Uri.parse(folder), GRANT) }
        kept.edit().remove(FOLDER).apply()
    }

    private companion object {
        const val GRANT = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        const val FOLDER = "folder"
        const val LAST = "last"
    }
}

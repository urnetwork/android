package com.bringyour.network.ui.support

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.JwtManager
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.signedInPerson
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarSupportNotificationListener
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * [SupportNotifications] on the app's open Sidecar. The main screen holds it,
 * so it lives while any tab shows; with the shell closed no Sidecar is open
 * and nothing here runs.
 */
@HiltViewModel
class SupportNoticesViewModel @Inject constructor(
    @ApplicationContext context: Context,
    host: SidecarHost,
    access: SidecarSdkAccess,
    presence: SupportPresence,
    jwtManager: JwtManager,
) : ViewModel() {
    private val notifications = SupportNotifications(
        SupportReplyNotification(context, person = { signedInPerson(jwtManager.jwtFlow.value) }),
    )

    init {
        viewModelScope.launch { host.forgets.collect { notifications.setForgets(it) } }
        viewModelScope.launch { presence.showing.collect { notifications.setShowing(it) } }
        viewModelScope.launch { access.sidecar.collectLatest { sidecar -> if (sidecar != null) listen(sidecar) } }
    }

    // Support() can wait for the sealed store, so not on the main thread
    private suspend fun listen(sidecar: Sidecar): Unit = withContext(Dispatchers.IO) {
        val owner = runCatching { sidecar.sidecarId?.idStr }.getOrNull().orEmpty()
        withContext(Dispatchers.Main) { notifications.setOwner(owner) }
        val sub = runCatching {
            sidecar.support().addNotificationListener(
                SidecarSupportNotificationListener { json ->
                    // an exception out of a gomobile callback ends the process
                    val notification = json?.let(::supportNotificationOf) ?: return@SidecarSupportNotificationListener
                    launch(Dispatchers.Main) { notifications.take(notification) }
                },
            )
        }.getOrNull()
        try {
            awaitCancellation()
        } finally {
            sub?.close()
        }
    }
}

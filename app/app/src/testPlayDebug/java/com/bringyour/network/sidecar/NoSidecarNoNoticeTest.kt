package com.bringyour.network.sidecar

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.os.Looper
import com.bringyour.network.JwtManager
import com.bringyour.network.R
import com.bringyour.network.ui.bot.leftopen.LeftOpenNotifications
import com.bringyour.network.ui.bot.programs.ProgramNotifications
import com.bringyour.network.ui.bot.review.DeliveryNotifications
import com.bringyour.network.ui.support.SupportNoticesViewModel
import com.bringyour.network.ui.support.SupportPresence
import com.bringyour.sdk.Sidecar
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The host where the sdk's snapshot has session 0: it says where the sidecar stands, and has none for the person signed in. */
private class HostWithoutSession : SidecarHost, SidecarSdkAccess {
    override val state = MutableStateFlow<SidecarHostState>(SidecarHostState.Starting)
    override val forgets = MutableStateFlow(true)
    override val events = MutableSharedFlow<SidecarHostEvent>()
    override val detail = MutableStateFlow(SidecarHostDetail())
    override val sidecar: SessionHandles<Sidecar> = MutableStateFlow<Sidecar?>(null).sessionHandles { it }
    override val phoneOffline = MutableStateFlow(false)
    override val teamSignInChanges = MutableStateFlow(Unit)
    override val memberEnrollmentChanges = MutableStateFlow(Unit)

    @Volatile
    var asked = 0

    override fun teamSignIn(sidecar: Sidecar) = null.also { asked += 1 }

    override fun teamNetworkId(sidecar: Sidecar) = null.also { asked += 1 }

    override fun memberEnrollment(sidecar: Sidecar) = null.also { asked += 1 }
}

/**
 * Where another member's sidecar is in the person's place, or nobody can say yet
 * whose it is, the system shows nothing of it: no notification is posted, and so
 * none counts on the app's icon, and what the last person was told is withdrawn.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, instrumentedPackages = ["go.", "com.bringyour.sdk."])
class NoSidecarNoNoticeTest {

    @Test
    fun nothingIsPostedWithoutASession() {
        val app = RuntimeEnvironment.getApplication()
        val manager = app.getSystemService(NotificationManager::class.java)
        // the last person's, of a delivery that waited for them (DeliveryNotifications)
        manager.notify(7_502, Notification.Builder(app, "private_delivery_review").setSmallIcon(R.drawable.ic_status).build())
        assertEquals(1, manager.activeNotifications.size)

        val host = HostWithoutSession()
        val worker = Executors.newSingleThreadExecutor()
        val scope = CoroutineScope(Job() + Dispatchers.Main.immediate)
        DeliveryNotifications(app, host, host, worker, post = { it() }).start(scope)
        ProgramNotifications(app, host, host, worker).start(scope)
        LeftOpenNotifications(app, host, host, worker).start(scope)
        SupportNoticesViewModel(app, host, host, SupportPresence(), JwtManager())
        try {
            for (state in listOf(
                SidecarHostState.Starting,
                SidecarHostState.Locked(),
                SidecarHostState.Unenrolled(SidecarHostState.CORE_REASON_KEYSTORE_LOST),
                SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_OTHER_SIGN_IN),
                SidecarHostState.Unavailable(SidecarHostState.UNAVAILABLE_PERSON_UNKNOWN),
                // whatever the state says, there is no Sidecar to ask
                SidecarHostState.Online,
            )) {
                host.state.value = state
                shadowOf(Looper.getMainLooper()).idle()
                worker.submit {}.get()
                shadowOf(Looper.getMainLooper()).idle()
                assertEquals("$state", 0, manager.activeNotifications.size)
            }
            assertEquals(0, host.asked)
        } finally {
            scope.cancel()
            worker.shutdownNow()
        }
    }
}

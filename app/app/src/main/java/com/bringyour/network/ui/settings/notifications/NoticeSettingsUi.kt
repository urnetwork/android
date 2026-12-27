package com.bringyour.network.ui.settings.notifications

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.SidecarNoticeSettingsSnapshot
import com.bringyour.sdk.SidecarNoticeSettingsViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** What this phone tells its person while the app is closed, and when it does so without a sound. */
@Immutable
internal data class NoticeSettingsUi(
    val rows: List<NoticeSetting> = emptyList(),
    val quietOn: Boolean = false,
    // minutes after midnight, the phone's own time
    val quietFromMinute: Int = 0,
    val quietToMinute: Int = 0,
    // an Sdk.SidecarNoticeError*
    val errorId: String = "",
)

/** One kind of notice: an Sdk.SidecarNoticeRow*, and an Sdk.SidecarNoticeBlocked* where the phone lets it show none. */
@Immutable
internal data class NoticeSetting(val kindId: String, val on: Boolean, val blockedId: String = "")

internal fun noticeSettingsController(controller: SidecarNoticeSettingsViewController) =
    object : KitController<SidecarNoticeSettingsSnapshot, NoticeSettingsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarNoticeSettingsSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarNoticeSettingsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarNoticeSettingsSnapshot, previous: NoticeSettingsUi?) = NoticeSettingsUi(
            rows = sdkValues(snapshot.rows.len(), snapshot.rows::get) { NoticeSetting(it.kindId, it.on, it.blockedId) },
            quietOn = snapshot.quietOn,
            quietFromMinute = snapshot.quietFromMinute.toInt(),
            quietToMinute = snapshot.quietToMinute.toInt(),
            errorId = snapshot.errorId,
        )
    }

/** Settings > Notifications. The switches are the person's own, for this phone alone. */
@HiltViewModel
internal class NoticeSettingsViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val settings = sidecarPage(host, access, { _, _ -> access.openNoticeSettings() }, ::noticeSettingsController)
}

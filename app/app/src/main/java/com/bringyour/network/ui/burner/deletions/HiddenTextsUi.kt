package com.bringyour.network.ui.burner.deletions

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarHiddenTextsSnapshot
import com.bringyour.sdk.SidecarHiddenTextsViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/**
 * What devices that the person removed erased of their conversations, hidden until they answer
 * (sdk, sidecar_hidden_texts_view_controller.go): all of it, or what hides one message.
 */
@Immutable
internal data class HiddenTextsUi(
    val read: PageRead,
    val rows: List<HiddenText> = emptyList(),
    // this device may bring them back
    val canShow: Boolean = false,
    val oneMessage: Boolean = false,
    // an Sdk.SidecarHiddenTextsAct* being done, and the row it is of
    val actId: String = "",
    val actKey: String = "",
    // an Sdk.SidecarHiddenTextsNotice*, and why nothing was done
    val noticeId: String = "",
    val noticeErrorId: String = "",
) {
    override fun toString() = "HiddenTextsUi"

    /** The last answer did all it says: a sheet over one message has nothing more to ask. */
    val answered: Boolean get() = noticeId == Sdk.SidecarHiddenTextsNoticeErased || noticeId == Sdk.SidecarHiddenTextsNoticeShown
}

/** What one removed device's erasing hides. [review] names what the person is shown of it, and goes with their answer. */
@Immutable
internal data class HiddenText(
    val key: String,
    val review: String,
    val deviceName: String = "",
    // what tells it apart where it has no name
    val shortId: String = "",
    // 0 where it is no conversation's
    val conversationCount: Int = 0,
) {
    override fun toString() = "HiddenText"
}

/** What the person can do, each by their own press alone. */
internal interface HiddenTextsActions {
    fun refresh() = Unit

    /** Erases it for good, once the person confirmed it. */
    fun keepErased(shown: HiddenText) = Unit
    fun showAgain(shown: HiddenText) = Unit
    fun dismissNotice() = Unit
}

/** The actions on whatever controller the page has at the press. */
internal fun hiddenTextsActions(controller: () -> SidecarHiddenTextsViewController?) = object : HiddenTextsActions {
    override fun refresh() {
        controller()?.refresh()
    }

    override fun keepErased(shown: HiddenText) {
        controller()?.keepErased(shown.key, shown.review)
    }

    override fun showAgain(shown: HiddenText) {
        controller()?.showAgain(shown.key, shown.review)
    }

    override fun dismissNotice() {
        controller()?.dismissNotice()
    }
}

/** All of it: its page, and the rows that lead there. */
@HiltViewModel
internal class HiddenTextsViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {
    val hostState = host.state
    val texts = sidecarPage(host, access, { sidecar, api -> sidecar.openHiddenTextsViewController(api, "") }, ::hiddenTextsController)
}

/** One message's, opened with its sheet and closed with it. */
@HiltViewModel
internal class HiddenTextViewModel @Inject constructor(private val host: SidecarHost, private val access: SidecarSdkAccess) : ViewModel() {
    var page: SidecarPage<*, SidecarHiddenTextsViewController, HiddenTextsUi>? by mutableStateOf(null)
        private set
    val actions = hiddenTextsActions { page?.controller }

    fun open(entryIds: String) {
        close()
        page = sidecarPage(viewModelScope, host, access, { sidecar, api -> sidecar.openHiddenTextsViewController(api, entryIds) }, ::hiddenTextsController)
    }

    fun close() {
        page?.close()
        page = null
    }

    override fun onCleared() = close()
}

internal fun hiddenTextsController(controller: SidecarHiddenTextsViewController) =
    object : KitController<SidecarHiddenTextsSnapshot, HiddenTextsUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }

        // few, and each whole
        override fun snapshotSince(version: Long): SidecarHiddenTextsSnapshot? = controller.snapshot
        override fun version(snapshot: SidecarHiddenTextsSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarHiddenTextsSnapshot, previous: HiddenTextsUi?): HiddenTextsUi {
            val rows = snapshot.rows
            return HiddenTextsUi(
                read = snapshot.read.toPage(),
                rows = sdkValues(rows.len(), rows::get) { HiddenText(it.key, it.review, it.deviceName, it.shortId, it.conversationCount.toInt()) },
                canShow = snapshot.canShow,
                oneMessage = snapshot.oneMessage,
                actId = snapshot.actId,
                actKey = snapshot.actKey,
                noticeId = snapshot.noticeId,
                noticeErrorId = snapshot.noticeErrorId,
            )
        }
    }

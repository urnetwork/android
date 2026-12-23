package com.bringyour.network.ui.bot.leftopen

import androidx.lifecycle.ViewModel
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitBody
import com.bringyour.network.ui.kit.sidecarPage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** What T35 to T37 let the person do. A decision names the revision or the version it was shown at. */
internal interface BotLeftOpenActions {
    fun retry() = Unit
    fun loadOlder() = Unit
    fun loadNewer() = Unit
    fun setAtNewest(atNewest: Boolean) = Unit

    // the list itself is looked at, not only the indicator
    fun setLooking(looking: Boolean) = Unit

    // limits the rows to a group, "" for all, and to the words
    fun search(groupKey: String, words: String) = Unit
    fun openItem(key: String) = Unit
    fun openProblem(programId: String, itemKey: String) = Unit
    fun openWork(runId: String, agentId: String, itemKey: String) = Unit

    // closes the review, else the item
    fun back() = Unit
    fun finish(row: BotLeftOpenRow) = Unit
    fun finishRecommended(row: BotLeftOpenRow) = Unit
    fun drop(row: BotLeftOpenRow) = Unit
    fun restore(row: BotLeftOpenRow) = Unit
    fun finishAll(groupKey: String) = Unit
    fun dropAll(groupKey: String) = Unit

    fun retryReview() = Unit
    fun loadOlderOfReview() = Unit
    fun loadNewerOfReview() = Unit
    fun setAtNewestOfReview(atNewest: Boolean) = Unit
    fun searchReview(kind: String, words: String) = Unit
    fun setPractice(version: Long, practice: String) = Unit
    fun setAlways(version: Long, always: Boolean) = Unit
    fun setClosePull(version: Long, closePull: Boolean) = Unit
    fun setAnswer(answer: String) = Unit
    fun choose(part: Int, option: Int, chosen: Boolean) = Unit
    fun setOther(part: Int, chosen: Boolean, text: String) = Unit
    fun reviewAnswer(version: Long) = Unit
    fun confirm(version: Long) = Unit
}

/** What the Bot left open (T1's indicator, T35 to T37): the sdk's controller, for the person signed in. */
@HiltViewModel
class BotLeftOpenViewModel @Inject constructor(host: SidecarHost, access: SidecarSdkAccess) : ViewModel() {

    // why the page has no controller, where it has none
    internal val host: StateFlow<SidecarHostState> = host.state

    internal val sidecar = sidecarPage(
        host = host,
        access = access,
        isLoading = { ui: BotLeftOpenUi -> ui.shown.body == KitBody.Skeleton },
        adapt = ::SdkBotLeftOpenController,
        open = { sidecar, api -> sidecar.openLeftOpenViewController(api) },
    )

    internal val actions: BotLeftOpenActions = object : BotLeftOpenActions {
        private val controller get() = sidecar.controller

        override fun retry() = controller?.retry() ?: Unit
        override fun loadOlder() = controller?.loadOlder() ?: Unit
        override fun loadNewer() = controller?.loadNewer() ?: Unit
        override fun setAtNewest(atNewest: Boolean) = controller?.setAtNewest(atNewest) ?: Unit
        override fun setLooking(looking: Boolean) = controller?.setLooking(looking) ?: Unit
        override fun search(groupKey: String, words: String) = controller?.search(groupKey, words) ?: Unit
        override fun openItem(key: String) = controller?.openItem(key) ?: Unit
        override fun openProblem(programId: String, itemKey: String) = controller?.openProblem(programId, itemKey) ?: Unit
        override fun openWork(runId: String, agentId: String, itemKey: String) = controller?.openWork(runId, agentId, itemKey) ?: Unit
        override fun back() = controller?.back() ?: Unit
        override fun finish(row: BotLeftOpenRow) = controller?.finish(row.key, row.revision) ?: Unit
        override fun finishRecommended(row: BotLeftOpenRow) = controller?.finishRecommended(row.key, row.revision) ?: Unit
        override fun drop(row: BotLeftOpenRow) = controller?.drop(row.key, row.revision) ?: Unit
        override fun restore(row: BotLeftOpenRow) = controller?.restore(row.key, row.revision) ?: Unit
        override fun finishAll(groupKey: String) = controller?.finishAll(groupKey) ?: Unit
        override fun dropAll(groupKey: String) = controller?.dropAll(groupKey) ?: Unit
        override fun retryReview() = controller?.retryReview() ?: Unit
        override fun loadOlderOfReview() = controller?.loadOlderOfReview() ?: Unit
        override fun loadNewerOfReview() = controller?.loadNewerOfReview() ?: Unit
        override fun setAtNewestOfReview(atNewest: Boolean) = controller?.setAtNewestOfReview(atNewest) ?: Unit
        override fun searchReview(kind: String, words: String) = controller?.searchReview(kind, words) ?: Unit
        override fun setPractice(version: Long, practice: String) = controller?.setPractice(version, practice) ?: Unit
        override fun setAlways(version: Long, always: Boolean) = controller?.setAlways(version, always) ?: Unit
        override fun setClosePull(version: Long, closePull: Boolean) = controller?.setClosePull(version, closePull) ?: Unit
        override fun setAnswer(answer: String) = controller?.setAnswer(answer) ?: Unit
        override fun choose(part: Int, option: Int, chosen: Boolean) = controller?.choose(part.toLong(), option.toLong(), chosen) ?: Unit
        override fun setOther(part: Int, chosen: Boolean, text: String) = controller?.setOther(part.toLong(), chosen, text) ?: Unit
        override fun reviewAnswer(version: Long) = controller?.reviewAnswer(version) ?: Unit
        override fun confirm(version: Long) = controller?.confirm(version) ?: Unit
    }
}

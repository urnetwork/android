package com.bringyour.network.ui.leaderboard

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.ConflatedSnapshot
import com.bringyour.network.DeviceManager
import com.bringyour.network.R
import com.bringyour.network.openLiveReadings
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.PointsLeaderboardRow
import com.bringyour.sdk.PointsLeaderboardViewController
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.Sub
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * One ranked network as the list renders it: a value copy of the sdk row
 * (the sdk re-emits fresh proxies on every event), with the preformatted
 * texts the sdk fills in. `displayName` is empty when the row is anonymous;
 * the screen then shows its localized "Anonymous". `emojiTag` shows either way.
 */
data class PointsLeaderboardRowUi(
    /** 1-based position in the total order (no ties); the list's key */
    val position: Long,
    val networkId: String,
    val displayName: String,
    val anonymous: Boolean,
    val emojiTag: String,
    val totalPointsText: String,
    val blocksWithPointsText: String,
    val streakText: String,
    val longestStreakText: String,
    val rankPointsText: String,
    val rankBlocksText: String,
    val rankStreakText: String,
)

/** A value copy of the sdk's scroll label parts for one rank. */
data class PointsScrollLabel(
    val rank: Long,
    val total: Long,
    val tier: Long,
    val tierPercent: Long,
)

/** The caller's own row (always its own name) and its opt-in flag. */
data class PointsLeaderboardMeUi(
    val row: PointsLeaderboardRowUi?,
    val isPublic: Boolean,
)

/** One reading of the controller, plain values: a page's rows are 12 calls over JNI each. */
private class PointsLeaderboardReading(
    // the sorts asked for when the reading began (sortAsks)
    val sortAsks: Long,
    val rows: List<PointsLeaderboardRowUi>,
    val sort: String,
    val isLoading: Boolean,
    val isEndReached: Boolean,
    val errorMessage: String,
    val totalRanked: Long,
    val firstLoadedPosition: Long,
    val lastLoadedPosition: Long,
    val hasMoreBefore: Boolean,
    val hasMoreAfter: Boolean,
    val latestEpoch: Long,
    val me: PointsLeaderboardMeUi?,
    val isSettingPublic: Boolean,
    val isSavingEmojiTag: Boolean,
)

/**
 * The Points tab of the leaderboard. Every row, rank and page comes from the
 * sdk's PointsLeaderboardViewController (android/POINTSLEADERBOARD.md); this
 * only mirrors its state into Compose and forwards the sort, load-more and
 * refresh intents. Opting in and the emoji tag are the controller's too
 * (SetPublic, SetEmojiTag; owner 2026-12-08: "Fix now, through the SDK"): it
 * holds a change from the tap until a page asked after it lands, refreshes
 * the rows, and puts the server's value back on a failure. The opt-in is the
 * one "show my network name" switch of every tab, the Protocol card's too.
 */
@HiltViewModel
class PointsLeaderboardViewModel @Inject constructor(
    private val deviceManager: DeviceManager,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _rows = MutableStateFlow<List<PointsLeaderboardRowUi>>(emptyList())

    /**
     * The network's own name from the jwt: what the header shows until `me`
     * lands, and what the own row shows when it is anonymous to everyone else
     * (the caller always sees their own name).
     */
    val ownNetworkName: StateFlow<String> = deviceManager.jwtFlow
        .map { it?.networkName ?: "" }
        .stateIn(viewModelScope, SharingStarted.Eagerly, deviceManager.jwtFlow.value?.networkName ?: "")
    val rows: StateFlow<List<PointsLeaderboardRowUi>> = _rows.asStateFlow()

    var sort by mutableStateOf(Sdk.PointsLeaderboardSortPoints)
        private set

    var isLoading by mutableStateOf(false)
        private set

    var isEndReached by mutableStateOf(false)
        private set

    /** the first page has landed (rows, an empty end, or an error) */
    var hasLoaded by mutableStateOf(false)
        private set

    /** the list's line for the controller's last request error, never its text; empty when the last page landed */
    var errorMessage by mutableStateOf("")
        private set

    var totalRanked by mutableLongStateOf(0L)
        private set

    /** position of the first loaded row (1 at the top of the order; 0 when empty) */
    var firstLoadedPosition by mutableLongStateOf(0L)
        private set

    /** position of the last loaded row (0 when empty) */
    var lastLoadedPosition by mutableLongStateOf(0L)
        private set

    /** rows exist before the loaded window (after a seek) */
    var hasMoreBefore by mutableStateOf(false)
        private set

    /** rows exist after the loaded window */
    var hasMoreAfter by mutableStateOf(false)
        private set

    var latestEpoch by mutableLongStateOf(0L)
        private set

    var me by mutableStateOf<PointsLeaderboardMeUi?>(null)
        private set

    /** the network's opt-in: the controller's `me`, a change on its way included */
    var isPointsPublic by mutableStateOf(false)
        private set

    /** the network's emoji tag: the controller's `me`, a save on its way included */
    var emojiTag by mutableStateOf("")
        private set

    /** the controller's change of the opt-in is on its way: the switch waits */
    var isSettingPublic by mutableStateOf(false)
        private set

    /** the controller's save of the emoji tag is on its way */
    var isSavingEmojiTag by mutableStateOf(false)
        private set

    /** a one-shot error from the opt-in toggle or the emoji save, for a snackbar */
    var actionError by mutableStateOf<String?>(null)
        private set

    val clearActionError: () -> Unit = {
        actionError = null
    }

    // the controller must be closed on the device that opened it, so the
    // owner is tracked across device changes (same discipline as the
    // provider locations view model)
    private var vc: PointsLeaderboardViewController? = null
    private var vcDevice: DeviceLocal? = null
    private var sub: Sub? = null
    private var removeDeviceChangeListener: (() -> Unit)? = null

    // the open controller's readings, off the main thread (factury crash/android A12)
    private var readings: ConflatedSnapshot<PointsLeaderboardReading>? = null

    // moves with each sort asked for: a reading begun before one has the
    // sort, and the rows, it replaced
    @Volatile
    private var sortAsks = 0L

    init {
        removeDeviceChangeListener = deviceManager.addDeviceChangeListener { device ->
            attach(device)
        }
        attach(deviceManager.device)
    }

    private fun attach(device: DeviceLocal?) {
        readings?.close()
        readings = null
        sub?.close()
        sub = null
        detachViewController()
        vcDevice = device
        val openVc = device?.openPointsLeaderboardViewController()
        vc = openVc
        if (openVc == null) {
            return
        }
        readings = openLiveReadings(
            scope = viewModelScope,
            readContext = Dispatchers.Default,
            read = { readState(openVc) },
            publish = { showState(it) },
            subscribe = { request -> sub = openVc.addPointsLeaderboardListener { request() } },
            start = { openVc.start() },
        )
    }

    private fun detachViewController() {
        val openVc = vc ?: return
        vc = null
        vcDevice?.closePointsLeaderboardViewController(openVc)
        vcDevice = null
    }

    private fun toUi(row: PointsLeaderboardRow): PointsLeaderboardRowUi {
        return PointsLeaderboardRowUi(
            position = row.position,
            networkId = row.networkId?.toString() ?: "",
            displayName = row.displayName ?: "",
            anonymous = row.anonymous,
            emojiTag = row.emojiTag ?: "",
            totalPointsText = row.totalPointsText ?: "",
            blocksWithPointsText = row.blocksWithPointsText ?: "",
            streakText = row.streakText ?: "",
            longestStreakText = row.longestStreakText ?: "",
            rankPointsText = row.rankPointsText ?: "",
            rankBlocksText = row.rankBlocksText ?: "",
            rankStreakText = row.rankStreakText ?: "",
        )
    }

    /** Reads the controller, off the main thread. */
    private fun readState(openVc: PointsLeaderboardViewController): PointsLeaderboardReading {
        val sortAsks = sortAsks
        val list = openVc.rows
        val next = ArrayList<PointsLeaderboardRowUi>()
        if (list != null) {
            for (i in 0 until list.len()) {
                val row = list.get(i) ?: continue
                next.add(toUi(row))
            }
        }
        return PointsLeaderboardReading(
            sortAsks = sortAsks,
            rows = next,
            sort = openVc.sort ?: Sdk.PointsLeaderboardSortPoints,
            isLoading = openVc.isLoading,
            isEndReached = openVc.isEndReached,
            errorMessage = pointsLeaderboardLoadErrorText(openVc.errorMessage ?: "", context.getString(R.string.load_failed)),
            totalRanked = openVc.totalRanked,
            firstLoadedPosition = openVc.firstLoadedPosition(),
            lastLoadedPosition = openVc.lastLoadedPosition(),
            hasMoreBefore = openVc.hasMoreBefore(),
            hasMoreAfter = openVc.hasMoreAfter(),
            latestEpoch = openVc.latestEpoch,
            me = openVc.me?.let { PointsLeaderboardMeUi(it.row?.let(::toUi), it.pointsLeaderboardPublic) },
            // the switch and the tag are the controller's, a change on its way included
            isSettingPublic = openVc.isSettingPublic,
            isSavingEmojiTag = openVc.isSavingEmojiTag,
        )
    }

    /**
     * Mirrors a reading into Compose state. Rows are compared by value and
     * only assigned when something changed, so a no-op event does not
     * re-render the whole list.
     */
    private fun showState(reading: PointsLeaderboardReading) {
        if (reading.sortAsks != sortAsks) {
            // begun before the sort the chip shows: selectSort asked for one more
            return
        }
        if (_rows.value != reading.rows) {
            _rows.value = reading.rows
        }
        sort = reading.sort
        isLoading = reading.isLoading
        isEndReached = reading.isEndReached
        errorMessage = reading.errorMessage
        totalRanked = reading.totalRanked
        firstLoadedPosition = reading.firstLoadedPosition
        lastLoadedPosition = reading.lastLoadedPosition
        hasMoreBefore = reading.hasMoreBefore
        hasMoreAfter = reading.hasMoreAfter
        latestEpoch = reading.latestEpoch
        me = reading.me
        isPointsPublic = reading.me?.isPublic ?: false
        emojiTag = reading.me?.row?.emojiTag ?: ""
        isSettingPublic = reading.isSettingPublic
        isSavingEmojiTag = reading.isSavingEmojiTag
        if (!isLoading && (reading.rows.isNotEmpty() || isEndReached || errorMessage.isNotEmpty())) {
            hasLoaded = true
        }
    }

    /** Switches the sort; the controller clears its rows and reloads. */
    fun selectSort(sort: String) {
        if (sort == this.sort || !Sdk.isPointsLeaderboardSort(sort)) {
            return
        }
        // reflect the chip immediately; the controller confirms on its event
        this.sort = sort
        vc?.setSort(sort)
        sortAsks += 1
        readings?.request()
    }

    fun loadMore() {
        vc?.loadMore()
    }

    /** Pages backward from the first loaded row (after a seek). */
    fun loadMoreBefore() {
        vc?.loadMoreBefore()
    }

    /** Jumps the loaded window so it starts at `rank` (1..totalRanked). */
    fun seekToRank(rank: Long) {
        vc?.seekToRank(rank)
    }

    /** Reloads the first page when the window no longer starts at the top. */
    fun reloadFromTop() {
        vc?.reloadFromTop()
    }

    /**
     * The label the position indicator shows for a rank: the rank plus its
     * tier (Sdk.PointsLeaderboardTierTop1..Top50, Rest, Unknown) and the
     * tier's percent, from the sdk so every app agrees.
     */
    fun scrollLabel(rank: Long): PointsScrollLabel {
        val parts = vc?.getScrollLabel(rank)
        if (parts != null) {
            return PointsScrollLabel(parts.rank, parts.total, parts.tier, parts.tierPercent)
        }
        val pure = Sdk.pointsLeaderboardScrollLabel(rank, totalRanked)
        return PointsScrollLabel(pure.rank, pure.total, pure.tier, pure.tierPercent)
    }

    fun refresh() {
        vc?.refresh()
    }

    /** Retries after an error: the controller re-requests the same page. */
    fun retry() {
        if (_rows.value.isEmpty()) {
            refresh()
        } else {
            loadMore()
        }
    }

    /**
     * Opts the network in or out through the controller: the one "show my
     * network name" switch of every tab. `onDone` gets null once the change
     * landed, or the line for its failure in the app's words
     * (pointsLeaderboardChangeFailureText), on the main thread, after the
     * controller's state changed (the switch reads it from `me`). False, with
     * no callback, while a change is on its way or with no controller.
     */
    fun setPointsPublic(public: Boolean, onDone: (String?) -> Unit): Boolean {
        val openVc = vc ?: return false
        return openVc.setPublic(public) { result, error ->
            // never throw inside a gomobile callback: the exception cannot
            // cross JNI and ART aborts the process
            // never the call's own text (owner decision 5)
            val message = when {
                error != null || result?.error != null ->
                    pointsLeaderboardChangeFailureText(error, result?.error?.message, changeFailedText(), { res -> context.getString(res) })
                result == null -> changeFailedText()
                else -> null
            }
            viewModelScope.launch { onDone(message) }
        }
    }

    fun togglePointsPublic() {
        if (vc == null) {
            actionError = changeFailedText()
            return
        }
        setPointsPublic(!isPointsPublic) { error ->
            if (error != null) {
                actionError = error
            }
        }
    }

    /**
     * Stores the tag (already normalized by `Sdk.validateEmojiTag`), or an
     * empty string to clear it, through the controller. `onDone` gets the
     * line for a failure in the app's words (pointsLeaderboardChangeFailureText),
     * null once stored. Nothing happens while a save is on its way.
     */
    fun saveEmojiTag(tag: String, onDone: (String?) -> Unit) {
        val openVc = vc
        if (openVc == null) {
            onDone(changeFailedText())
            return
        }
        openVc.setEmojiTag(tag) { result, error ->
            // never the call's own text (owner decision 5)
            val message = when {
                error != null || result?.error != null ->
                    pointsLeaderboardChangeFailureText(error, result?.error?.message, changeFailedText(), { res -> context.getString(res) })
                result == null -> changeFailedText()
                else -> null
            }
            viewModelScope.launch { onDone(message) }
        }
    }

    // the screen's own line for a change that didn't land
    private fun changeFailedText(): String = context.getString(R.string.something_went_wrong)

    override fun onCleared() {
        super.onCleared()
        readings?.close()
        readings = null
        sub?.close()
        sub = null
        detachViewController()
        removeDeviceChangeListener?.invoke()
        removeDeviceChangeListener = null
    }
}

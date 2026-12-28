package com.bringyour.network.ui.account.storage

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarTakeoutSnapshot
import com.bringyour.sdk.SidecarTakeoutViewController

/**
 * A whole copy of what the person has, readable without the app (owner
 * decision 1497; sdk, OpenTakeoutViewController). It is plain, unlike the
 * sealed export, so only a person's own tap starts it, after the phone's own
 * unlock.
 */
@Immutable
internal data class TakeoutUi(
    val read: PageRead,
    // an Sdk.SidecarTakeoutState*, "" not known yet
    val stateId: String = "",
    // the plan has ended: all of it can still be read and taken out
    val readOnly: Boolean = false,
    // in the copy's order
    val parts: List<TakeoutPart> = emptyList(),
    // the whole, and whether that is an estimate
    val byteCount: Long = 0,
    val about: Boolean = false,
    val needByteCount: Long = 0,
    // -1 for not known
    val freeByteCount: Long = -1,
    val hasRoom: Boolean = true,
    // the picked folder is looked at
    val readingPlace: Boolean = false,
    // the folder, as the app gave it, and as a person reads it
    val place: String = "",
    val placeName: String = "",
    val canLogins: Boolean = false,
    val logins: Boolean = false,
    // what isn't in the copy
    val left: List<TakeoutLeft> = emptyList(),
    // what belongs in it and can't be read: a copy made now goes without it, or the one that ended does. The first ones,
    // and how many there are of all. A copy is whole only where that is 0
    val missing: List<TakeoutMissing> = emptyList(),
    val missingCount: Long = 0,
    val asksDeviceUnlock: Boolean = false,
    // what the person types where there is no unlock to ask for, "" for nothing
    val asksWord: String = "",
    // more than 0 where the copy is ZIP files of up to that
    val partByteCount: Long = 0,
    val canBegin: Boolean = false,
    // it begins by itself in the folder that was picked, once that is looked at and what there is is counted
    val willBegin: Boolean = false,
    val canGoOn: Boolean = false,
    val canCancel: Boolean = false,
    // begin, go_on or cancel while it is sent
    val actId: String = "",
    val runningPartId: String = "",
    val doneByteCount: Long = 0,
    val totalByteCount: Long = 0,
    val done: TakeoutDone? = null,
    // an Sdk.SidecarTakeoutError*
    val errorId: String = "",
)

@Immutable
internal data class TakeoutPart(val id: String, val count: Long = 0, val byteCount: Long = 0, val about: Boolean = false, val unread: Boolean = false)

/** A part that isn't whole, or a folder or a repository in one: [name] "" for the part itself. Each number is 0 where it isn't known. */
@Immutable
internal data class TakeoutMissing(val partId: String, val name: String = "", val count: Long = 0, val byteCount: Long = 0)

@Immutable
internal data class TakeoutLeft(val id: String, val count: Long = 0)

@Immutable
internal data class TakeoutDone(val placeName: String = "", val byteCount: Long = 0, val unreadCount: Long = 0, val atMillis: Long = 0)

/** What the page asks for: each only ever a person's own tap. */
internal interface TakeoutActions {
    fun refresh() = Unit

    /** Counts what there is once more, after it couldn't. */
    fun measure() = Unit
    fun setLogins(include: Boolean) = Unit

    /** The person pressed the button for a new copy, with the word where one is asked for: the folder's picker comes next. */
    fun pick(word: String) = Unit

    /** The same for a copy that stopped, whose folder must be shown again. */
    fun pickAgain(word: String) = Unit

    /** Goes on in the folder that the copy is in. */
    fun goOn(word: String) = Unit
    fun startOver() = Unit
    fun cancel() = Unit
    fun closeDone() = Unit

    /** The answer of the phone's own prompt to the question of that number. */
    fun unlocked(number: Long, unlocked: Boolean) = Unit
}

internal fun takeoutController(controller: SidecarTakeoutViewController) = object : KitController<SidecarTakeoutSnapshot, TakeoutUi> {
    override val viewController = controller
    override fun listen(changed: () -> Unit) = controller.addListener { changed() }
    override fun snapshotSince(version: Long): SidecarTakeoutSnapshot? = controller.snapshot.takeIf { it.version != version }
    override fun version(snapshot: SidecarTakeoutSnapshot) = snapshot.version
    override fun close() = controller.close()

    override fun read(snapshot: SidecarTakeoutSnapshot, previous: TakeoutUi?): TakeoutUi {
        val parts = snapshot.parts
        val left = snapshot.left
        val missing = snapshot.missing
        return TakeoutUi(
            read = snapshot.read.toPage(),
            stateId = snapshot.stateId,
            readOnly = snapshot.readOnly,
            parts = sdkValues(parts.len(), parts::get) { TakeoutPart(it.partId, it.count, it.byteCount, it.about, it.unread) },
            byteCount = snapshot.byteCount,
            about = snapshot.about,
            needByteCount = snapshot.needByteCount,
            freeByteCount = snapshot.freeByteCount,
            hasRoom = snapshot.hasRoom,
            readingPlace = snapshot.readingPlace,
            place = snapshot.place,
            placeName = snapshot.placeName,
            canLogins = snapshot.canLogins,
            logins = snapshot.logins,
            left = sdkValues(left.len(), left::get) { TakeoutLeft(it.leftId, it.count) },
            missing = sdkValues(missing.len(), missing::get) { TakeoutMissing(it.partId, it.name, it.count, it.byteCount) },
            missingCount = snapshot.missingCount,
            asksDeviceUnlock = snapshot.asksDeviceUnlock,
            asksWord = snapshot.asksWord,
            partByteCount = snapshot.partByteCount,
            canBegin = snapshot.canBegin,
            willBegin = snapshot.willBegin,
            canGoOn = snapshot.canGoOn,
            canCancel = snapshot.canCancel,
            actId = snapshot.actId,
            runningPartId = snapshot.runningPartId,
            doneByteCount = snapshot.doneByteCount,
            totalByteCount = snapshot.totalByteCount,
            done = snapshot.done?.let { TakeoutDone(it.placeName, it.byteCount, it.unreadCount, it.atMillis) },
            errorId = snapshot.errorId,
        )
    }
}

package com.bringyour.network.ui.account.storage

import com.bringyour.network.sidecar.SidecarAnswer

/*
 * Account › Storage's seam (DESIGN-UI ST1 to ST18; DESIGN §18.5's Storage(),
 * owner decision 816; D-SDK-33, D-SDK-34, D-SDK-40): the storage as the sdk's
 * Storage().State() reports it, in the app's own types, so the state machine
 * and its tests load nothing of the sdk (ANDROID-UI.md 1.4). The screens draw
 * what it reports and nothing more: no count, size or name here is ever made
 * up, and a part the sdk could not read is drawn as unread, never as empty.
 * [SdkStorageController] is the controller over the sdk's Storage()
 * (storage-sdk, landed 2026-12-16); [ComingStorageController] answers where
 * an app has none.
 */

/** Where a network's content lives (§5.4's SidecarStorageState.Mode). */
internal enum class StorageMode(val id: String) {
    // Pro and Team: the hosted store
    HOSTED("hosted"),

    // a store indexer holds the network's one store
    NETWORK("network"),

    // Community with no store indexer: this device holds its own
    ISLAND("island"),
    ;

    companion object {
        /** The mode the sdk named, null for one this app does not know. */
        fun of(id: String): StorageMode? = entries.firstOrNull { it.id == id }
    }
}

/** A hosted store's grace after a downgrade or a lapse (§20.7; ST14). */
internal enum class StorageGraceKind(val id: String) {
    // a chosen downgrade: 30 days
    CHOSEN("chosen"),

    // a payment that did not go through: 90 days, mail still arriving
    LAPSE("lapse"),
    ;

    companion object {
        fun of(id: String): StorageGraceKind? = entries.firstOrNull { it.id == id }
    }
}

/**
 * The status (§18.5's Storage().Status, §5.4's SidecarStorageState), as the
 * sdk's SidecarStorageStatus carries it. Times are unix milliseconds, 0 for
 * none; byte counts are 0 where the holder reported none.
 */
internal data class StorageStatus(
    // null: a mode this app does not know, which draws nothing of the status
    val mode: StorageMode?,
    // network: the store indexer's device name; island: this device's; hosted: ""
    val holder: String = "",
    val holderId: String = "",
    val holderThis: Boolean = false,
    // the holder is the network's indexer enclave
    val holderEnclave: Boolean = false,
    // an enclave holder's provider, else ""
    val holderProvider: String = "",
    // a provider enclave's grace end, when its disk is deleted (ST17)
    val holderEndMillis: Long = 0,
    // gcp or aws: a VM in the person's own cloud (CL1), else ""
    val holderCloud: String = "",
    // that GCP project or AWS account
    val holderAccount: String = "",
    val graceKind: StorageGraceKind? = null,
    val graceEndMillis: Long = 0,
    val graceWarningMillis: Long = 0,
    // a browser holds this island and may clear it
    val clearable: Boolean = false,
    // a phone's island rides its OS backup
    val backup: Boolean = false,
    // the member's recovery binding stands, so a restored island opens
    val backupRecovery: Boolean = false,
    val storeByteCount: Long = 0,
    // the holder's cap: 0 none
    val capByteCount: Long = 0,
    val diskByteCount: Long = 0,
    val diskFreeByteCount: Long = 0,
    // the holder is at its cap and refuses what adds payload (ST2)
    val full: Boolean = false,
    // the format the held store takes, and what it deletes under it (ST4)
    val format: StorageFormat = StorageFormat(),
    // this device's cache of a store another device holds
    val cacheByteCount: Long = 0,
    // 0: unbounded
    val cacheCapByteCount: Long = 0,
    // changes in the write queue, not yet at the holder: the quiet sync status
    val queuedCount: Int = 0,
    val holderReachable: Boolean = false,
    // nobody asked the holder since the app started, so it is not known to be offline
    val holderUnasked: Boolean = false,
    // content outside the current store: the migration bar's bytes; 0 no bar
    val migrationByteCount: Long = 0,
    // the migrations listed
    val migrationCount: Int = 0,
    // the newest migration's state, "" for none
    val migration: String = "",
    // island: the devices paired with it for reach alone
    val pairedCount: Int = 0,
    // a pairing waits for its number to be compared on both devices
    val pairingPending: Boolean = false,
)

/**
 * The storage format of the store this device holds (ST4; `ur storage
 * format2`): off until the person turns it on, and each deletion a choice of
 * its own, off too, since what it deletes is gone for good.
 */
internal data class StorageFormat(
    val on: Boolean = false,
    // deletes what a file with versioning off held before
    val purge: Boolean = false,
    // deletes a removed history once its wait ends
    val drop: Boolean = false,
)

/** A migration's state (§5.4's, as SidecarMigration.State names it). */
internal enum class StorageMigrationState(val id: String) {
    PENDING("pending"),
    CLASH("clash"),
    RUNNING("running"),
    PAUSED("paused"),
    DONE("done"),
    FAILED("failed"),
    ;

    companion object {
        fun of(id: String): StorageMigrationState? = entries.firstOrNull { it.id == id }
    }
}

/** One repo of a migration: the wizard's inventory row (ST7). */
internal data class StorageMigrationRepo(
    val repoId: String,
    val name: String,
    val kind: String,
    val byteCount: Long,
    // its source is freed, or a skip left it where it is
    val finished: Boolean,
    // a skip left it in the source (ST8's Skip; the bar's quieter words)
    val skipped: Boolean,
)

/** One migration of the network's store (§18.5's SidecarMigration): the bar's and the wizard's row. */
internal data class StorageMigration(
    val migrationId: String,
    // designated, upgrade, downgrade, lapse, store_moved, store_removed, holder_stopped, holder_lost or import
    val reason: String,
    // island, network, hosted or export
    val source: String,
    // the source holder's device name; "" when hosted
    val sourceName: String,
    // hosted, network or island; "" while its destination is still a choice
    val destination: String,
    val destinationName: String,
    // null: a state this app does not know, which the bar does not draw
    val state: StorageMigrationState?,
    // this device may answer its clashes and start it
    val driver: Boolean,
    // another device's daemon drives it (ST12)
    val heldElsewhere: Boolean,
    val repos: List<StorageMigrationRepo>,
    // what moves, and what the destination has verified
    val byteCount: Long,
    val movedByteCount: Long,
    // the clashes still waiting for an answer
    val openClashCount: Int,
    val code: String,
    val message: String,
)

/** One pairing of this island with another device (ST18; D-SDK-40). */
internal data class StoragePairing(
    val pairingId: String,
    val peerId: String,
    val peer: String,
    // offered, incoming, confirming, paired, ended or retired
    val state: String,
    // confirming: the pairing number both devices show, else ""
    val number: String,
    val sinceMillis: Long,
    val confirmed: Boolean = false,
    val peerConfirmed: Boolean = false,
    val receiver: Boolean = false,
    val unpairedByPeer: Boolean = false,
    val handOffPending: Boolean = false,
    val unpairNeedsConfirmation: Boolean = false,
)

/** A live device from the current island listener list. */
internal data class StoragePairCandidate(val peerId: String, val name: String)

/** An export this device runs (ST5), as State carries it. Never its folder: a path is the person's (I-13). */
internal data class StorageExport(
    // running, done or failed
    val state: String,
    val byteCount: Long,
    val writtenByteCount: Long,
    val keptByteCount: Long,
    val code: String,
    val message: String,
)

/** The parts of the state, as its unavailable list names them. */
internal enum class StoragePart(val id: String) {
    STATUS("status"),
    MIGRATIONS("migrations"),
    PAIRINGS("pairings"),
    BACKUP("backup"),
    ;

    companion object {
        fun of(id: String): StoragePart? = entries.firstOrNull { it.id == id }
    }
}

/** A part the sdk could not read: its code and its words for a person, "" where it gave none. */
internal data class StorageUnavailable(val part: StoragePart, val code: String, val message: String)

/**
 * Storage().State(): everything at once, as last read. A part named in
 * [unavailable] keeps its last answer, or none, and is drawn as unread.
 */
internal data class StorageState(
    // null: the status has not been read yet
    val status: StorageStatus?,
    val migrations: List<StorageMigration> = emptyList(),
    val pairingOpen: Boolean = false,
    val pairingOpenUntilMillis: Long = 0,
    val pairings: List<StoragePairing> = emptyList(),
    val candidates: List<StoragePairCandidate> = emptyList(),
    val export: StorageExport? = null,
    // a phone's backup seam applied the switch the status names
    val backupApplied: Boolean = false,
    val unavailable: List<StorageUnavailable> = emptyList(),
) {
    fun unavailable(part: StoragePart): StorageUnavailable? = unavailable.firstOrNull { it.part == part }
}

/** The storage, or none yet. */
internal sealed interface StorageRead {
    // the sdk offers no Storage() on this app yet (AN-16)
    data object Coming : StorageRead

    // the sdk's State() did not decode: drawn as unread, never as an empty storage
    data object Unreadable : StorageRead

    data class Ready(val state: StorageState) : StorageRead
}

/** An act's answer: done, or refused with its code and its words for a person, shown as the sdk wrote them. */
internal sealed interface StorageAnswer {
    data object Done : StorageAnswer

    data class Refused(val code: String, val message: String) : StorageAnswer
}

/** Told once a read of the storage differs from the one before (Storage().AddListener). */
internal interface StorageListener {
    fun onStorageChanged()
}

/**
 * Storage() for ST1 to ST4. [read] answers at once with the state as last
 * read; [refresh] reads every part again in the background and the listener
 * hears a change. Each act answers once, on any thread. Every act is the
 * person's own, on this device (a Confirm act, D-CORE-13): none is offered to
 * an agent, a tool or MCP.
 */
internal interface StorageController {
    fun read(answer: (StorageRead) -> Unit)

    fun refresh()

    /** This device's cap on the store it holds: 0 none (ST4; `ur storage cap`). */
    fun setCap(byteCount: Long, answer: (StorageAnswer) -> Unit)

    /** This device's cache cap where another device holds the store: 0 none, -1 the host class's default (ST4). */
    fun setCacheCap(byteCount: Long, answer: (StorageAnswer) -> Unit)

    /** A phone's switch for its island in the OS backup (ST3; Q-UI-72, QD-1563). */
    fun setBackup(enabled: Boolean, answer: (StorageAnswer) -> Unit)

    /** The format of the store this device holds: the whole choice, a deletion left out turned off (ST4). */
    fun setFormat(format: StorageFormat, answer: (StorageAnswer) -> Unit) =
        answer(StorageAnswer.Refused(STORAGE_UNAVAILABLE, ""))

    /** A person's explicit pairing action on this resumed device. */
    fun pair(action: StoragePairAction, current: () -> Boolean, answer: (StorageAnswer) -> Unit) =
        answer(StorageAnswer.Refused(STORAGE_UNAVAILABLE, ""))

    /**
     * This device's join of another store of its network, as it stands; [refresh] looks for the stores again. Null where
     * it could not be read.
     */
    fun join(refresh: Boolean, answer: (StorageJoin?) -> Unit) = answer(null)

    /** The person's word on the store [shown], whose number they compared: joined on a match, declined otherwise. */
    fun judgeJoin(shown: StorageJoinCandidate, matches: Boolean, answer: (StorageAnswer) -> Unit) =
        answer(StorageAnswer.Refused(STORAGE_UNAVAILABLE, ""))

    fun setListener(listener: StorageListener?)

    fun close()
}

/**
 * Storage while the sdk offers no Storage() (AN-16): the read is Coming, so
 * the screen draws its coming state and offers no act, and an act that still
 * arrived is refused here without reaching the sdk.
 */
internal class ComingStorageController : StorageController {
    override fun read(answer: (StorageRead) -> Unit) = answer(StorageRead.Coming)

    override fun refresh() = Unit

    override fun setCap(byteCount: Long, answer: (StorageAnswer) -> Unit) =
        answer(StorageAnswer.Refused(STORAGE_NOT_BUILT, ""))

    override fun setCacheCap(byteCount: Long, answer: (StorageAnswer) -> Unit) =
        answer(StorageAnswer.Refused(STORAGE_NOT_BUILT, ""))

    override fun setBackup(enabled: Boolean, answer: (StorageAnswer) -> Unit) =
        answer(StorageAnswer.Refused(STORAGE_NOT_BUILT, ""))

    override fun setFormat(format: StorageFormat, answer: (StorageAnswer) -> Unit) =
        answer(StorageAnswer.Refused(STORAGE_NOT_BUILT, ""))

    override fun setListener(listener: StorageListener?) = Unit

    override fun close() = Unit
}

// the refusal's code where the sdk offers no Storage() (AN-16)
internal const val STORAGE_NOT_BUILT = "not_built"

// the refusal's code where the Sidecar holds no Storage() now: closed, or evs not running yet
internal const val STORAGE_UNAVAILABLE = "UNAVAILABLE"

/**
 * An act's answer, from the sdk's SidecarResult as [SidecarAnswers] reads it.
 * Storage()'s acts are the person's own Confirm acts (D-CORE-13), which answer
 * done or refused; an approval or cosigns answer is no outcome they have, so
 * it is drawn as a refusal, never as done.
 */
internal fun storageAnswerOf(answer: SidecarAnswer): StorageAnswer = when (answer) {
    is SidecarAnswer.Done -> StorageAnswer.Done
    is SidecarAnswer.Refused -> StorageAnswer.Refused(answer.code, answer.message)
    is SidecarAnswer.ApprovalPending, is SidecarAnswer.CosignsPending -> StorageAnswer.Refused(STORAGE_UNAVAILABLE, "")
}

// SetCacheCap's count for the host class's default: 2 GiB on phones (ST4)
internal const val STORAGE_CACHE_CAP_DEFAULT = -1L

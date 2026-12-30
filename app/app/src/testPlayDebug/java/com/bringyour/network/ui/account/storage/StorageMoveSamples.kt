package com.bringyour.network.ui.account.storage

import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.sdk.Sdk

/** The storage's pages as the sdk writes them (sidecar_storage_move_words.go), for the tests of what is drawn and for its pictures. */
internal object StorageMoveSamples {
    // at noon UTC, in an earlier year, so that a time is drawn as its whole date
    const val AT = 1_735_819_200_000L
    const val GB = 1_000_000_000L

    private const val TITLE = Sdk.SidecarStorageLineToneTitle
    private const val CAUTION = Sdk.SidecarStorageLineToneCaution
    private const val QUIET = Sdk.SidecarStorageLineToneQuiet
    private const val GOOD = Sdk.SidecarStorageLineToneGood
    private const val WAITING = Sdk.SidecarStorageLineToneWaiting
    private const val CARD = Sdk.SidecarStorageLineToneCard
    private const val PROGRESS = Sdk.SidecarStorageLineToneProgress

    private val phone = MovePlace("p", Sdk.SidecarStorageStoreIsland, thisDevice = true, phone = true)
    private val hosted = MovePlace(Sdk.SidecarStorageMoveToHosted, Sdk.SidecarStorageStoreHosted)

    val leave = StorageButton(Sdk.SidecarStorageActionLeave, "not_now")
    private val pause = StorageButton(Sdk.SidecarStorageActionPause, "storage_move_pause")
    private val support = StorageButton(Sdk.SidecarStorageActionOpenSupport, "storage_move_support")
    val cancel = StorageButton(
        Sdk.SidecarStorageActionCancel, "storage_move_cancel",
        confirmLines = listOf(StorageLine("storage_move_cancel_title", TITLE), StorageLine("storage_move_cancel_body")),
    )

    private fun start(wordId: String, enabled: Boolean = true) =
        StorageButton(Sdk.SidecarStorageActionStart, wordId, primary = true, enabled = enabled, asksPresence = true)

    // to URnetwork for a Team, or for Pro
    val toUs = Move(
        "m", Sdk.SidecarStorageMoveStepOffer, phone, hosted, planVersion = 7, directionId = Sdk.SidecarStorageMoveDirectionUp,
        lines = listOf(
            StorageLine("storage_move_offer_title", TITLE),
            StorageLine("storage_move_offer_here", byteCount = 6 * GB, totalByteCount = 10 * GB),
            StorageLine("storage_move_offer_settings"),
            StorageLine("storage_move_offer_files_time", millis = 720_000),
            StorageLine("storage_move_offer_keep_open"),
            StorageLine("storage_move_offer_included", totalByteCount = 10 * GB),
            StorageLine("storage_move_offer_cost", nanoUsd = 120_000_000),
            StorageLine("storage_move_offer_plan_end"),
            StorageLine("storage_move_offer_follows", name = "Mara’s laptop"),
            StorageLine("storage_move_offer_let_in", CAUTION, name = "Mara’s laptop"),
            StorageLine("storage_move_offer_paired", QUIET, atMillis = AT),
            StorageLine("storage_move_offer_let_in", CAUTION),
            StorageLine("storage_move_offer_second"),
            StorageLine("storage_move_offer_way_back"),
            StorageLine("storage_move_offer_no_charge", buttonWordId = "storage_move_offer_action"),
        ),
        buttons = listOf(start("storage_move_offer_action"), leave),
        byteCount = 6 * GB, remainingMillis = 720_000, keepOpen = true, planId = Sdk.SidecarStorageMovePlanTeam,
    )
    val toUsForPro = toUs.copy(
        planId = Sdk.SidecarStorageMovePlanPro,
        lines = listOf(
            StorageLine("storage_move_offer_title_pro", TITLE),
            StorageLine("storage_move_offer_here_pro", byteCount = 6 * GB, totalByteCount = 10 * GB),
            StorageLine("storage_move_offer_settings"),
            StorageLine("storage_move_offer_files_pro"),
            StorageLine("storage_move_offer_keep_open"),
            StorageLine("storage_move_offer_way_back"),
            StorageLine("storage_move_offer_nothing_yet", buttonWordId = "storage_move_title"),
        ),
        buttons = listOf(start("storage_move_title"), leave),
    )
    val toUsElsewhere = toUsForPro.copy(
        lines = listOf(
            StorageLine("storage_move_offer_title_pro", TITLE),
            StorageLine("storage_move_offer_there_pro", totalByteCount = 10 * GB, name = "Mara’s laptop"),
            StorageLine("storage_move_blocked_device_pro", name = "Mara’s laptop", buttonWordId = "storage_move_to_urnetwork"),
        ),
        buttons = listOf(StorageButton(Sdk.SidecarStorageActionRefresh, "retry")),
    )
    val refused = toUs.copy(
        lines = listOf(StorageLine("storage_move_offer_title", TITLE), StorageLine("storage_move_blocked_refused")),
        buttons = listOf(StorageButton(Sdk.SidecarStorageActionRefresh, "retry"), support), supportId = "refused",
    )
    val account = toUs.copy(
        stepId = Sdk.SidecarStorageMoveStepAccount, lines = listOf(StorageLine("storage_move_account", TITLE), StorageLine("storage_export_open_app", QUIET)),
        buttons = emptyList(),
    )
    val unpaid = toUs.copy(
        stepId = Sdk.SidecarStorageMoveStepUnpaid, lines = listOf(StorageLine("storage_move_unpaid", GOOD)),
        buttons = listOf(StorageButton(Sdk.SidecarStorageActionOpenPayment, "storage_move_unpaid_action", primary = true)),
    )
    val ask = toUs.copy(
        stepId = Sdk.SidecarStorageMoveStepAsk,
        lines = listOf(
            StorageLine("storage_move_ask_title", TITLE),
            StorageLine("storage_move_ask_body", byteCount = 6 * GB),
            StorageLine("storage_move_trash", CARD, names = listOf("draft.md", "todo.txt")),
            StorageLine("storage_move_reconnect", CARD, names = listOf("Hermes", "")),
            StorageLine("storage_move_readers", CARD, names = listOf("Mara’s laptop")),
            StorageLine("storage_move_offer_keep_open"),
        ),
        buttons = listOf(start("storage_move_ask_action"), leave),
    )

    private fun progress(moved: Long = 2 * GB) = StorageLine("storage_move_device_progress", PROGRESS, byteCount = moved, totalByteCount = 6 * GB)
    private val timeLeft = StorageLine("storage_move_time_left", QUIET, millis = 480_000)
    private val openApp = StorageLine("storage_export_open_app", QUIET)
    private val keptUntil = StorageLine("storage_move_kept_until", QUIET)

    val moving = toUs.copy(
        stepId = Sdk.SidecarStorageMoveStepMoving, lines = listOf(StorageLine("storage_move_now", TITLE, name = "notes"), progress(), timeLeft, openApp),
        buttons = listOf(pause),
    )
    val waitsForSessions = moving.copy(
        waitsForId = Sdk.SidecarStorageMoveWaitsForSession,
        lines = listOf(
            StorageLine("storage_move_wait_session_more", WAITING, name = "Fix the build", count = 2), progress(),
            StorageLine("storage_move_closed", QUIET, name = "notes"), openApp,
        ),
        buttons = listOf(StorageButton(Sdk.SidecarStorageActionPauseSession, "storage_move_pause_session", primary = true), pause),
    )
    val waitsForCredit = moving.copy(
        waitsForId = Sdk.SidecarStorageMoveWaitsForCredit, lines = listOf(StorageLine("storage_move_wait_credit", WAITING, nanoUsd = 1_210_000_000), progress()),
        buttons = listOf(StorageButton(Sdk.SidecarStorageActionOpenCredit, "account_compute_balance", primary = true), pause),
    )
    val removedDevice = moving.copy(
        waitsForId = Sdk.SidecarStorageMoveWaitsForRemovedDevice,
        lines = listOf(
            StorageLine("storage_move_removed_title", TITLE, name = "old phone"), StorageLine("storage_move_removed_body", name = "old phone"), progress(),
        ),
        buttons = listOf(
            StorageButton(Sdk.SidecarStorageActionRemoveDevice, "storage_move_removed_remove"),
            StorageButton(Sdk.SidecarStorageActionKeepDevice, "storage_move_removed_keep"), pause,
        ),
    )
    val devices = listOf(
        MoveDevice("this", isThisDevice = true, stateId = Sdk.SidecarStorageMoveDeviceMoving, byteCount = 6 * GB, movedByteCount = 2 * GB),
        MoveDevice("d1", "sam-phone", Sdk.SidecarStorageMoveDeviceMoved, byteCount = 4 * GB, movedByteCount = 4 * GB),
        MoveDevice("d2", "nas", Sdk.SidecarStorageMoveDeviceWaiting, Sdk.SidecarStorageMoveWaitsForDevice),
    )
    val doneUp = moving.copy(
        stepId = Sdk.SidecarStorageMoveStepDone, buttons = emptyList(),
        lines = listOf(
            StorageLine("storage_move_done", GOOD, byteCount = 6 * GB), StorageLine("storage_move_kept", CAUTION, byteCount = 3_000_000),
            StorageLine("storage_move_reconnect", CARD, names = listOf("Hermes")),
        ),
    )

    // the device that moved it is lost
    val lost = moving.copy(
        stepId = Sdk.SidecarStorageMoveStepLost, keepOpen = false, doneByName = "sam-phone",
        lines = listOf(
            StorageLine("storage_device_wait", WAITING, name = "sam-phone"), progress(),
            StorageLine("storage_move_heard", QUIET, atMillis = AT),
        ),
        buttons = listOf(
            StorageButton(
                Sdk.SidecarStorageActionGoOnWithout, "storage_move_lost_go_on", danger = true, stayWordId = "storage_move_lost_wait", asksPresence = true,
                confirmLines = listOf(
                    StorageLine("storage_move_lost_title", TITLE, name = "sam-phone"),
                    StorageLine("storage_move_lost_body", name = "sam-phone", atMillis = AT),
                    StorageLine("storage_move_lost_gone", CAUTION, name = "sam-phone"),
                    StorageLine("storage_move_lost_changes", atMillis = AT),
                ),
            ),
        ),
    )
    val lostLeft = lost.copy(
        left = listOf(MoveLeft("4d5b2c1e-7a90-4a3e-9a55-0d9f1c2b3a40", "photos"), MoveLeft("a1f0c3d2-1b2c-4d3e-8f90-112233445566", keyless = true)),
        buttons = listOf(
            lost.buttons.single().copy(
                confirmLines = listOf(StorageLine("storage_move_left_ask", TITLE), StorageLine("storage_move_left_body", name = "sam-phone")),
            ),
        ),
    )
    val lostTurnOn = lost.copy(turnOn = listOf(MoveTurnOn("nas", heardAtMillis = AT), MoveTurnOn("Mara’s phone", phone = true, heardAtMillis = AT), MoveTurnOn()))

    // home to this phone
    val home = Move(
        "", Sdk.SidecarStorageMoveStepOffer, hosted, phone, planVersion = 7, directionId = Sdk.SidecarStorageMoveDirectionHome,
        lines = listOf(
            StorageLine("storage_home_row", TITLE),
            StorageLine("storage_home_offer_size", byteCount = 6 * GB),
            StorageLine("storage_home_offer_time", millis = 1_200_000),
            StorageLine("storage_move_offer_keep_open"),
            StorageLine("storage_home_offer_one_copy", CAUTION),
            StorageLine("storage_home_second_copy"),
            StorageLine("storage_home_offer_reach_phone"),
            StorageLine("storage_home_offer_proof"),
        ),
        buttons = listOf(start("storage_move_title"), leave), byteCount = 6 * GB, keepOpen = true,
    )
    val homeWhileThePlanRuns = home.copy(
        lines = listOf(StorageLine("storage_home_row", TITLE), StorageLine("storage_home_blocked_plan")),
        buttons = listOf(StorageButton(Sdk.SidecarStorageActionRefresh, "retry")),
    )

    private val laptop = MovePlace("l", "s-l", "Mara’s laptop")
    val places = listOf(
        laptop,
        MovePlace("o", "s-o", "old phone", phone = true, blockedId = Sdk.SidecarStorageMoveBlockedAway, heardAtMillis = AT),
        MovePlace("c", "s-c", "build server", enclave = true),
    )
    val chooseDevice = home.copy(
        from = phone, to = null, places = places, directionId = Sdk.SidecarStorageMoveDirectionDevice, keepOpen = false,
        lines = listOf(StorageLine("storage_device_row", TITLE), StorageLine("storage_device_choose")),
        buttons = listOf(start("storage_move_title", enabled = false).copy(asksPresence = false), leave),
    )
    val toLaptop = chooseDevice.copy(
        to = laptop,
        lines = listOf(
            StorageLine("storage_device_row", TITLE),
            StorageLine("storage_device_offer_size", byteCount = 6 * GB, name = "Mara’s laptop"),
            StorageLine("storage_home_offer_time", millis = 1_200_000),
            StorageLine("storage_move_open_there", name = "Mara’s laptop"),
            StorageLine("storage_device_offer_one_copy", CAUTION, name = "Mara’s laptop"),
            StorageLine("storage_home_second_copy"),
            StorageLine("storage_device_offer_reach", name = "Mara’s laptop"),
            StorageLine("storage_home_offer_proof"),
        ),
        buttons = listOf(start("storage_move_title").copy(asksPresence = false), leave),
    )

    // into an enclave of the person's own, and out of one
    private val enclave = places.last().copy(name = "build server")
    val chooseEnclave = chooseDevice.copy(places = places + hosted)
    private val enclaveEnds = StorageLine("storage_device_offer_enclave_ends", CAUTION, name = "build server", atMillis = AT)
    val toEnclave = chooseEnclave.copy(
        to = enclave,
        lines = listOf(
            StorageLine("storage_device_row", TITLE),
            StorageLine("storage_device_offer_size", byteCount = 6 * GB, name = "build server"),
            StorageLine("storage_home_offer_time", millis = 1_200_000),
            StorageLine("storage_device_offer_enclave_keep_on"),
            StorageLine("storage_device_offer_enclave_restart", name = "build server"),
            StorageLine("storage_device_offer_enclave", CAUTION, name = "build server"),
            StorageLine("storage_device_offer_enclave_locks", CAUTION, name = "build server"),
            StorageLine("storage_device_offer_enclave_two_devices", CAUTION),
            enclaveEnds,
        ),
        buttons = listOf(
            start("storage_move_title").copy(
                asksPresence = false, confirmLines = listOf(StorageLine("storage_device_offer_enclave_ends_title", TITLE, atMillis = AT), enclaveEnds),
            ),
            StorageButton(Sdk.SidecarStorageActionOpenDevices, "storage_device_offer_enclave_add_device"),
            StorageButton(Sdk.SidecarStorageActionOpenExport, "storage_home_second_export"), leave,
        ),
    )
    val outToServers = chooseEnclave.copy(
        from = enclave, to = hosted,
        lines = listOf(
            StorageLine("storage_device_row", TITLE), StorageLine("storage_home_offer_size", byteCount = 6 * GB),
            StorageLine("storage_device_offer_servers"), StorageLine("storage_move_offer_keep_open"),
        ),
        buttons = listOf(start("storage_move_title").copy(asksPresence = false), leave),
    )
    val waitsForEnclave = toEnclave.copy(
        key = "m", stepId = Sdk.SidecarStorageMoveStepMoving, waitsForId = Sdk.SidecarStorageMoveWaitsForEnclave,
        lines = listOf(
            StorageLine("storage_move_wait_enclave", WAITING, name = "build server"),
            StorageLine("storage_move_device_progress", PROGRESS, byteCount = 6 * GB, totalByteCount = 6 * GB),
            StorageLine("storage_move_place_lost", QUIET, name = "build server"),
        ),
        buttons = listOf(
            StorageButton(Sdk.SidecarStorageActionUnlockEnclave, "enclave_reopen_unlock", primary = true),
            StorageButton(Sdk.SidecarStorageActionOpenCopies, "storage_copy_title"), cancel,
        ),
    )
    val enclaveNotUnlocked = waitsForEnclave.copy(
        stepId = Sdk.SidecarStorageMoveStepFailed, waitsForId = "", lines = listOf(StorageLine("storage_move_enclave_unconfirmed", TITLE, name = "build server")),
        buttons = listOf(StorageButton(Sdk.SidecarStorageActionResume, "try_again", primary = true), cancel),
    )
    // the folder that is freed after it moved: on this device, and on the one that it came from
    val freeingHere = toLaptop.copy(
        key = "m", stepId = Sdk.SidecarStorageMoveStepMoving, lines = listOf(StorageLine("storage_move_freeing_here", TITLE, name = "photos"), progress(6 * GB)), buttons = emptyList(),
    )
    val freeingThere = freeingHere.copy(from = laptop, to = phone, lines = listOf(StorageLine("storage_move_freeing", TITLE, name = "photos"), progress(6 * GB)))

    private fun homeUnderWay(vararg first: StorageLine, buttons: List<StorageButton> = listOf(pause, cancel), step: String = Sdk.SidecarStorageMoveStepMoving) =
        home.copy(key = "m", stepId = step, lines = first.toList() + openApp, buttons = buttons)

    val copying = homeUnderWay(StorageLine("storage_move_copying", TITLE), progress(), timeLeft, keptUntil)
    val waitsForWifi = homeUnderWay(
        StorageLine("storage_move_wait_unmetered", WAITING, byteCount = 4 * GB), progress(), keptUntil,
        buttons = listOf(StorageButton(Sdk.SidecarStorageActionMobileData, "storage_move_use_mobile_data", primary = true), pause, cancel),
    ).copy(waitsForId = Sdk.SidecarStorageMoveWaitsForUnmetered)
    val waitsForRoom = homeUnderWay(StorageLine("storage_move_wait_room", WAITING), progress(), keptUntil)
        .copy(waitsForId = Sdk.SidecarStorageMoveWaitsForRoom)
    val changingOver = homeUnderWay(StorageLine("storage_move_changing_over", TITLE), progress(6 * GB), keptUntil, buttons = emptyList())
    val checking = homeUnderWay(StorageLine("storage_move_checking", TITLE), progress(6 * GB), keptUntil, buttons = emptyList())
    val clearing = homeUnderWay(StorageLine("storage_move_clearing", TITLE), buttons = emptyList())
    val stopped = homeUnderWay(
        StorageLine("storage_move_stopped", TITLE), progress(), keptUntil, step = Sdk.SidecarStorageMoveStepFailed,
        buttons = listOf(StorageButton(Sdk.SidecarStorageActionResume, "try_again", primary = true), cancel, support),
    ).copy(supportId = "failed")
    val done = home.copy(
        key = "m", stepId = Sdk.SidecarStorageMoveStepDone,
        lines = listOf(StorageLine("storage_home_done", GOOD), StorageLine("storage_home_second_title", TITLE), StorageLine("storage_home_second_copy")),
        buttons = listOf(
            StorageButton(Sdk.SidecarStorageActionOpenExport, "storage_home_second_export", primary = true), leave.copy(wordId = "done"),
        ),
    )

    val repos = KitWindow(
        listOf(
            MoveRepo("r1", "notes", stateId = Sdk.SidecarStorageMoveRepoMoving, byteCount = 2 * GB),
            MoveRepo("r2", "mail", stateId = Sdk.SidecarStorageMoveRepoMoved, byteCount = 2 * GB),
            MoveRepo("r3", "photos", stateId = Sdk.SidecarStorageMoveRepoWaiting, byteCount = 2 * GB),
        ),
        KitNewest.First,
    )

    // the card about a plan's end
    private val renew = StorageButton(Sdk.SidecarStorageActionOpenPlan, "storage_end_renew")
    private val takeout = StorageButton(Sdk.SidecarStorageActionOpenTakeout, "takeout_title")
    private val moveHome = StorageButton(Sdk.SidecarStorageActionOpenHome, "storage_home_row", primary = true)
    private val ended = StorageLine("storage_end_title", TITLE)
    private val what = StorageLine("storage_end_what")
    private val readOnly = StorageLine("storage_end_read_only", QUIET)

    fun keptFor(days: Long) = StoragePlanEnd(
        listOf(
            ended, StorageLine("storage_end_kept", if (days <= 14) CAUTION else "", atMillis = AT),
            StorageLine("storage_end_days", QUIET, count = days), what, readOnly,
        ),
        listOf(moveHome, takeout, renew),
    )
    val lastDay = StoragePlanEnd(listOf(ended, StorageLine("storage_end_today", CAUTION), what, readOnly), listOf(moveHome, takeout, renew))
    val held = StoragePlanEnd(listOf(ended, StorageLine("storage_end_held"), what, readOnly), listOf(moveHome, takeout, renew))
    val movingHome = StoragePlanEnd(listOf(ended, StorageLine("storage_end_moving")), emptyList())
    val deleted = StoragePlanEnd(listOf(ended, StorageLine("storage_end_deleted")), emptyList())
    val barLines = listOf(ended, StorageLine("storage_end_kept", CAUTION, atMillis = AT))
    val offerLines = listOf(StorageLine("storage_ready", byteCount = 41_000_000_000, name = "nas"))
}

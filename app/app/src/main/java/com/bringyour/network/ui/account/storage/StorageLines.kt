package com.bringyour.network.ui.account.storage

import android.icu.text.ListFormatter
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.bringyour.network.R
import com.bringyour.network.ui.account.setup.waitingTime
import com.bringyour.network.ui.components.FoldSafeBasicAlertDialog
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitColumnScope
import com.bringyour.network.ui.kit.KitConfirmContent
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitDotMark
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMessage
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitProgressBar
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitText
import com.bringyour.network.ui.kit.KitTone
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.network.ui.kit.kitProgress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.text
import com.bringyour.network.ui.theme.TextMuted
import com.bringyour.network.ui.theme.TextPrimary
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarStorageButtonList
import com.bringyour.sdk.SidecarStorageLineList
import com.bringyour.sdk.SidecarStoragePlanEnd

// What the pages of a storage say and offer (sdk, sidecar_storage_move_words.go and sidecar_storage_home.go): each
// sentence, its order, its numbers and each button are chosen there, and drawn here.

/** One sentence. [wordId] is the text's key, [toneId] an Sdk.SidecarStorageLineTone*, and the others fill its places. */
@Immutable
data class StorageLine(
    val wordId: String,
    val toneId: String = "",
    val byteCount: Long = 0,
    val totalByteCount: Long = 0,
    val count: Long = 0,
    // a device, a folder or a session, "" for one without a name
    val name: String = "",
    val names: List<String> = emptyList(),
    val millis: Long = 0,
    val atMillis: Long = 0,
    val nanoUsd: Long = 0,
    val buttonWordId: String = "",
)

/** What a person can do. [actionId] is an Sdk.SidecarStorageAction*, and [wordId] the key of its text. */
@Immutable
internal data class StorageButton(
    val actionId: String,
    val wordId: String,
    val primary: Boolean = false,
    val enabled: Boolean = true,
    val danger: Boolean = false,
    // asked once more with these, of which the first is the title, and what leaving it is called, "" for Cancel
    val confirmLines: List<StorageLine> = emptyList(),
    val stayWordId: String = "",
    // the device's lock comes before it
    val asksPresence: Boolean = false,
)

/** What becomes of the files after the plan ended. */
@Immutable
internal data class StoragePlanEnd(val lines: List<StorageLine>, val buttons: List<StorageButton>)

internal fun storageLines(list: SidecarStorageLineList?): List<StorageLine> = if (list == null) emptyList() else sdkValues(list.len(), list::get) { line ->
    StorageLine(
        wordId = line.wordId,
        toneId = line.toneId,
        byteCount = line.byteCount,
        totalByteCount = line.totalByteCount,
        count = line.count,
        name = line.name,
        names = line.names?.let { names -> sdkValues(names.len(), names::get) { it } }.orEmpty(),
        millis = line.millis,
        atMillis = line.atMillis,
        nanoUsd = line.nanoUsd,
        buttonWordId = line.buttonWordId,
    )
}

internal fun storageButtons(list: SidecarStorageButtonList?): List<StorageButton> = if (list == null) emptyList() else sdkValues(list.len(), list::get) { button ->
    StorageButton(
        actionId = button.actionId,
        wordId = button.wordId,
        primary = button.primary,
        enabled = button.enabled,
        danger = button.danger,
        confirmLines = storageLines(button.confirmLines),
        stayWordId = button.stayWordId,
        asksPresence = button.asksPresence,
    )
}

internal fun storagePlanEnd(end: SidecarStoragePlanEnd?): StoragePlanEnd? = end?.let { StoragePlanEnd(storageLines(it.lines), storageButtons(it.buttons)) }

/** What fills a place of a sentence. */
internal enum class LinePlace { Size, Total, Count, Name, Names, Duration, Date, When, Amount, Button, From, Place }

/** A sentence's text, and what fills its places in the order of their numbers. */
internal class LineWord(val id: Int, vararg val places: LinePlace, val plural: Boolean = false)

internal val storageLineWords = mapOf(
    "account_compute_balance" to LineWord(R.string.account_compute_balance),
    "done" to LineWord(R.string.done),
    "enclave_reopen_unlock" to LineWord(R.string.enclave_reopen_unlock),
    "not_now" to LineWord(R.string.not_now),
    "other_device_signs_out" to LineWord(R.string.other_device_signs_out),
    "other_device_signs_out_unless" to LineWord(R.string.other_device_signs_out_unless),
    "retry" to LineWord(R.string.retry),
    "storage_copy_title" to LineWord(R.string.storage_copy_title),
    "storage_device_blocked_away" to LineWord(R.string.storage_device_blocked_away, LinePlace.Name),
    "storage_device_blocked_none" to LineWord(R.string.storage_device_blocked_none),
    "storage_device_choose" to LineWord(R.string.storage_device_choose),
    "storage_device_offer_admin" to LineWord(R.string.storage_device_offer_admin, LinePlace.Name),
    "storage_device_offer_enclave" to LineWord(R.string.storage_device_offer_enclave, LinePlace.Name),
    "storage_device_offer_enclave_add_device" to LineWord(R.string.storage_device_offer_enclave_add_device),
    "storage_device_offer_enclave_ends" to LineWord(R.string.storage_device_offer_enclave_ends, LinePlace.Name, LinePlace.Date),
    "storage_device_offer_enclave_ends_title" to LineWord(R.string.storage_device_offer_enclave_ends_title, LinePlace.Date),
    "storage_device_offer_enclave_keep_on" to LineWord(R.string.storage_device_offer_enclave_keep_on),
    "storage_device_offer_enclave_locks" to LineWord(R.string.storage_device_offer_enclave_locks, LinePlace.Name),
    "storage_device_offer_enclave_restart" to LineWord(R.string.storage_device_offer_enclave_restart, LinePlace.Name),
    "storage_device_offer_enclave_two_devices" to LineWord(R.string.storage_device_offer_enclave_two_devices),
    "storage_device_offer_one_copy" to LineWord(R.string.storage_device_offer_one_copy, LinePlace.Name),
    "storage_device_offer_reach" to LineWord(R.string.storage_device_offer_reach, LinePlace.Name),
    "storage_device_offer_reach_phone" to LineWord(R.string.storage_device_offer_reach_phone, LinePlace.Name),
    "storage_device_offer_servers" to LineWord(R.string.storage_device_offer_servers),
    "storage_device_offer_size" to LineWord(R.string.storage_device_offer_size, LinePlace.Name, LinePlace.Size),
    "storage_device_row" to LineWord(R.string.storage_device_row),
    "storage_device_wait" to LineWord(R.string.storage_device_wait, LinePlace.Name),
    "storage_end_days" to LineWord(R.plurals.storage_end_days, LinePlace.Count, plural = true),
    "storage_end_deleted" to LineWord(R.string.storage_end_deleted),
    "storage_end_held" to LineWord(R.string.storage_end_held),
    "storage_end_kept" to LineWord(R.string.storage_end_kept, LinePlace.Date),
    "storage_end_moving" to LineWord(R.string.storage_end_moving),
    "storage_end_read_only" to LineWord(R.string.storage_end_read_only),
    "storage_end_renew" to LineWord(R.string.storage_end_renew),
    "storage_end_title" to LineWord(R.string.storage_end_title),
    "storage_end_today" to LineWord(R.string.storage_end_today),
    "storage_end_what" to LineWord(R.string.storage_end_what),
    "storage_export_open_app" to LineWord(R.string.storage_export_open_app),
    "storage_home_blocked_device" to LineWord(R.string.storage_home_blocked_device),
    "storage_home_blocked_plan" to LineWord(R.string.storage_home_blocked_plan),
    "storage_home_done" to LineWord(R.string.storage_home_done),
    "storage_home_done_there" to LineWord(R.string.storage_home_done_there, LinePlace.Name),
    "storage_home_offer_admin" to LineWord(R.string.storage_home_offer_admin),
    "storage_home_offer_one_copy" to LineWord(R.string.storage_home_offer_one_copy),
    "storage_home_offer_proof" to LineWord(R.string.storage_home_offer_proof),
    "storage_home_offer_reach" to LineWord(R.string.storage_home_offer_reach),
    "storage_home_offer_reach_phone" to LineWord(R.string.storage_home_offer_reach_phone),
    "storage_home_offer_size" to LineWord(R.string.storage_home_offer_size, LinePlace.Size),
    "storage_home_offer_time" to LineWord(R.string.storage_home_offer_time, LinePlace.Duration),
    "storage_home_row" to LineWord(R.string.storage_home_row),
    "storage_home_second_copy" to LineWord(R.string.storage_home_second_copy),
    "storage_home_second_export" to LineWord(R.string.storage_home_second_export),
    "storage_home_second_title" to LineWord(R.string.storage_home_second_title),
    "storage_move_account" to LineWord(R.string.storage_move_account),
    "storage_move_ask_action" to LineWord(R.string.storage_move_ask_action),
    "storage_move_ask_body" to LineWord(R.string.storage_move_ask_body, LinePlace.Size),
    "storage_move_ask_title" to LineWord(R.string.storage_move_ask_title),
    "storage_move_blocked_busy" to LineWord(R.string.storage_move_blocked_busy),
    "storage_move_blocked_device" to LineWord(R.string.storage_move_blocked_device, LinePlace.Name),
    "storage_move_blocked_device_pro" to LineWord(R.string.storage_move_blocked_device_pro, LinePlace.Name, LinePlace.Button),
    "storage_move_blocked_let_in" to LineWord(R.string.storage_move_blocked_let_in, LinePlace.Name),
    "storage_move_blocked_owner" to LineWord(R.string.storage_move_blocked_owner),
    "storage_move_blocked_refused" to LineWord(R.string.storage_move_blocked_refused),
    "storage_move_blocked_room" to LineWord(R.string.storage_move_blocked_room, LinePlace.Size),
    "storage_move_blocked_update" to LineWord(R.string.storage_move_blocked_update, LinePlace.Name),
    "storage_move_cancel" to LineWord(R.string.storage_move_cancel),
    "storage_move_cancel_body" to LineWord(R.string.storage_move_cancel_body),
    "storage_move_cancel_title" to LineWord(R.string.storage_move_cancel_title),
    "storage_move_changing_over" to LineWord(R.string.storage_move_changing_over),
    "storage_move_checking" to LineWord(R.string.storage_move_checking),
    "storage_move_clearing" to LineWord(R.string.storage_move_clearing),
    "storage_move_closed" to LineWord(R.string.storage_move_closed, LinePlace.Name),
    "storage_move_copying" to LineWord(R.string.storage_move_copying),
    "storage_move_depositing" to LineWord(R.string.storage_move_depositing, LinePlace.Names),
    "storage_move_device_progress" to LineWord(R.string.storage_move_device_progress, LinePlace.Size, LinePlace.Total),
    "storage_move_done" to LineWord(R.string.storage_move_done, LinePlace.Size, LinePlace.Place),
    "storage_move_done_by" to LineWord(R.string.storage_move_done_by, LinePlace.Name),
    "storage_move_done_by_phone" to LineWord(R.string.storage_move_done_by_phone, LinePlace.Name),
    "storage_move_enclave_back" to LineWord(R.string.storage_move_enclave_back),
    "storage_move_enclave_gone" to LineWord(R.string.storage_move_enclave_gone, LinePlace.Name),
    "storage_move_enclave_unconfirmed" to LineWord(R.string.storage_move_enclave_unconfirmed, LinePlace.Name),
    "storage_move_freeing" to LineWord(R.string.storage_move_freeing, LinePlace.Name, LinePlace.From),
    "storage_move_freeing_here" to LineWord(R.string.storage_move_freeing_here, LinePlace.Name),
    "storage_move_heard" to LineWord(R.string.storage_move_heard, LinePlace.When),
    "storage_move_kept" to LineWord(R.string.storage_move_kept, LinePlace.Size),
    "storage_move_kept_until" to LineWord(R.string.storage_move_kept_until),
    "storage_move_left_ask" to LineWord(R.string.storage_move_left_ask),
    "storage_move_left_body" to LineWord(R.string.storage_move_left_body, LinePlace.Name),
    "storage_move_listed_first" to LineWord(R.string.storage_move_listed_first),
    "storage_move_lost_body" to LineWord(R.string.storage_move_lost_body, LinePlace.Name, LinePlace.When),
    "storage_move_lost_changes" to LineWord(R.string.storage_move_lost_changes, LinePlace.When),
    "storage_move_lost_go_on" to LineWord(R.string.storage_move_lost_go_on),
    "storage_move_lost_gone" to LineWord(R.string.storage_move_lost_gone, LinePlace.Name),
    "storage_move_lost_title" to LineWord(R.string.storage_move_lost_title, LinePlace.Name),
    "storage_move_lost_wait" to LineWord(R.string.storage_move_lost_wait),
    "storage_move_no_room" to LineWord(R.string.storage_move_no_room),
    "storage_move_now" to LineWord(R.string.storage_move_now, LinePlace.Name),
    "storage_move_offer_action" to LineWord(R.string.storage_move_offer_action),
    "storage_move_offer_cost" to LineWord(R.string.storage_move_offer_cost, LinePlace.Amount),
    "storage_move_offer_files" to LineWord(R.string.storage_move_offer_files),
    "storage_move_offer_files_pro" to LineWord(R.string.storage_move_offer_files_pro),
    "storage_move_offer_files_time" to LineWord(R.string.storage_move_offer_files_time, LinePlace.Duration),
    "storage_move_offer_files_time_pro" to LineWord(R.string.storage_move_offer_files_time_pro, LinePlace.Duration),
    "storage_move_offer_follows" to LineWord(R.string.storage_move_offer_follows, LinePlace.Name),
    "storage_move_offer_here" to LineWord(R.string.storage_move_offer_here, LinePlace.Size),
    "storage_move_offer_here_pro" to LineWord(R.string.storage_move_offer_here_pro, LinePlace.Total, LinePlace.Size),
    "storage_move_offer_included" to LineWord(R.string.storage_move_offer_included, LinePlace.Total),
    "storage_move_offer_keep_on" to LineWord(R.string.storage_move_offer_keep_on),
    "storage_move_offer_keep_open" to LineWord(R.string.storage_move_offer_keep_open),
    "storage_move_offer_let_in" to LineWord(R.string.storage_move_offer_let_in, LinePlace.Name),
    "storage_move_offer_no_charge" to LineWord(R.string.storage_move_offer_no_charge, LinePlace.Button),
    "storage_move_offer_nothing_yet" to LineWord(R.string.storage_move_offer_nothing_yet, LinePlace.Button),
    "storage_move_offer_paired" to LineWord(R.string.storage_move_offer_paired, LinePlace.When),
    "storage_move_offer_plan_end" to LineWord(R.string.storage_move_offer_plan_end),
    "storage_move_offer_second" to LineWord(R.string.storage_move_offer_second),
    "storage_move_offer_settings" to LineWord(R.string.storage_move_offer_settings),
    "storage_move_offer_there" to LineWord(R.string.storage_move_offer_there, LinePlace.Name),
    "storage_move_offer_there_pro" to LineWord(R.string.storage_move_offer_there_pro, LinePlace.Total, LinePlace.Name),
    "storage_move_offer_title" to LineWord(R.string.storage_move_offer_title),
    "storage_move_offer_title_pro" to LineWord(R.string.storage_move_offer_title_pro),
    "storage_move_offer_way_back" to LineWord(R.string.storage_move_offer_way_back),
    "storage_move_open_there" to LineWord(R.string.storage_move_open_there, LinePlace.Name),
    "storage_move_pause" to LineWord(R.string.storage_move_pause),
    "storage_move_pause_session" to LineWord(R.string.storage_move_pause_session),
    "storage_move_paused" to LineWord(R.string.storage_move_paused),
    "storage_move_place_lost" to LineWord(R.string.storage_move_place_lost, LinePlace.Name),
    "storage_move_readers" to LineWord(R.string.storage_move_readers, LinePlace.Names),
    "storage_move_readmit" to LineWord(R.string.storage_move_readmit),
    "storage_move_reconnect" to LineWord(R.string.storage_move_reconnect, LinePlace.Names),
    "storage_move_removed_body" to LineWord(R.string.storage_move_removed_body, LinePlace.Name),
    "storage_move_removed_keep" to LineWord(R.string.storage_move_removed_keep),
    "storage_move_removed_remove" to LineWord(R.string.storage_move_removed_remove),
    "storage_move_removed_title" to LineWord(R.string.storage_move_removed_title, LinePlace.Name),
    "storage_move_still_works" to LineWord(R.string.storage_move_still_works),
    "storage_move_still_works_there" to LineWord(R.string.storage_move_still_works_there, LinePlace.Name),
    "storage_move_stopped" to LineWord(R.string.storage_move_stopped),
    "storage_move_stopped_there" to LineWord(R.string.storage_move_stopped_there, LinePlace.Name),
    "storage_move_support" to LineWord(R.string.storage_move_support),
    "storage_move_switch" to LineWord(R.string.storage_move_switch),
    "storage_move_then_servers" to LineWord(R.string.storage_move_then_servers),
    "storage_move_time_left" to LineWord(R.string.storage_move_time_left, LinePlace.Duration),
    "storage_move_title" to LineWord(R.string.storage_move_title),
    "storage_move_to_urnetwork" to LineWord(R.string.storage_move_to_urnetwork),
    "storage_move_together" to LineWord(R.string.storage_move_together),
    "storage_move_trash" to LineWord(R.string.storage_move_trash, LinePlace.Names),
    "storage_move_unpaid" to LineWord(R.string.storage_move_unpaid),
    "storage_move_unpaid_action" to LineWord(R.string.storage_move_unpaid_action),
    "storage_move_unpaid_there" to LineWord(R.string.storage_move_unpaid_there, LinePlace.Name),
    "storage_move_use_mobile_data" to LineWord(R.string.storage_move_use_mobile_data),
    "storage_move_wait_approval" to LineWord(R.string.storage_move_wait_approval),
    "storage_move_wait_connection" to LineWord(R.string.storage_move_wait_connection),
    "storage_move_wait_credit" to LineWord(R.string.storage_move_wait_credit, LinePlace.Amount),
    "storage_move_wait_enclave" to LineWord(R.string.storage_move_wait_enclave, LinePlace.Name),
    "storage_move_wait_first" to LineWord(R.string.storage_move_wait_first),
    "storage_move_wait_payment" to LineWord(R.string.storage_move_wait_payment),
    "storage_move_wait_room" to LineWord(R.string.storage_move_wait_room),
    "storage_move_wait_room_there" to LineWord(R.string.storage_move_wait_room_there, LinePlace.Name),
    "storage_move_wait_server" to LineWord(R.string.storage_move_wait_server),
    "storage_move_wait_session" to LineWord(R.string.storage_move_wait_session, LinePlace.Name),
    "storage_move_wait_session_more" to LineWord(R.string.storage_move_wait_session_more, LinePlace.Name, LinePlace.Count),
    "storage_move_wait_unmetered" to LineWord(R.string.storage_move_wait_unmetered, LinePlace.Size),
    "storage_move_whole_arrival" to LineWord(R.string.storage_move_whole_arrival, LinePlace.Names),
    "takeout_title" to LineWord(R.string.takeout_title),
    "templates_resume" to LineWord(R.string.templates_resume),
    "try_again" to LineWord(R.string.try_again),
    "storage_part_done" to LineWord(R.string.storage_part_done, LinePlace.Name),
    "storage_part_done_urnetwork" to LineWord(R.string.storage_part_done_urnetwork),
    "storage_part_moving" to LineWord(R.string.storage_part_moving, LinePlace.Name),
    "storage_part_moving_urnetwork" to LineWord(R.string.storage_part_moving_urnetwork),
    "storage_ready" to LineWord(R.string.storage_ready, LinePlace.Size, LinePlace.Name),
    "storage_stays_devices" to LineWord(R.string.storage_stays_devices, LinePlace.Names),
    "storage_stays_devices_device" to LineWord(R.string.storage_stays_devices_device, LinePlace.Name, LinePlace.Names),
    "storage_stays_devices_unnamed" to LineWord(R.string.storage_stays_devices_unnamed),
    "storage_stays_devices_unnamed_device" to LineWord(R.string.storage_stays_devices_unnamed_device, LinePlace.Name),
    "storage_stays_keep_on" to LineWord(R.string.storage_stays_keep_on, LinePlace.Name),
    "storage_stays_lost" to LineWord(R.string.storage_stays_lost, LinePlace.Names),
    "storage_stays_lost_device" to LineWord(R.string.storage_stays_lost_device, LinePlace.Name, LinePlace.Names),
    "storage_stays_lost_unnamed" to LineWord(R.string.storage_stays_lost_unnamed),
    "storage_stays_lost_unnamed_device" to LineWord(R.string.storage_stays_lost_unnamed_device, LinePlace.Name),
    "storage_stays_people" to LineWord(R.string.storage_stays_people, LinePlace.Names),
    "storage_stays_people_device" to LineWord(R.string.storage_stays_people_device, LinePlace.Name, LinePlace.Names),
    "storage_stays_people_unnamed" to LineWord(R.string.storage_stays_people_unnamed),
    "storage_stays_people_unnamed_device" to LineWord(R.string.storage_stays_people_unnamed_device, LinePlace.Name),
    "storage_stays_until" to LineWord(R.string.storage_stays_until, LinePlace.Date),
)

/** The text of a button or of a title without places, 0 for one that this app doesn't know. */
internal fun storageWord(wordId: String): Int = storageLineWords[wordId]?.takeIf { it.places.isEmpty() }?.id ?: 0

/** The sentence of [line], null for one that this app doesn't know. The storage moves from [from] to [to]. */
@Composable
internal fun storageLineText(line: StorageLine, from: MovePlace? = null, to: MovePlace? = null): String? {
    val word = storageLineWords[line.wordId] ?: return null
    if (line.wordId == "storage_move_done" && to?.isHere == true) return stringResource(R.string.storage_move_done_here, storageSize(line.byteCount))
    val values = ArrayList<Any>(word.places.size)
    for (place in word.places) values += lineValue(place, line, from, to) ?: return null
    val filled = values.toTypedArray()
    return if (word.plural) pluralStringResource(word.id, line.count.coerceIn(0, Int.MAX_VALUE.toLong()).toInt(), *filled) else stringResource(word.id, *filled)
}

@Composable
private fun lineValue(place: LinePlace, line: StorageLine, from: MovePlace?, to: MovePlace?): Any? {
    val locale = LocalConfiguration.current.locales[0]
    return when (place) {
        LinePlace.Size -> storageSize(line.byteCount)
        LinePlace.Total -> storageSize(line.totalByteCount)
        LinePlace.Count -> line.count
        LinePlace.Name -> lineName(line.name)
        LinePlace.Names -> ListFormatter.getInstance(locale).format(line.names.map { lineName(it) })
        LinePlace.Duration -> storageDuration(line.millis, MeasureFormat.FormatWidth.WIDE)
        LinePlace.Date -> storageDay(line.atMillis)
        LinePlace.When -> waitingTime(line.atMillis)
        LinePlace.Amount -> kitMoney(line.nanoUsd, KitMoney.Balance, locale)
        LinePlace.Button -> storageWord(line.buttonWordId).let { if (it == 0) null else stringResource(it) }
        LinePlace.From -> from?.let { placeName(it) }
        LinePlace.Place -> to?.let { placeName(it) } ?: stringResource(R.string.app_name)
    }
}

@Composable
private fun lineName(name: String): String = if (name.isEmpty()) stringResource(R.string.remote_harnesses_unnamed) else pageName(name)

/** "12 min", in whole minutes and past ninety of them in hours. */
@Composable
internal fun storageDuration(millis: Long, width: MeasureFormat.FormatWidth = MeasureFormat.FormatWidth.SHORT): String {
    val minutes = (millis + 59_999) / 60_000
    val measure = if (minutes <= 90) Measure(minutes, MeasureUnit.MINUTE) else Measure((minutes + 30) / 60, MeasureUnit.HOUR)
    return MeasureFormat.getInstance(LocalConfiguration.current.locales[0], width).format(measure)
}

// the tones that stand on the page itself, and not among the sentences of a card
private val barePageTones = setOf(
    Sdk.SidecarStorageLineToneTitle, Sdk.SidecarStorageLineToneGood, Sdk.SidecarStorageLineToneWaiting, Sdk.SidecarStorageLineToneProgress,
    Sdk.SidecarStorageLineToneCard,
)

/** [lines] in runs, in their order: each that stands by itself, and the sentences between two of those together. */
private fun lineRuns(lines: List<StorageLine>): List<List<StorageLine>> = buildList<MutableList<StorageLine>> {
    for (line in lines) {
        val last = lastOrNull()?.last()
        if (last == null || line.toneId in barePageTones || last.toneId in barePageTones) add(mutableListOf(line)) else last().add(line)
    }
}

/** A page's sentences, in the order they came. A first title that the page's bar says already, [barWordId], isn't said twice. */
internal fun KitColumnScope.storageLines(lines: List<StorageLine>, from: MovePlace? = null, to: MovePlace? = null, barWordId: String = "") {
    val shown = if (lines.firstOrNull()?.wordId == barWordId) lines.drop(1) else lines
    lineRuns(shown).forEachIndexed { index, run ->
        block("lines-$index") {
            when {
                run.first().toneId == Sdk.SidecarStorageLineToneCard -> storageLineText(run.first(), from, to)?.let { KitMessage(it, inCard = true) }
                run.first().toneId in barePageTones || run.all { it.toneId == Sdk.SidecarStorageLineToneQuiet } -> LineColumn {
                    run.forEach { StorageLineView(it, from, to, first = index == 0) }
                }
                else -> KitGroup {
                    LineColumn(Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.m)) { run.forEach { StorageLineView(it, from, to) } }
                }
            }
        }
    }
}

@Composable
private fun LineColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.m)) { content() }

/** One sentence by its tone; one that this app doesn't know draws nothing, and an unknown tone is text. */
@Composable
private fun StorageLineView(line: StorageLine, from: MovePlace? = null, to: MovePlace? = null, first: Boolean = false) {
    val text = storageLineText(line, from, to) ?: return
    when (line.toneId) {
        Sdk.SidecarStorageLineToneTitle -> if (first) TitleLine(text) else KitSectionTitle(text)
        Sdk.SidecarStorageLineToneGood -> TitleLine(text, KitDot.Good)
        Sdk.SidecarStorageLineToneWaiting -> TitleLine(text, KitDot.Waiting)
        Sdk.SidecarStorageLineToneQuiet -> KitText(text, KitType.detail, TextMuted)
        Sdk.SidecarStorageLineToneCaution -> StorageCaution(text)
        Sdk.SidecarStorageLineToneProgress -> Column(verticalArrangement = Arrangement.spacedBy(KitSpace.xs)) {
            KitProgressBar(kitProgress(line.byteCount, 0, line.totalByteCount), text)
            // the bar says its words to a screen reader
            KitText(text, KitType.detail, TextMuted, Modifier.clearAndSetSemantics {})
        }
        else -> KitText(text, KitType.body, TextPrimary)
    }
}

/** A sentence with the warning mark. */
@Composable
private fun StorageCaution(text: String, modifier: Modifier = Modifier) = Row(
    modifier.semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
) {
    Icon(Icons.Outlined.WarningAmber, contentDescription = null, tint = KitTone.Caution.text, modifier = Modifier.size(KitSpace.xl))
    KitText(text, KitType.body, TextPrimary, Modifier.weight(1f))
}

/** Where a copy, an export or what is brought back lacks what couldn't be read where it was kept. */
@Composable
internal fun StorageLeftOut(modifier: Modifier = Modifier) = StorageCaution(stringResource(R.string.storage_left_out), modifier)

@Composable
private fun TitleLine(text: String, dot: KitDot? = null) = Row(
    Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(KitSpace.s),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (dot != null) KitDotMark(dot)
    KitText(text, KitType.heading, TextPrimary, Modifier.weight(1f).semantics { heading() })
}

// what the sdk's controller does by itself with a press
private val sdkActions = setOf(
    Sdk.SidecarStorageActionStart, Sdk.SidecarStorageActionPause, Sdk.SidecarStorageActionResume, Sdk.SidecarStorageActionCancel,
    Sdk.SidecarStorageActionRefresh, Sdk.SidecarStorageActionMobileData, Sdk.SidecarStorageActionPauseSession, Sdk.SidecarStorageActionRemoveDevice,
    Sdk.SidecarStorageActionKeepDevice, Sdk.SidecarStorageActionGoOnWithout,
    // of the enclave's own controller, which the move's page sends it to
    Sdk.SidecarStorageActionUnlockEnclave,
)

/** The pages that a storage's buttons open, null where the page they stand on has no way there. */
internal class StorageMoveLinks(
    // Account > Plan
    val plan: (() -> Unit)? = null,
    // where the plan is paid, an Sdk.SidecarStorageMovePlan*, which goes on once the settings have moved
    val pay: ((String) -> Unit)? = null,
    val balance: (() -> Unit)? = null,
    // the move to this device
    val home: (() -> Unit)? = null,
    val takeout: (() -> Unit)? = null,
    // the export on the storage's page
    val export: (() -> Unit)? = null,
    // Support, with this text for the person to read and send
    val support: ((String) -> Unit)? = null,
    // the person's other devices, where one is removed or another one is let in
    val devices: (() -> Unit)? = null,
    // the devices that keep a full copy
    val copies: (() -> Unit)? = null,
    // a machine in the person's own cloud, by its key
    val cloudMachine: ((key: String) -> Unit)? = null,
)

/**
 * What a tap on the button of [actionId] does: [press] where the sdk does it,
 * else the page it opens. Null for one that this app doesn't know or has no
 * way to, which isn't drawn then.
 */
private fun buttonAct(
    actionId: String,
    links: StorageMoveLinks,
    planId: String,
    supportText: String,
    onLeave: (() -> Unit)?,
    press: (() -> Unit)?,
): (() -> Unit)? = when (actionId) {
    in sdkActions -> press
    Sdk.SidecarStorageActionOpenPlan -> links.plan
    Sdk.SidecarStorageActionOpenPayment -> links.pay?.let { pay -> { pay(planId) } }
    Sdk.SidecarStorageActionOpenCredit -> links.balance
    Sdk.SidecarStorageActionOpenHome -> links.home
    Sdk.SidecarStorageActionOpenTakeout -> links.takeout
    Sdk.SidecarStorageActionOpenExport -> links.export
    Sdk.SidecarStorageActionOpenDevices -> links.devices
    Sdk.SidecarStorageActionOpenCopies -> links.copies
    Sdk.SidecarStorageActionOpenSupport -> links.support?.let { support -> { support(supportText) } }
    Sdk.SidecarStorageActionLeave -> onLeave
    else -> null
}

/** A button that is drawn: its text, and what a tap on it does once the person said yes to [StorageButton.confirmLines]. */
@Immutable
internal class ShownButton(val button: StorageButton, val label: String, val act: () -> Unit)

/** Those of [buttons] that this page can draw, in their order. One whose question it can't ask whole isn't offered. */
@Composable
internal fun shownButtons(
    buttons: List<StorageButton>,
    links: StorageMoveLinks,
    planId: String = "",
    supportText: String = "",
    onLeave: (() -> Unit)? = null,
    press: ((StorageButton) -> Unit)? = null,
): List<ShownButton> = buttons.mapNotNull { button ->
    val word = storageWord(button.wordId)
    val act = buttonAct(button.actionId, links, planId, supportText, onLeave, press?.let { { it(button) } })
    if (word == 0 || act == null || button.confirmLines.any { it.wordId !in storageLineWords }) null else ShownButton(button, stringResource(word), act)
}

/**
 * One button, which asks once more where it has a question. [version] is what
 * the question was made of: another one asks again.
 */
@Composable
internal fun StorageActButton(
    shown: ShownButton,
    idle: Boolean,
    busy: Boolean,
    version: Any,
    fill: Boolean = false,
    weight: KitWeight = KitWeight.Text,
) {
    val button = shown.button
    var asks by rememberSaveable(button.actionId, version.toString()) { mutableStateOf(false) }
    if (asks) {
        FoldSafeBasicAlertDialog(onDismissRequest = { asks = false }) {
            StorageQuestion(
                shown,
                onYes = {
                    asks = false
                    shown.act()
                },
                onDismiss = { asks = false },
            )
        }
    }
    KitButton(
        KitAction(shown.label, danger = button.danger, enabled = button.enabled && (idle || busy)) {
            if (button.confirmLines.isEmpty()) shown.act() else asks = true
        },
        weight, fill = fill, busy = busy,
    )
}

/** The question before a button's act, apart for a picture: leaving it as it is has the focus. */
@Composable
internal fun StorageQuestion(shown: ShownButton, onYes: () -> Unit, onDismiss: () -> Unit) {
    val lines = shown.button.confirmLines.mapNotNull { line -> storageLineText(line)?.let { line to it } }
    val stay = storageWord(shown.button.stayWordId)
    val more = lines.drop(2)
    KitConfirmContent(
        title = lines.firstOrNull()?.second ?: shown.label,
        body = lines.getOrNull(1)?.second.orEmpty(),
        confirm = KitAction(shown.label, danger = shown.button.danger, onClick = onYes),
        onDismiss = onDismiss,
        request = lines.joinToString("\n") { it.second },
        cancel = stringResource(if (stay == 0) R.string.cancel else stay),
        extra = if (more.isEmpty()) null else ({
            LineColumn(Modifier.padding(bottom = KitSpace.s)) { more.forEach { (line, _) -> StorageLineView(line) } }
        }),
    )
}

/** What becomes of the files after the plan ended, at the top of Storage and of Compute balance. Its buttons only open pages. */
@Composable
internal fun StoragePlanEndCard(end: StoragePlanEnd, links: StorageMoveLinks) {
    val buttons = shownButtons(end.buttons, links)
    KitGroup {
        LineColumn(Modifier.padding(horizontal = KitSpace.edge, vertical = KitSpace.m)) {
            end.lines.forEachIndexed { index, line -> StorageLineView(line, first = index == 0) }
            buttons.forEach { shown ->
                StorageActButton(
                    shown, idle = true, busy = false, version = end.lines, fill = shown.button.primary,
                    weight = if (shown.button.primary) KitWeight.Primary else KitWeight.Text,
                )
            }
        }
    }
}

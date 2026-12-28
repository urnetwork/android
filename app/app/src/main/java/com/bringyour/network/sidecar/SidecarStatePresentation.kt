package com.bringyour.network.sidecar

import androidx.annotation.StringRes
import com.bringyour.network.R

/**
 * The host's state in words for a person: one line, and the sdk's own
 * message beneath it where a refusal carried one, shown as the sdk wrote it
 * (ANDROID-UI.md section 5's refusals). A screen that waits on the sidecar
 * draws this in place of its content; the Developer screen draws it beside
 * the core's own names.
 */
data class SidecarStateWords(
    @StringRes val lineId: Int,
    val message: String = "",
)

/**
 * The words for [state]. Every reason the core names has its own line where
 * a person would do something different; one the app does not know reads as
 * not set up, or not available, never as working.
 */
fun sidecarStateWords(state: SidecarHostState): SidecarStateWords = when (state) {
    SidecarHostState.Off -> SidecarStateWords(R.string.sidecar_state_off)
    SidecarHostState.NotSignedIn -> SidecarStateWords(R.string.sidecar_state_not_signed_in)
    SidecarHostState.Paused -> SidecarStateWords(R.string.sidecar_state_paused)
    SidecarHostState.Starting -> SidecarStateWords(R.string.sidecar_state_starting)
    is SidecarHostState.Locked -> SidecarStateWords(R.string.sidecar_state_locked)
    is SidecarHostState.Unenrolled -> SidecarStateWords(
        when (state.reason) {
            // before the first enrollment, which the host runs now
            "" -> R.string.sidecar_state_setting_up
            // a re-pair remedies these, which the host runs now
            SidecarHostState.CORE_REASON_EXPIRED,
            SidecarHostState.CORE_REASON_REFUSED,
            SidecarHostState.CORE_REASON_PARENT_LOST -> R.string.sidecar_state_signing_in_again
            // only a new sign-in on this device enrolls it again
            SidecarHostState.CORE_REASON_SESSION_ENDED -> R.string.sidecar_state_session_ended
            SidecarHostState.CORE_REASON_KEYSTORE_LOST -> R.string.sidecar_state_keystore_lost
            else -> R.string.sidecar_state_unenrolled
        },
    )
    is SidecarHostState.SetUp -> SidecarStateWords(if (state.asked) R.string.sidecar_state_setting_up else R.string.set_up_title)
    is SidecarHostState.Waiting -> SidecarStateWords(
        when (state.by) {
            "device" -> R.string.waiting_line_device
            "admin" -> R.string.waiting_line_admin
            "code" -> R.string.waiting_code_now
            "nobody" -> R.string.waiting_nobody
            SidecarHostState.WAITING_REMOVED -> R.string.waiting_code_removed
            SidecarHostState.WAITING_RESTORE -> R.string.storage_restore_under_way
            SidecarHostState.WAITING_RESTORE_WORDS -> R.string.storage_restore_needs_you
            else -> R.string.waiting_for_approval
        },
    )
    is SidecarHostState.Offline -> SidecarStateWords(
        if (state.reason == SidecarHostState.CORE_REASON_SUBPROTOCOL_STORE_FAILED) {
            R.string.sidecar_state_store_failed
        } else {
            R.string.sidecar_state_offline
        },
    )
    SidecarHostState.Online -> SidecarStateWords(R.string.sidecar_state_online)
    SidecarHostState.Revoked -> SidecarStateWords(R.string.sidecar_state_revoked)
    is SidecarHostState.Unavailable -> SidecarStateWords(
        lineId = when (state.code) {
            SidecarHostState.UNAVAILABLE_NOT_PREVIEW -> R.string.sidecar_state_not_preview
            SidecarHostState.UNAVAILABLE_ENROLL_REFUSED -> R.string.sidecar_state_enroll_refused
            SidecarHostState.UNAVAILABLE_TEAM_UNPAID -> R.string.sidecar_state_team_unpaid
            SidecarHostState.UNAVAILABLE_NO_CONNECTION -> R.string.sidecar_state_no_connection
            SidecarHostState.UNAVAILABLE_NO_ANSWER -> R.string.sidecar_state_no_answer
            SidecarHostState.UNAVAILABLE_KEYSTORE_FAILED -> R.string.sidecar_state_keystore_failed
            SidecarHostState.UNAVAILABLE_OPEN_FAILED -> R.string.sidecar_state_open_failed
            SidecarHostState.UNAVAILABLE_PERSON_UNKNOWN -> R.string.sidecar_state_not_signed_in
            SidecarHostState.UNAVAILABLE_OTHER_SIGN_IN -> R.string.sidecar_state_other_sign_in
            else -> R.string.sidecar_state_unavailable
        },
        // the line says all of what the server's own words would
        message = if (state.teamUnpaid) "" else state.message,
    )
}

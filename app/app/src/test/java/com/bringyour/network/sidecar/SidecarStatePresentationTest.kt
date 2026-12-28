package com.bringyour.network.sidecar

import com.bringyour.network.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * The host's states in a person's words: each state, and each reason a person
 * would act on differently, has its own line; what the app does not know
 * never reads as working; a refusal's message passes through as the sdk
 * wrote it.
 */
class SidecarStatePresentationTest {

    @Test
    fun eachStateHasItsLine() {
        val expected = listOf(
            SidecarHostState.Off to R.string.sidecar_state_off,
            SidecarHostState.NotSignedIn to R.string.sidecar_state_not_signed_in,
            SidecarHostState.Paused to R.string.sidecar_state_paused,
            SidecarHostState.Starting to R.string.sidecar_state_starting,
            SidecarHostState.Locked() to R.string.sidecar_state_locked,
            SidecarHostState.Unenrolled("") to R.string.sidecar_state_setting_up,
            SidecarHostState.Unenrolled("expired") to R.string.sidecar_state_signing_in_again,
            SidecarHostState.Unenrolled("refused") to R.string.sidecar_state_signing_in_again,
            SidecarHostState.Unenrolled("parent_lost") to R.string.sidecar_state_signing_in_again,
            SidecarHostState.Unenrolled("session_ended") to R.string.sidecar_state_session_ended,
            SidecarHostState.Unenrolled("keystore_lost") to R.string.sidecar_state_keystore_lost,
            SidecarHostState.SetUp(asked = false) to R.string.set_up_title,
            SidecarHostState.SetUp(asked = true) to R.string.sidecar_state_setting_up,
            SidecarHostState.Waiting("") to R.string.waiting_for_approval,
            SidecarHostState.Waiting("device") to R.string.waiting_line_device,
            SidecarHostState.Waiting("admin") to R.string.waiting_line_admin,
            SidecarHostState.Waiting("code") to R.string.waiting_code_now,
            SidecarHostState.Waiting("nobody") to R.string.waiting_nobody,
            SidecarHostState.Waiting("removed") to R.string.waiting_code_removed,
            SidecarHostState.Waiting("restore") to R.string.storage_restore_under_way,
            SidecarHostState.Waiting("restore_words") to R.string.storage_restore_needs_you,
            SidecarHostState.Waiting("a_newer_way") to R.string.waiting_for_approval,
            SidecarHostState.Offline("") to R.string.sidecar_state_offline,
            SidecarHostState.Offline("subprotocol_store_failed") to R.string.sidecar_state_store_failed,
            SidecarHostState.Online to R.string.sidecar_state_online,
            SidecarHostState.Revoked to R.string.sidecar_state_revoked,
            SidecarHostState.Unavailable("not_preview") to R.string.sidecar_state_not_preview,
            SidecarHostState.Unavailable("enroll_refused") to R.string.sidecar_state_enroll_refused,
            SidecarHostState.Unavailable("team_unpaid") to R.string.sidecar_state_team_unpaid,
            SidecarHostState.Unavailable("no_connection") to R.string.sidecar_state_no_connection,
            SidecarHostState.Unavailable("no_answer") to R.string.sidecar_state_no_answer,
            SidecarHostState.Unavailable("keystore_failed") to R.string.sidecar_state_keystore_failed,
            SidecarHostState.Unavailable("open_failed") to R.string.sidecar_state_open_failed,
            SidecarHostState.Unavailable("person_unknown") to R.string.sidecar_state_not_signed_in,
            SidecarHostState.Unavailable("other_sign_in") to R.string.sidecar_state_other_sign_in,
            SidecarHostState.Unavailable("unknown_state") to R.string.sidecar_state_unavailable,
        )
        for ((state, lineId) in expected) {
            assertEquals(state.toString(), lineId, sidecarStateWords(state).lineId)
        }
    }

    @Test
    fun whatTheAppDoesNotKnowNeverReadsAsWorking() {
        // a newer core's reason or a code the app has no words for
        assertEquals(R.string.sidecar_state_unenrolled, sidecarStateWords(SidecarHostState.Unenrolled("a_newer_reason")).lineId)
        assertEquals(R.string.sidecar_state_offline, sidecarStateWords(SidecarHostState.Offline("a_newer_reason")).lineId)
        assertEquals(R.string.sidecar_state_unavailable, sidecarStateWords(SidecarHostState.Unavailable("a_newer_code")).lineId)
        for (state in listOf(
            SidecarHostState.Unenrolled("a_newer_reason"),
            SidecarHostState.Offline("a_newer_reason"),
            SidecarHostState.Unavailable("a_newer_code"),
        )) {
            assertNotEquals(state.toString(), R.string.sidecar_state_online, sidecarStateWords(state).lineId)
        }
    }

    @Test
    fun aRefusalsMessageIsShownAsTheSdkWroteIt() {
        assertEquals(
            SidecarStateWords(R.string.sidecar_state_not_preview, "This network cannot hold sidecar clients yet."),
            sidecarStateWords(
                SidecarHostState.Unavailable("not_preview", "This network cannot hold sidecar clients yet."),
            ),
        )
        assertEquals("", sidecarStateWords(SidecarHostState.Online).message)
        // its line says the same already
        assertEquals("", sidecarStateWords(SidecarHostState.Unavailable("team_unpaid", "This team has no plan yet.")).message)
    }
}

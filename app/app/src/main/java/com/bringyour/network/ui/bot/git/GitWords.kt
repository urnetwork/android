package com.bringyour.network.ui.bot.git

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.pageAddress
import com.bringyour.network.ui.kit.pageName
import com.bringyour.sdk.Sdk

/**
 * Why something was refused, or doesn't open, by its SidecarGitRefused* id: 0
 * for one that names a host (gitRefusalText), and a newer sdk's reason has the
 * words of a failure.
 */
@StringRes
internal fun gitRefusalWords(refusalId: String): Int = when (refusalId) {
    Sdk.SidecarGitRefusedAddress -> R.string.git_refused_address
    Sdk.SidecarGitRefusedAddressNotSsh -> R.string.git_refused_address_not_ssh
    Sdk.SidecarGitRefusedCantRead -> R.string.git_refused_cant_read
    Sdk.SidecarGitRefusedDevice -> R.string.git_refused_device
    Sdk.SidecarGitRefusedHostChanged -> 0
    Sdk.SidecarGitRefusedHostKnown -> R.string.git_refused_host_known
    Sdk.SidecarGitRefusedHostUnknown -> R.string.git_refused_host_unknown
    Sdk.SidecarGitRefusedKeyNotPrivate -> R.string.git_refused_key_not_private
    Sdk.SidecarGitRefusedKeyPassphrase -> R.string.git_refused_key_passphrase
    Sdk.SidecarGitRefusedKeyPublic -> R.string.git_refused_key_public
    Sdk.SidecarGitRefusedKeyWaiting -> R.string.git_refused_key_waiting
    Sdk.SidecarGitRefusedKeyWeak -> R.string.git_refused_key_weak
    Sdk.SidecarGitRefusedMaxCount -> R.string.git_refused_max_count
    Sdk.SidecarGitRefusedName -> R.string.git_refused_name
    Sdk.SidecarGitRefusedNetwork -> R.string.git_refused_network
    Sdk.SidecarGitRefusedNoKey -> R.string.git_refused_no_key
    Sdk.SidecarGitRefusedNotEnrolled -> R.string.git_refused_not_enrolled
    Sdk.SidecarGitRefusedNotFound -> R.string.git_refused_not_found
    Sdk.SidecarGitRefusedOff -> R.string.git_refused_off
    Sdk.SidecarGitRefusedOwnConnection -> R.string.git_refused_own_connection
    Sdk.SidecarGitRefusedOwnOff -> R.string.git_refused_own_off
    Sdk.SidecarGitRefusedOwnUnneeded -> R.string.git_refused_own_unneeded
    Sdk.SidecarGitRefusedPolicyUnread -> R.string.git_refused_policy_unread
    Sdk.SidecarGitRefusedUnavailable -> R.string.git_refused_unavailable
    Sdk.SidecarGitRefusedUnreachable -> R.string.git_refused_unreachable
    Sdk.SidecarGitRefusedWhichKey -> R.string.git_key_choose
    Sdk.SidecarGitRefusedWrongPassphrase -> R.string.git_refused_wrong_passphrase
    else -> R.string.something_went_wrong
}

/** The refusal in words. A host that shows another key than the confirmed one is named, with the key it shows. */
@Composable
internal fun gitRefusalText(notice: GitNotice): String {
    val words = gitRefusalWords(notice.refusalId)
    if (words != 0) return stringResource(words)
    val changed = stringResource(R.string.git_refused_host_changed, pageAddress(notice.hostName.ifEmpty { notice.name }))
    val shown = notice.fingerprint ?: return changed
    return changed + "\n" + gitFingerprintText(shown)
}

/** A key's kind and its fingerprint, left to right and whole. */
internal fun gitFingerprintText(fingerprint: GitFingerprint): String = pageAddress(fingerprint.typeName + " " + fingerprint.text)

/** What the last act came to, null where another part of the page says it. */
@Composable
internal fun gitNoticeText(notice: GitNotice): String? = when (notice.id) {
    Sdk.SidecarGitNoticePersonSaved, Sdk.SidecarGitNoticeRepositoryKey -> stringResource(R.string.agent_prefs_saved)
    Sdk.SidecarGitNoticePersonNoAddress -> stringResource(R.string.git_address_not_made)
    Sdk.SidecarGitNoticeKeyRemoved -> stringResource(R.string.git_key_removed)
    Sdk.SidecarGitNoticeHostAdded, Sdk.SidecarGitNoticeRepositoryAdded -> stringResource(R.string.git_added, pageAddress(notice.name))
    Sdk.SidecarGitNoticeHostIsThere -> stringResource(R.string.git_is_there, pageAddress(notice.name))
    Sdk.SidecarGitNoticeHostRemoved, Sdk.SidecarGitNoticeRepositoryRemoved -> stringResource(R.string.git_removed, pageAddress(notice.name))
    Sdk.SidecarGitNoticeRefused -> gitRefusalText(notice)
    Sdk.SidecarGitNoticeCheck -> stringResource(R.string.git_check)
    else -> null
}

/** What the person calls a key, else its kind. */
@Composable
internal fun gitKeyName(key: GitKey): String =
    if (key.name.isNotEmpty()) pageName(key.name) else key.fingerprint?.typeName?.takeIf { it.isNotEmpty() } ?: stringResource(R.string.git_key)

/** What the person needs to know of a key before its facts, null for nothing. */
@Composable
internal fun gitKeyLine(key: GitKey): String? {
    val former = key.formerDeviceNames.firstOrNull()
    return when {
        key.unread -> stringResource(R.string.git_refused_cant_read)
        former != null -> if (former.isEmpty()) stringResource(R.string.git_key_former_unnamed) else stringResource(R.string.git_key_former, pageName(former))
        !key.here -> stringResource(R.string.git_refused_key_waiting)
        else -> null
    }
}

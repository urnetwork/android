package com.bringyour.network.ui.account.cloud

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.account.storage.storageSize
import com.bringyour.network.ui.kit.KitDot
import com.bringyour.network.ui.kit.KitEnd
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSheet
import com.bringyour.network.ui.kit.kitFacts
import com.bringyour.network.ui.kit.kitMoney
import com.bringyour.sdk.Sdk

@Composable
internal fun cloudName(cloudId: String): String =
    stringResource(if (cloudId == Sdk.SidecarCloudAmazon) R.string.cloud_aws else R.string.cloud_google)

@Composable
internal fun cloudKind(kindId: String): String = stringResource(
    when (kindId) {
        Sdk.SidecarCloudKindAgentsEnclave -> R.string.cloud_kind_agents_enclave
        Sdk.SidecarCloudKindIndexerEnclave -> R.string.cloud_kind_indexer_enclave
        else -> R.string.cloud_kind_indexer
    },
)

/** What a kind's cloud can see of it. */
@Composable
internal fun cloudSees(kindId: String, cloudId: String): String =
    if (kindId == Sdk.SidecarCloudKindIndexer) stringResource(R.string.cloud_sees_vm, cloudName(cloudId)) else stringResource(R.string.cloud_sees_enclave)

/** An enclave's label, its holder, and what that holder could do; null for a plain machine. */
@Composable
internal fun cloudLabel(kindId: String, cloudId: String, confidentialId: String): String? = when {
    kindId == Sdk.SidecarCloudKindIndexer || kindId.isEmpty() -> null
    cloudId == Sdk.SidecarCloudAmazon -> stringResource(R.string.cloud_region_holder)
    confidentialId == "tdx" -> stringResource(R.string.cloud_label_tdx)
    confidentialId == "sev-snp" -> stringResource(R.string.cloud_label_sev_google)
    else -> null
}

/** Who bills for it: the line every step that signs in or prices keeps. */
@Composable
internal fun cloudBills(cloudId: String): String =
    stringResource(if (cloudId == Sdk.SidecarCloudAmazon) R.string.cloud_aws_bills else R.string.cloud_google_bills)

/** Where the person signs in to it, and who sees that. */
@Composable
internal fun cloudSignIn(cloudId: String): String =
    stringResource(if (cloudId == Sdk.SidecarCloudAmazon) R.string.cloud_aws_sign_in_console else R.string.cloud_google_sign_in_stays)

/** "2 vCPU" of the size "cpu-2"; a size of another form as the cloud names it. */
@Composable
internal fun cloudSize(sizeId: String): String =
    sizeId.removePrefix("cpu-").toIntOrNull()?.takeIf { sizeId.startsWith("cpu-") }?.let { stringResource(R.string.cloud_size_cpus, it) } ?: sizeId

@Composable
internal fun cloudDisk(diskGib: Long): String = storageSize(diskGib * 1_000_000_000)

@Composable
internal fun cloudMoney(micros: Long): String =
    kitMoney(Math.multiplyExact(micros, 1_000L), KitMoney.Balance, LocalConfiguration.current.locales[0])

/** "$0.12 an hour · 23 ms", or null for a region nobody compared. */
@Composable
internal fun cloudRegionFacts(region: CloudRegion): String? {
    if (region.hourNanoUsd == 0L) return null
    val locale = LocalConfiguration.current.locales[0]
    return kitFacts(
        stringResource(R.string.cloud_region_hour, kitMoney(region.hourNanoUsd, KitMoney.Price, locale)),
        MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT)
            .format(Measure((region.roundTripMicros + 500) / 1000, MeasureUnit.MILLISECOND)),
    )
}

/** How a machine stands. */
@Composable
internal fun cloudState(stateId: String): KitEnd.Status = when (stateId) {
    Sdk.SidecarCloudMachineRunning -> KitEnd.Status(KitDot.Good, stringResource(R.string.bot_run_tool_running))
    Sdk.SidecarCloudMachineCreating -> KitEnd.Status(KitDot.Working, stringResource(R.string.cloud_state_creating))
    Sdk.SidecarCloudMachineStarting -> KitEnd.Status(KitDot.Working, stringResource(R.string.cloud_state_starting))
    Sdk.SidecarCloudMachineStopping -> KitEnd.Status(KitDot.Working, stringResource(R.string.cloud_state_stopping))
    Sdk.SidecarCloudMachineFailed -> KitEnd.Status(KitDot.Failed, stringResource(R.string.bot_work_step_failed))
    Sdk.SidecarCloudMachineDeleted -> KitEnd.Status(KitDot.Idle, stringResource(R.string.cloud_state_deleted))
    Sdk.SidecarCloudMachineEmptied -> KitEnd.Status(KitDot.Idle, stringResource(R.string.cloud_state_emptied))
    else -> KitEnd.Status(KitDot.Idle, stringResource(R.string.bot_run_stopped))
}

/** Why an act or a machine failed: the app's words for the ids it knows, else the cloud's own. [leftCloudId] is where a delete left something. */
@Composable
internal fun cloudError(errorId: String, text: String, cloudId: String, leftCloudId: String = cloudId): String {
    val known = cloudErrorWord(errorId)
    return when {
        errorId == Sdk.SidecarCloudErrorAccessRemoved -> stringResource(R.string.cloud_error_access_removed, cloudName(cloudId))
        errorId == Sdk.SidecarCloudErrorLeft -> stringResource(R.string.cloud_error_left, cloudName(leftCloudId))
        known != 0 -> stringResource(known)
        else -> text.ifEmpty { stringResource(R.string.storage_act_refused) }
    }
}

/** The words of an id that needs no name in them, 0 for another one. */
@StringRes
internal fun cloudErrorWord(errorId: String): Int = when (errorId) {
    Sdk.SidecarCloudErrorNotOffered -> R.string.cloud_error_not_offered
    Sdk.SidecarCloudErrorNotReleased -> R.string.cloud_setup_test_version
    Sdk.SidecarCloudErrorDeviceLimit -> R.string.cloud_error_device_limit
    Sdk.SidecarCloudErrorUnchecked -> R.string.cloud_unchecked_title
    Sdk.SidecarPresenceKeyOutcomeNotConfirmed -> R.string.cloud_error_not_confirmed
    Sdk.SidecarCloudErrorConsoleLink -> R.string.cloud_error_console_link
    Sdk.SidecarCloudErrorSignIn -> R.string.cloud_error_sign_in
    Sdk.SidecarCloudErrorSignInEnded -> R.string.cloud_error_sign_in_ended
    Sdk.SidecarCloudErrorOtherAccount -> R.string.cloud_error_other_account
    Sdk.SidecarCloudErrorHoldsStore -> R.string.cloud_error_holds_store
    Sdk.SidecarCloudErrorEnroll -> R.string.cloud_error_enroll
    Sdk.SidecarCloudErrorConsole -> R.string.cloud_error_console
    Sdk.SidecarCloudErrorRevokeFirst -> R.string.cloud_error_revoke_first
    Sdk.SidecarCloudErrorEvidence -> R.string.cloud_error_evidence
    Sdk.SidecarCloudErrorDenied -> R.string.cloud_error_denied
    Sdk.SidecarCloudErrorNoBrowser -> R.string.cloud_error_no_browser
    Sdk.SidecarCloudErrorTierOff -> R.string.model_tiers_enclave_off
    else -> 0
}

/** A choice of one of [ids], closed once it is made. */
@Composable
internal fun <T> CloudPick(
    title: String,
    ids: List<T>,
    chosen: T?,
    words: @Composable (T) -> String,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
    foot: (@Composable ColumnScope.() -> Unit)? = null,
    about: @Composable (T) -> String? = { null },
) {
    KitSheet(title, onDismiss, foot) {
        KitGroup {
            ids.forEach { id ->
                KitRow(
                    title = words(id),
                    supporting = about(id),
                    end = KitEnd.Choice(id == chosen),
                    onClick = {
                        onPick(id)
                        onDismiss()
                    },
                )
            }
        }
    }
}

/** The disks to choose from, with the one that is set, no smaller than [least]. */
internal fun cloudDisks(set: Long, least: Long = Sdk.SidecarCloudDiskMinGib): List<Long> =
    (listOf(10L, 20L, 50L, 100L, 200L, 500L, 1024L, 2048L, 4096L) + set).filter { least <= it && it <= Sdk.SidecarCloudDiskMaxGib }.distinct().sorted()

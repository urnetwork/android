package com.bringyour.network.ui.shell

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.net.toUri
import com.bringyour.network.BuildConfig

/** A place that has this app's newest version: its link, and the store that has to open it, or null for whatever opens links. */
internal data class AppUpdatePlace(val link: String, val store: String?)

/**
 * Where to look for an update, the best first. Only the store that installed
 * the app can update it: another one signs it with another key. Without a
 * store, as from a file, it is the page with the downloads.
 */
internal fun appUpdatePlaces(packageName: String, store: String?, page: String): List<AppUpdatePlace> =
    (if (store == null) emptyList() else listOf("market", "solanadappstore").map { AppUpdatePlace("$it://details?id=$packageName", store) }) +
        AppUpdatePlace(page, null)

internal fun openAppUpdate(context: Context) {
    for (place in appUpdatePlaces(context.packageName, installedBy(context), "https://${BuildConfig.BRINGYOUR_BUNDLE_LINK_HOST_NAME}")) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, place.link.toUri()).setPackage(place.store).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: ActivityNotFoundException) {
            // this store has no such page: the next place
        }
    }
}

private fun installedBy(context: Context): String? = try {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
        @Suppress("DEPRECATION")
        context.packageManager.getInstallerPackageName(context.packageName)
    } else {
        context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
    }
} catch (e: Exception) {
    null
}

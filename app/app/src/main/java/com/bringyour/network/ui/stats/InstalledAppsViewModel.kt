package com.bringyour.network.ui.stats

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.appRuleApps
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * An installed app that can be added to the app split rules
 */
data class InstalledAppUi(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?,
)

/**
 * Loads the apps installed on the system
 */
@HiltViewModel
class InstalledAppsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
) : ViewModel() {

    var installedApps by mutableStateOf<List<InstalledAppUi>>(listOf())
        private set

    var isLoading by mutableStateOf(true)
        private set

    var isRefreshing by mutableStateOf(false)
        private set

    init {
        viewModelScope.launch {
            installedApps = withContext(Dispatchers.IO) {
                loadInstalledApps()
            }
            isLoading = false
        }
    }

    fun refresh() {
        if (isRefreshing) {
            return
        }
        isRefreshing = true
        viewModelScope.launch {
            installedApps = withContext(Dispatchers.IO) {
                loadInstalledApps()
            }
            isRefreshing = false
        }
    }

    private fun loadInstalledApps(): List<InstalledAppUi> {
        val pm = context.packageManager
        return ruleApplications(context).map { appInfo ->
            val icon = runCatching {
                appInfo.loadIcon(pm).toBitmap(96, 96).asImageBitmap()
            }.getOrNull()
            InstalledAppUi(
                packageName = appInfo.packageName,
                label = appInfo.loadLabel(pm).toString(),
                icon = icon,
            )
        }.sortedBy { it.label.lowercase() }
    }
}

/**
 * The apps the app rules screen lists ([appRuleApps]): the apps the user can
 * launch, and Android Auto, which has no icon of its own on most phones. This
 * app is left out, and each is there once. Off the main thread.
 */
private fun ruleApplications(context: Context): List<ApplicationInfo> {
    val pm = context.packageManager
    val launchIntent = Intent(Intent.ACTION_MAIN, null).apply {
        addCategory(Intent.CATEGORY_LAUNCHER)
    }
    val launcherApps = pm.queryIntentActivities(launchIntent, PackageManager.MATCH_ALL).mapNotNull { resolveInfo ->
        val appInfo = resolveInfo.activityInfo?.applicationInfo ?: return@mapNotNull null
        val packageName = appInfo.packageName ?: return@mapNotNull null
        packageName to appInfo
    }
    return appRuleApps(context.packageName, launcherApps) { installedApplication(pm, it) }
}

/** The app when it is installed and turned on, else null. */
@Suppress("DEPRECATION")
private fun installedApplication(pm: PackageManager, packageName: String): ApplicationInfo? = try {
    val appInfo = if (Build.VERSION_CODES.TIRAMISU <= Build.VERSION.SDK_INT) {
        pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
    } else {
        pm.getApplicationInfo(packageName, 0)
    }
    appInfo.takeIf { it.enabled }
} catch (_: PackageManager.NameNotFoundException) {
    null
}

/**
 * The app rules' apps as the sdk's app rules controller takes them (package,
 * label), with no icons. Off the main thread.
 */
internal fun loadRuleApps(context: Context): List<Pair<String, String>> {
    val pm = context.packageManager
    return ruleApplications(context).map { appInfo ->
        appInfo.packageName to appInfo.loadLabel(pm).toString()
    }
}

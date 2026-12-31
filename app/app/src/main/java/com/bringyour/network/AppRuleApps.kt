package com.bringyour.network

/**
 * Apps with no icon among the launcher's that the app rules list too, when
 * they are installed. Android Auto: over Wi-Fi it ties its connection to the
 * car's network, which Android refuses an app in a VPN, so its rule is the
 * user's way to use both. The manifest's queries name each one: Android hides
 * an app that they don't cover.
 */
internal val APP_RULE_PACKAGES_WITHOUT_ICON = listOf("com.google.android.projection.gearhead")

/**
 * The apps the app rules screen lists, each once: the launcher's
 * ([launcherApps], by package), then the installed ones of
 * [APP_RULE_PACKAGES_WITHOUT_ICON], which [installedApp] answers for (null for
 * an app that is not installed or turned off). This app is left out.
 */
internal fun <A : Any> appRuleApps(
    ownerPackageName: String,
    launcherApps: List<Pair<String, A>>,
    installedApp: (String) -> A?,
): List<A> {
    val apps = linkedMapOf<String, A>()
    for ((packageName, app) in launcherApps) {
        if (packageName != ownerPackageName && packageName !in apps) apps[packageName] = app
    }
    for (packageName in APP_RULE_PACKAGES_WITHOUT_ICON) {
        if (packageName !in apps) installedApp(packageName)?.let { apps[packageName] = it }
    }
    return apps.values.toList()
}

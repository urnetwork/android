package com.bringyour.network

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Android Auto is outside the VPN by default (owner, 2026-12-30). Without a
 * cable it ties its connection to the car's Wi-Fi, which Android refuses an
 * app inside a VPN, whatever the VPN's routes are.
 *
 * The rule is the sdk's (split_tunnel_android_auto_test.go: it is a default,
 * added once and removed for good). Here the plans that the sdk makes with it
 * and without it go through the app's own path, the installed apps
 * (tunnelAppsOf) and the interface's builder (configureVpnTunnel), in every
 * state of the service, with every kind of rule, on both sides of every
 * Android version that builds the interface in another way.
 */
class AndroidAutoOutsideVpnTest {
    companion object {
        private const val OWNER = "com.example.tunnel.owner"
        private const val ANDROID_AUTO = "com.google.android.projection.gearhead"
        // one of the sdk's other defaults, and apps with rules of the user
        private const val OTHER_DEFAULT = "com.discord"
        private const val BYPASSED = "com.example.bypassed"
        private const val INCLUDED = "com.example.included"
        private const val PINNED = "com.example.pinned"
        private const val WITHOUT_RULE = "com.example.other"
        private const val ABSENT = "com.example.absent"
        private val otherApps = listOf(OTHER_DEFAULT, BYPASSED, INCLUDED, PINNED, WITHOUT_RULE)
        private val uids = (otherApps + OWNER + ANDROID_AUTO).withIndex().associate { (index, name) -> name to 10_100 + index }

        // the minimum, below Q (no setMetered), the last below 33 (no excludeRoute), 33 and the target
        private val apiLevels = listOf(26, 28, 29, 32, 33, 36)

        private val routes = VpnTunnelRouteLists(
            excludedRoutesIpv4 = VpnRouteFixtures.excludedRoutesIpv4,
            captureRoutesIpv4 = VpnRouteFixtures.captureRoutesIpv4,
            captureRoutesIpv6 = VpnRouteFixtures.captureRoutesIpv6,
        )

        /** Every state the service builds an interface in: network, exit, kill switch and connect request, held or not. */
        private val states: List<VpnPacketFlowConfiguration> = (0 until 32).map { bits ->
            VpnPacketFlowConfiguration(
                offline = bits and 1 != 0,
                connected = bits and 2 != 0,
                killSwitch = bits and 4 != 0,
                connectRequested = bits and 8 != 0,
                held = bits and 16 != 0,
                includedAppIds = emptySet(),
                excludedAppIds = emptySet(),
                dnsIpv4s = listOf("192.0.2.53"),
                clientIpv4 = null,
                dnsIpv6s = listOf("2001:db8::53"),
                clientIpv6 = null,
            )
        }
    }

    /**
     * The user's rules as the sdk's plan has them: [tunnel] when only chosen
     * apps use the VPN, else empty; [bypass] the apps outside, defaults
     * included. Android Auto's rule comes with [sets].
     */
    private class Rules(val name: String, val tunnel: Set<String>, val bypass: Set<String>, val pinned: Set<String>) {
        fun bypassAppIds(androidAutoRule: Boolean): Set<String> = if (androidAutoRule) bypass + ANDROID_AUTO else bypass

        fun sets(androidAutoRule: Boolean): SplitTunnelAppSets {
            val bypassAppIds = bypassAppIds(androidAutoRule)
            return when {
                tunnel.isNotEmpty() ->
                    SplitTunnelAppSets(SplitTunnelAppSets.APP_MODE_ALLOWLIST, tunnel + pinned, emptySet(), pinned)
                bypassAppIds.isNotEmpty() ->
                    SplitTunnelAppSets(SplitTunnelAppSets.APP_MODE_DENYLIST, emptySet(), bypassAppIds, pinned)
                else -> SplitTunnelAppSets("none", emptySet(), emptySet(), pinned)
            }
        }
    }

    private val everyRules = listOf(
        Rules("the defaults", emptySet(), setOf(OTHER_DEFAULT), emptySet()),
        Rules("no other default left", emptySet(), emptySet(), emptySet()),
        Rules("an app outside", emptySet(), setOf(OTHER_DEFAULT, BYPASSED), emptySet()),
        Rules("a pinned app", emptySet(), setOf(OTHER_DEFAULT), setOf(PINNED)),
        Rules("only chosen apps", setOf(INCLUDED), setOf(OTHER_DEFAULT, BYPASSED), setOf(PINNED)),
        Rules("only a chosen app that is gone", setOf(ABSENT), setOf(OTHER_DEFAULT, BYPASSED), emptySet()),
    )

    /** The interface the service builds in [state] with [rules]. */
    private fun build(
        state: VpnPacketFlowConfiguration,
        rules: Rules,
        androidAutoRule: Boolean,
        apiLevel: Int,
    ): RecordingVpnTunnelBuilder {
        val sets = rules.sets(androidAutoRule)
        val apps = tunnelAppsOf(
            ownerPackageName = OWNER,
            sets = sets,
            denylistBypassAppIds = { rules.bypassAppIds(androidAutoRule) },
            installed = InstalledAppUids(sets.appCount, readAll = { uids }, readOne = { uids[it] }),
        )
        val builder = RecordingVpnTunnelBuilder(apiLevel, uids.keys)
        configureVpnTunnel(
            builder = builder,
            configuration = state.copy(
                includedAppIds = apps.allowed,
                excludedAppIds = apps.disallowed,
                appUids = apps.appUids,
            ),
            apiLevel = apiLevel,
            mtu = 1280,
            ipv4PrefixLength = 32,
            ipv6PrefixLength = 64,
            routes = routes,
            packageName = OWNER,
        )
        return builder
    }

    /** As Android decides it: the allowed apps alone when there are any, else every app that is not disallowed. */
    private fun RecordingVpnTunnelBuilder.has(packageName: String): Boolean =
        if (allowedPackageNames.isNotEmpty()) packageName in allowedPackageNames else packageName !in disallowedPackageNames

    private fun forEveryInterface(check: (String, VpnPacketFlowConfiguration, Rules, Int) -> Unit) {
        for (state in states) {
            for (rules in everyRules) {
                for (apiLevel in apiLevels) {
                    val name = "${rules.name}, API $apiLevel, offline=${state.offline} connected=${state.connected} " +
                        "killSwitch=${state.killSwitch} connectRequested=${state.connectRequested} held=${state.held}"
                    check(name, state, rules, apiLevel)
                }
            }
        }
    }

    /**
     * The sdk beside this repository (or URNETWORK_SDK_SOURCE) has the rule
     * among Android's defaults, and this app may see Android Auto, or Android
     * would not know the name it gives. Skipped without an sdk checkout.
     */
    @Test
    fun theSdkHasTheRuleByDefault() {
        assertTrue(ANDROID_AUTO in APP_RULE_PACKAGES_WITHOUT_ICON)
        val source = VpnRouteFixtures.sdkRoutesSource()?.let { File(it.absoluteFile.parentFile, "split_tunnel_migration.go") }
        assumeTrue("no sdk split_tunnel_migration.go beside this repository (set URNETWORK_SDK_SOURCE)", source?.isFile == true)
        val text = source!!.readText()
        val defaults = text.substringAfter("SplitAppIdKindAndroidPackage: {", "").substringBefore("\n\t},")
        assertTrue("$source has no default for Android Auto", defaults.contains("\t\tsplitTunnelAndroidAutoPackage,"))
        assertTrue(text.contains("const splitTunnelAndroidAutoPackage = \"$ANDROID_AUTO\""))
    }

    @Test
    fun androidAutoIsOutsideInEveryStateWithEveryRule() {
        forEveryInterface { name, state, rules, apiLevel ->
            assertFalse(name, build(state, rules, androidAutoRule = true, apiLevel).has(ANDROID_AUTO))
        }
    }

    /**
     * The person took the rule away: Android Auto is an app like any other, in
     * the VPN in every state that takes the phone's traffic, and outside with
     * only chosen apps in the VPN or an interface that is up only to provide.
     */
    @Test
    fun androidAutoIsInsideOnceItsRuleIsRemoved() {
        forEveryInterface { name, state, rules, apiLevel ->
            val builder = build(state, rules, androidAutoRule = false, apiLevel)
            val onlyToProvide = !state.killSwitch && !state.connectRequested && (state.offline || !state.connected)
            assertEquals(name, !onlyToProvide && INCLUDED !in rules.tunnel, builder.has(ANDROID_AUTO))
            assertEquals(name, builder.has(WITHOUT_RULE), builder.has(ANDROID_AUTO))
        }
    }

    /**
     * The rule moves no other app and changes nothing else about the
     * interface: with it, the builder gets the calls it gets without it and
     * the one that leaves Android Auto out. So the traffic of every other app
     * is held as before, with the kill switch on and no exit too.
     */
    @Test
    fun theRuleChangesNothingElse() {
        var added = 0
        forEveryInterface { name, state, rules, apiLevel ->
            val withRule = build(state, rules, androidAutoRule = true, apiLevel)
            val without = build(state, rules, androidAutoRule = false, apiLevel)
            for (packageName in otherApps + OWNER) {
                assertEquals("$name: $packageName", without.has(packageName), withRule.has(packageName))
            }
            assertEquals(name, without.calls, withRule.calls - "addDisallowedApplication $ANDROID_AUTO")
            if (state.killSwitch && INCLUDED !in rules.tunnel) {
                assertTrue(name, withRule.has(WITHOUT_RULE))
                assertTrue(name, withRule.captures("198.51.100.10") && withRule.captures("2001:db8::10"))
            }
            added += withRule.calls.size - without.calls.size
        }
        assertTrue("the rule reached no interface", 0 < added)
    }
}

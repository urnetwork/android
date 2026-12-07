package com.bringyour.network.acceptance

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceChecksTest {
    private fun address(literal: String): InetAddress = InetAddress.getByName(literal)

    private fun route(literal: String, length: Int, excluded: Boolean = false) =
        TunnelRoute(destination = address(literal), prefixLength = length, excluded = excluded)

    @Test
    fun caseWireValuesAreTheRunnersList() {
        // android/test-main-lib.sh android_acceptance_device_check_cases holds the same list, in this order;
        // launch first, so a build that cannot start fails before any case signs in
        assertEquals(
            listOf(
                "launch", "sign-in-device", "rapid-reconnect", "stats-open", "airplane-mode", "network-country",
                "local-routes", "shared-address-space", "vpn-consent", "quick-connect-consent", "always-on",
                "always-on-lockdown",
            ),
            DeviceCheckCase.entries.map { it.wireValue },
        )
        for (case in DeviceCheckCase.entries) {
            assertEquals(case, DeviceCheckCase.fromWireValue(case.wireValue))
        }
        assertNull(DeviceCheckCase.fromWireValue("password"))
        assertNull(DeviceCheckCase.fromWireValue(null))
    }

    @Test
    fun recordIsOneSanitizedLineTheParserReadsBack() {
        val record = DeviceCheckRecord(
            case = DeviceCheckCase.LOCAL_ROUTES,
            status = DeviceCheckStatus.SKIP,
            detail = "skipped:\tno lan peer\nfor this\u0000device   ",
        )
        val text = deviceCheckRecordText(record)
        assertEquals("local-routes\tSKIP\tskipped: no lan peer for this device\n", text)
        assertEquals(
            record.copy(detail = "skipped: no lan peer for this device"),
            parseDeviceCheckRecord(text),
        )
    }

    @Test
    fun recordBoundsItsDetailAndNeverWritesAnEmptyOne() {
        val long = deviceCheckRecordText(
            DeviceCheckRecord(DeviceCheckCase.RAPID_RECONNECT, DeviceCheckStatus.FAIL, "x".repeat(5_000)),
        )
        assertEquals(DEVICE_CHECK_DETAIL_MAX_LENGTH, long.removeSuffix("\n").split('\t')[2].length)
        val empty = deviceCheckRecordText(
            DeviceCheckRecord(DeviceCheckCase.RAPID_RECONNECT, DeviceCheckStatus.PASS, " \t "),
        )
        assertEquals("rapid-reconnect\tPASS\tno detail\n", empty)
    }

    @Test
    fun parserRefusesAnythingButOneWellFormedRecord() {
        for (text in listOf(
            "",
            "local-routes\tPASS\n",
            "local-routes\tPASS\tok\nlocal-routes\tPASS\tok\n",
            "password\tPASS\tok\n",
            "local-routes\tPASSED\tok\n",
            "local-routes\tPASS\tok\textra\n",
            "local-routes\tPASS\t ok\n",
        )) {
            assertThrows(text, IllegalArgumentException::class.java) { parseDeviceCheckRecord(text) }
        }
    }

    @Test
    fun findingsLetFailuresDecideOverSkipsAndSkipsOverPasses() {
        val passing = DeviceCheckFindings().apply { pass("one VPN") }
        assertEquals(DeviceCheckStatus.PASS, passing.record(DeviceCheckCase.RAPID_RECONNECT).status)

        val skipping = DeviceCheckFindings().apply {
            pass("ends Connected")
            skip("capability: no lan peer")
        }
        val skipped = skipping.record(DeviceCheckCase.LOCAL_ROUTES)
        assertEquals(DeviceCheckStatus.SKIP, skipped.status)
        assertEquals("skipped: capability: no lan peer | passed: ends Connected", skipped.detail)

        val failing = DeviceCheckFindings().apply {
            skip("capability: no lan peer")
            fail("the request appeared again")
            pass("ends Connected")
        }
        val failed = failing.record(DeviceCheckCase.VPN_CONSENT)
        assertEquals(DeviceCheckStatus.FAIL, failed.status)
        assertTrue(failed.detail.startsWith("failed: the request appeared again | skipped: "))
    }

    @Test
    fun aCaseThatFoundNothingFailedRatherThanPassed() {
        val record = DeviceCheckFindings().record(DeviceCheckCase.AIRPLANE_MODE)
        assertEquals(DeviceCheckStatus.FAIL, record.status)
    }

    @Test
    fun repetitionsStopAtTheFirstVerdictThatIsNotAPass() {
        val pass = DeviceCheckRecord(DeviceCheckCase.ALWAYS_ON, DeviceCheckStatus.PASS, "passed: on")
        val skip = DeviceCheckRecord(DeviceCheckCase.ALWAYS_ON, DeviceCheckStatus.SKIP, "skipped: capability: oem")
        val fail = DeviceCheckRecord(DeviceCheckCase.ALWAYS_ON, DeviceCheckStatus.FAIL, "failed: off")

        val all = combineDeviceCheckRepetitions(DeviceCheckCase.ALWAYS_ON, listOf(pass, pass, pass), 3)
        assertEquals(DeviceCheckStatus.PASS, all.status)
        assertEquals("3/3 repetitions: passed: on", all.detail)

        val skipped = combineDeviceCheckRepetitions(DeviceCheckCase.ALWAYS_ON, listOf(pass, skip), 3)
        assertEquals(DeviceCheckStatus.SKIP, skipped.status)
        assertEquals("repetition 2/3: skipped: capability: oem", skipped.detail)

        val failed = combineDeviceCheckRepetitions(DeviceCheckCase.ALWAYS_ON, listOf(fail), 3)
        assertEquals(DeviceCheckStatus.FAIL, failed.status)
        assertEquals("repetition 1/3: failed: off", failed.detail)

        // fewer passing repetitions than requested never reads as a pass
        val short = combineDeviceCheckRepetitions(DeviceCheckCase.ALWAYS_ON, listOf(pass), 3)
        assertEquals(DeviceCheckStatus.FAIL, short.status)
        assertEquals(DeviceCheckStatus.FAIL, combineDeviceCheckRepetitions(DeviceCheckCase.ALWAYS_ON, emptyList(), 1).status)
    }

    @Test
    fun airplaneModeNeedsApi30AndAnAdbThatAirplaneModeLeavesUp() {
        assertNull(airplaneModeSkipReason(30, AdbTransport.USB))
        assertNull(airplaneModeSkipReason(36, AdbTransport.EMULATOR))
        for (reason in listOf(
            airplaneModeSkipReason(29, AdbTransport.USB),
            airplaneModeSkipReason(34, AdbTransport.NETWORK),
            airplaneModeSkipReason(34, null),
        )) {
            assertTrue(reason.orEmpty(), reason.orEmpty().startsWith(DEVICE_CHECK_CAPABILITY_PREFIX))
        }
    }

    @Test
    fun alwaysOnNeedsApi29() {
        assertNull(alwaysOnSkipReason(29))
        assertTrue(alwaysOnSkipReason(28).orEmpty().startsWith(DEVICE_CHECK_CAPABILITY_PREFIX))
    }

    @Test
    fun lockdownsLanStepIsTheCapabilitySkipTheRootAccepts() {
        assertEquals("capability: Android lockdown blocks excluded routes", ANDROID_LOCKDOWN_LAN_SKIP_REASON)
        val findings = DeviceCheckFindings().apply {
            pass("signed out, a public site is blocked")
            skip(ANDROID_LOCKDOWN_LAN_SKIP_REASON)
        }
        val record = findings.record(DeviceCheckCase.ALWAYS_ON_LOCKDOWN)
        assertEquals(DeviceCheckStatus.SKIP, record.status)
        assertTrue(record.detail.contains("capability: Android lockdown blocks excluded routes"))
        // the public half stays required: its failure still fails the case
        findings.fail("signed out under Always-on with Block connections without VPN, a public site answered")
        assertEquals(DeviceCheckStatus.FAIL, findings.record(DeviceCheckCase.ALWAYS_ON_LOCKDOWN).status)
    }

    @Test
    fun everyUnavailablePeerIsACapabilityWithAReason() {
        for (code in listOf("no-device-address", "no-shared-subnet", "no-lan-peer", null, "unknown")) {
            assertTrue(lanPeerUnavailableReason(code).startsWith(DEVICE_CHECK_CAPABILITY_PREFIX))
            assertTrue(sharedAddressUnavailableReason(code).startsWith(DEVICE_CHECK_CAPABILITY_PREFIX))
        }
        assertTrue(sharedAddressUnavailableReason("physical-device").contains("phone"))
    }

    @Test
    fun peerEndpointsAreIpv4LiteralsWithAPort() {
        assertEquals(PeerEndpoint(address = "10.0.2.2", port = 41234), parsePeerEndpoint("10.0.2.2:41234"))
        assertEquals(PeerEndpoint(address = "192.0.2.10", port = 1), parsePeerEndpoint(" 192.0.2.10:1 "))
        for (value in listOf(
            null, "", "10.0.2.2", "10.0.2.256:80", "10.0.2.2:0", "10.0.2.2:65536",
            "host.example:80", "[2001:db8::1]:80", "10.0.2.2:80/x",
        )) {
            assertNull(value, parsePeerEndpoint(value))
        }
    }

    @Test
    fun bannerMustNameThisRunsNonce() {
        assertTrue(lanPeerBannerMatches("URNETWORK-LAN-PEER 0f0e", "0f0e"))
        assertTrue(lanPeerBannerMatches("URNETWORK-LAN-PEER 0f0e ", "0f0e"))
        assertFalse(lanPeerBannerMatches("URNETWORK-LAN-PEER 0f0f", "0f0e"))
        assertFalse(lanPeerBannerMatches("", "0f0e"))
        assertFalse(lanPeerBannerMatches(null, "0f0e"))
        // an empty nonce never matches, even an empty banner
        assertFalse(lanPeerBannerMatches("URNETWORK-LAN-PEER ", ""))
    }

    @Test
    fun reachAnswersAreReadByTheirPrefixOnly() {
        assertEquals(ReachOutcome.Open("URNETWORK-LAN-PEER ab"), parseReachMessage("ACCEPTANCE_REACH=URNETWORK-LAN-PEER ab"))
        assertEquals(ReachOutcome.Open(""), parseReachMessage("ACCEPTANCE_REACH="))
        assertEquals(
            ReachOutcome.Failed("SocketTimeoutException:connect timed out"),
            parseReachMessage("ACCEPTANCE_REACH_ERROR=SocketTimeoutException:connect timed out"),
        )
        // a probe error or an address answer is never an open connection
        assertTrue(parseReachMessage("ACCEPTANCE_ERROR=IOException:x") is ReachOutcome.Failed)
        assertTrue(parseReachMessage("ACCEPTANCE_IP=192.0.2.1") is ReachOutcome.Failed)
    }

    @Test
    fun tunInterfacesAreReadFromEitherListing() {
        assertEquals(listOf("tun0", "tun1"), tunInterfaceNames("dummy0  eth0\nlo\ntun1  tun0\nwlan0\n"))
        assertEquals(
            listOf("tun0"),
            tunInterfaceNames("1: lo: <LOOPBACK,UP> mtu 65536\n12: tun0: <POINTOPOINT,UP> mtu 1280\n3: wlan0@if5: <UP>\n"),
        )
        assertEquals(emptyList<String>(), tunInterfaceNames("lo\nwlan0\nrmnet_data0\ntunl0\n"))
        assertTrue(interfaceListingAvailable("lo\nwlan0\n"))
        assertFalse(interfaceListingAvailable(""))
        assertFalse(interfaceListingAvailable("ls: /sys/class/net: Permission denied\n"))
    }

    @Test
    fun networkCountryReportsAreReadFromLogcatWithTheirThreads() {
        val logcat = listOf(
            "--------- beginning of main",
            // before the case started
            "1765000000.100  4321  4350 I MainApplication: network country = \"\"",
            // the network country's thread, and a report on the main thread
            "1765000010.250  4321  4377 I MainApplication: network country = \"kz\"",
            "1765000011.003  4321  4321 I MainApplication: network country = \"\"",
            // another process, and another line of this one
            "1765000012.000  9999  9999 I MainApplication: network country = \"ru\"",
            "1765000012.500  4321  4377 I MainApplication: default network changed",
        ).joinToString("\n")
        assertEquals(
            listOf(
                NetworkCountryReportLine(wallMillis = 1765000010250L, threadId = 4377, countryCode = "kz"),
                NetworkCountryReportLine(wallMillis = 1765000011003L, threadId = 4321, countryCode = ""),
            ),
            parseNetworkCountryReports(logcat, pid = 4321, sinceWallMillis = 1765000010000L),
        )
        assertEquals(emptyList<NetworkCountryReportLine>(), parseNetworkCountryReports("", pid = 4321, sinceWallMillis = 0L))
    }

    @Test
    fun settingsAreReadAsTheShellPrintsThem() {
        assertEquals(true, parseSettingsFlag("1\n"))
        assertEquals(false, parseSettingsFlag("0"))
        assertEquals(false, parseSettingsFlag("null\n"))
        assertNull(parseSettingsFlag("Exception: settings unavailable"))

        assertEquals(AlwaysOnSetting(packageName = null, lockdown = false), parseAlwaysOnSetting("null\n", "null\n"))
        assertEquals(
            AlwaysOnSetting(packageName = "com.bringyour.network", lockdown = true),
            parseAlwaysOnSetting("com.bringyour.network\n", "1\n"),
        )
        assertNull(parseAlwaysOnSetting("not a package", "0"))
        assertNull(parseAlwaysOnSetting("com.bringyour.network", "maybe"))
    }

    @Test
    fun prefixesMatchOnlyTheirOwnFamilyAndBits() {
        assertTrue(prefixContains(address("10.0.0.0"), 8, address("10.0.2.2")))
        assertFalse(prefixContains(address("10.0.0.0"), 8, address("11.0.0.1")))
        assertTrue(prefixContains(address("100.64.0.0"), 10, address("100.127.255.254")))
        assertFalse(prefixContains(address("100.64.0.0"), 10, address("100.128.0.1")))
        assertTrue(prefixContains(address("0.0.0.0"), 0, address("203.0.113.9")))
        assertFalse(prefixContains(address("0.0.0.0"), 0, address("2001:db8::1")))
        assertFalse(prefixContains(address("10.0.0.0"), 33, address("10.0.0.1")))
    }

    @Test
    fun excludedRoutesLeaveTheLanAndTheSharedAddressSpace() {
        // API 33+: the default route minus the sdk's local destinations, as throw routes
        val routes = listOf(
            route("0.0.0.0", 0),
            route("10.0.0.0", 8, excluded = true),
            route("172.16.0.0", 12, excluded = true),
            route("192.168.0.0", 16, excluded = true),
            route("100.64.0.0", 10, excluded = true),
            route("169.254.0.0", 16, excluded = true),
        )
        assertTrue(tunnelCaptures(routes, address("203.0.113.9")))
        assertFalse(tunnelCaptures(routes, address("10.0.2.2")))
        assertFalse(tunnelCaptures(routes, address("192.168.0.89")))
        for (sample in SHARED_ADDRESS_SPACE_SAMPLES) {
            assertFalse(sample.hostAddress, tunnelCaptures(routes, sample))
        }
    }

    @Test
    fun captureRoutesThatSkipASpaceLeaveIt() {
        // before API 33: the exact complement, here around 100.64.0.0/10
        val routes = listOf(
            route("0.0.0.0", 2),
            route("64.0.0.0", 3),
            route("96.0.0.0", 6),
            route("100.0.0.0", 10),
            route("100.128.0.0", 9),
            route("101.0.0.0", 8),
        )
        assertTrue(tunnelCaptures(routes, address("100.63.255.254")))
        assertTrue(tunnelCaptures(routes, address("100.128.0.1")))
        for (sample in SHARED_ADDRESS_SPACE_SAMPLES) {
            assertFalse(sample.hostAddress, tunnelCaptures(routes, sample))
        }
        // a capture route over the space is a capture: the regression the case exists for
        assertTrue(tunnelCaptures(routes + route("100.64.0.0", 10), SHARED_ADDRESS_SPACE_SAMPLES[0]))
    }

    @Test
    fun theLongestMatchDecidesAndATieNeverReadsAsABypass() {
        val routes = listOf(route("0.0.0.0", 0), route("10.0.0.0", 8, excluded = true), route("10.0.2.0", 24))
        assertTrue(tunnelCaptures(routes, address("10.0.2.2")))
        assertFalse(tunnelCaptures(routes, address("10.0.3.2")))
        val tie = listOf(route("10.0.0.0", 8, excluded = true), route("10.0.0.0", 8))
        assertTrue(tunnelCaptures(tie, address("10.0.2.2")))
        assertFalse(tunnelCaptures(emptyList(), address("203.0.113.9")))
    }

    @Test
    fun alwaysOnTitlesMatchTheAospAndOemSpellings() {
        for (title in listOf("Always-on VPN", "Always on VPN", " always-on vpn ", "AlwaysOn VPN")) {
            assertTrue(title, ALWAYS_ON_VPN_TITLE.matcher(title).matches())
        }
        assertFalse(ALWAYS_ON_VPN_TITLE.matcher("Always-on VPN is on").matches())
        assertTrue(LOCKDOWN_VPN_TITLE.matcher("Block connections without VPN").matches())
        assertFalse(LOCKDOWN_VPN_TITLE.matcher("Block connections").matches())
    }

    @Test
    fun defaultSettingsAreANewInstanceWithThePhoneStepsBounds() {
        val first = defaultDeviceCheckSettings()
        val second = defaultDeviceCheckSettings()
        assertEquals(first, second)
        assertNotSame(first, second)
        // the crash agent's phone steps (android 09f974baf)
        assertEquals(3, first.rapidToggles)
        assertEquals(20_000L, first.rapidToggleBudgetMillis)
        assertEquals(10_000L, first.airplaneHoldMillis)
        assertEquals(30_000L, first.airplaneReconnectTimeoutMillis)
        // the stats open's reopens (A12's warm opens)
        assertEquals(3, first.statsReopens)
        // a reach answers within its binder wait: connect and read, each bounded
        assertTrue(2L * first.reachConnectTimeoutMillis < first.reachTimeoutMillis)
    }
}

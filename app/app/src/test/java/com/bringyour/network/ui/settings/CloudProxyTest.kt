package com.bringyour.network.ui.settings

import com.bringyour.network.ui.components.LoginMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Settings entry to the cloud proxies (P150): the page on the link host or
 * the default host, an optional one-time sign-in code, the mark of a store's app,
 * and who sees the entry.
 */
class CloudProxyTest {
    @Test
    fun urlUsesTheLinkHost() {
        assertEquals("https://ur.io/app/proxies", CloudProxy.proxiesUrl("ur.io"))
    }

    @Test
    fun blankLinkHostFallsBackToDefault() {
        assertEquals("https://ur.io/app/proxies", CloudProxy.proxiesUrl(""))
        assertEquals("https://ur.io/app/proxies", CloudProxy.proxiesUrl(null))
        assertEquals("https://ur.io/app/proxies", CloudProxy.proxiesUrl("   "))
    }

    @Test
    fun selfHostedLinkHostIsUsed() {
        assertEquals("https://example.org/app/proxies", CloudProxy.proxiesUrl("example.org"))
    }

    @Test
    fun oneTimeAuthCodeIsAppended() {
        assertEquals(
            "https://ur.io/app/proxies?auth_code=abc123",
            CloudProxy.proxiesUrl("ur.io", "abc123"),
        )
    }

    @Test
    fun blankAuthCodeIsOmitted() {
        assertEquals("https://ur.io/app/proxies", CloudProxy.proxiesUrl("ur.io", ""))
        assertEquals("https://ur.io/app/proxies", CloudProxy.proxiesUrl("ur.io", "   "))
    }

    // ur.io sells nothing to a visitor whom the Google Play app sent; every other
    // build opens the page plain
    @Test
    fun onlyThePlayBuildMarksItsLink() {
        assertEquals("https://ur.io/app/proxies?store_app=1", CloudProxy.proxiesUrl("ur.io", storeApp = true))
        assertEquals(
            "https://ur.io/app/proxies?auth_code=abc123&store_app=1",
            CloudProxy.proxiesUrl("ur.io", "abc123", storeApp = true),
        )
        assertTrue(CloudProxy.isStoreApp("play"))
        for (distribution in listOf("android_direct", "solana_dapp", "ethos_dapp", "")) {
            assertFalse(distribution, CloudProxy.isStoreApp(distribution))
        }
    }

    @Test
    fun entryShownOnlyWhenAuthenticated() {
        assertTrue(CloudProxy.entryVisible(LoginMode.Authenticated))
        assertFalse(CloudProxy.entryVisible(LoginMode.Guest))
    }
}

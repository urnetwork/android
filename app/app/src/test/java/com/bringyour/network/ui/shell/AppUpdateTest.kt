package com.bringyour.network.ui.shell

import org.junit.Assert.assertEquals
import org.junit.Test

class AppUpdateTest {
    private val page = "https://ur.io"

    // Play, F-Droid and the phone makers' stores answer market:, Solana's store its own scheme
    @Test
    fun theStoreThatInstalledTheAppComesFirst() {
        assertEquals(
            listOf(
                AppUpdatePlace("market://details?id=com.example.app", "com.example.store"),
                AppUpdatePlace("solanadappstore://details?id=com.example.app", "com.example.store"),
                AppUpdatePlace(page, null),
            ),
            appUpdatePlaces("com.example.app", "com.example.store", page),
        )
    }

    // a file's app can't be updated by a store that happens to be on the phone
    @Test
    fun withoutAStoreItIsThePage() = assertEquals(listOf(AppUpdatePlace(page, null)), appUpdatePlaces("com.example.app", null, page))
}

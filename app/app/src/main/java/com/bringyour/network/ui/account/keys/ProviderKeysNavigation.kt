package com.bringyour.network.ui.account.keys

import androidx.lifecycle.SavedStateHandle
import androidx.navigation.NavController
import com.bringyour.network.ui.Route

// on the entry of Account > Plans: the key whose page it opens on
private const val OPEN_KEY = "provider_key"

/** Account > Plans on the page of one of the person's provider keys, or for "" where a key is added. */
internal fun NavController.openProviderKey(key: String) {
    navigate(Route.Plans)
    if (key.isNotEmpty()) currentBackStackEntry?.savedStateHandle?.set(OPEN_KEY, key)
}

/** The key that [openProviderKey] named, null for none. */
internal fun SavedStateHandle.providerKeyToOpen(): String? = get(OPEN_KEY)

package com.bringyour.network.ui.account.cloud

import com.bringyour.sdk.SidecarBytesCallback

/**
 * The existing gomobile byte callback only. The app has no mobile cloud
 * handle yet. Its future owner must verify enrollment on the read worker
 * before the call and after this copy, and retire stale visits on the main
 * thread. Never retain the native result across the callback.
 */
internal fun sdkCloudListingCallback(copied: (String?) -> Unit): SidecarBytesCallback =
    SidecarBytesCallback { result, error ->
        val text = cloudListingText(failed = error != null) {
            result?.let {
                val ok = it.ok
                CloudListingBytes(ok, if (ok) it.data else null, it.code, it.message)
            }
        }
        copied(text)
    }

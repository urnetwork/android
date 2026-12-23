package com.bringyour.network

import android.content.Intent

/**
 * What a link hands the main screen: a location to connect to, and a page to
 * open once connected. Compared as an object: the same link twice asks twice.
 */
class MainLink(val targetUrl: String? = null, val defaultLocation: String? = null) {

    /** Puts it on what the main screen is handed. */
    internal fun putInto(intent: Intent) {
        targetUrl?.let { intent.putExtra(TARGET_URL, it) }
        defaultLocation?.let { intent.putExtra(DEFAULT_LOCATION, it) }
    }

    internal companion object {
        private const val TARGET_URL = "TARGET_URL"
        private const val DEFAULT_LOCATION = "DEFAULT_LOCATION"

        /** Null where [intent] hands over neither: what an earlier link asked for then stays. */
        fun from(intent: Intent): MainLink? {
            val targetUrl = intent.getStringExtra(TARGET_URL)
            val defaultLocation = intent.getStringExtra(DEFAULT_LOCATION)
            return if (targetUrl == null && defaultLocation == null) null else MainLink(targetUrl, defaultLocation)
        }
    }
}

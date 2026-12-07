package com.bringyour.network

import android.content.Context
import com.bringyour.sdk.NetworkAcquisition
import com.bringyour.sdk.Sdk

/**
 * Where this install's sign-up came from: the campaign labels of the Play
 * install referrer, which the sdk reads and normalizes
 * (Sdk.parsePlayInstallReferrer; sdk acquisition.go). They are kept on the
 * device until the first sign-in and sent with every network create until
 * then (NetworkCreateArgs.acquisition). Only the sdk's allowlisted labels are
 * kept (NetworkAcquisition.encode), never the raw referrer, so a click id it
 * may hold never reaches storage or the server.
 *
 * The Play flavor's LoginActivity keeps them when it reads the referrer; the
 * other flavors have no install referrer, keep nothing, and send none.
 */
object SignupAcquisition {

    /**
     * Keeps the labels of an install referrer, channel "play" with its utm_*
     * values; an empty referrer keeps nothing.
     */
    fun keepInstallReferrer(context: Context, referrer: String?) {
        val encoded = Sdk.parsePlayInstallReferrer(referrer.orEmpty())?.encode().orEmpty()
        if (encoded.isEmpty()) {
            return
        }
        prefs(context).edit().putString(SIGNUP_ACQUISITION_PENDING, encoded).apply()
    }

    /** What the next network create sends, or null. */
    fun pending(context: Context): NetworkAcquisition? {
        val encoded = prefs(context).getString(SIGNUP_ACQUISITION_PENDING, null) ?: return null
        return Sdk.decodeNetworkAcquisition(encoded)
    }

    /**
     * Forgets the labels once the device signed in: a network created with
     * them, or an account that already existed.
     */
    fun clear(context: Context) {
        val prefs = prefs(context)
        if (prefs.contains(SIGNUP_ACQUISITION_PENDING)) {
            prefs.edit().remove(SIGNUP_ACQUISITION_PENDING).apply()
        }
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(SIGNUP_ACQUISITION_PREFS, Context.MODE_PRIVATE)
}

private const val SIGNUP_ACQUISITION_PREFS = "signup_acquisition"
private const val SIGNUP_ACQUISITION_PENDING = "pending"

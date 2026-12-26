package com.bringyour.network.ui.bot.balance

import android.content.Context
import androidx.core.content.edit
import java.security.MessageDigest
import java.util.Base64

/**
 * What this phone keeps of the plan sheets beside the sdk, for each member that
 * used them: what was typed for an enclave with a payment on its way, and which
 * first suggestions had a "Not now". Both files are left out of every backup. A
 * row is found by digests, which name no one: the network's before the
 * member's, so what is kept of a network that was deleted goes with it.
 */
internal class PlansKept(context: Context) {
    private val states = context.applicationContext.getSharedPreferences("compute_plans", Context.MODE_PRIVATE)
    private val suggestions = context.applicationContext.getSharedPreferences("first_suggestions", Context.MODE_PRIVATE)

    fun state(row: String): String = states.getString(row, null).orEmpty()

    fun suggestion(row: String): Int = suggestions.getInt(row, 0)

    // both are written in the background, and on disk before the process may end
    fun keepState(row: String, state: String) = states.edit { putString(row, state) }

    fun keepSuggestion(row: String, suggestion: Int) = suggestions.edit { putInt(row, suggestion) }

    /** Of a network that was deleted, as the person confirmed on this phone. Another network's rows stay: one may wait for a payment. */
    fun eraseNetwork(networkId: String) {
        if (networkId.isEmpty()) return
        val rows = rowOf(networkId, "").substringBefore('.') + "."
        for (file in listOf(states, suggestions)) {
            file.edit { file.all.keys.filter { it.startsWith(rows) }.forEach { remove(it) } }
        }
    }

    /** Of everybody who was signed in here, once the person erased what is left of them. */
    fun eraseAll() {
        for (file in listOf(states, suggestions)) file.edit { clear() }
    }

    companion object {
        fun rowOf(networkId: String, memberId: String): String = "${digest(networkId)}.${digest(memberId)}"

        private fun digest(id: String): String =
            Base64.getUrlEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(id.toByteArray()))
    }
}

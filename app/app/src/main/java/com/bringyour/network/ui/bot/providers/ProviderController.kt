package com.bringyour.network.ui.bot.providers

import java.util.concurrent.atomic.AtomicBoolean

/**
 * One authenticated Compute handle serves T7, T60 and the notification reader. Its provider
 * revision can change on any read. Admit one whole cursor chain or answer at a time and
 * consume only the latest successful read. No thread waits on a lock held across a callback.
 */
internal class ProviderController(
    private val observation: String,
    private val personal: Boolean,
    private val current: () -> Boolean,
    private val providers: () -> String,
    private val overruns: (String) -> String,
    private val answerOverrun: (String, String) -> Unit,
) : ProviderSource {
    private val busy = AtomicBoolean()
    private var latest: ProviderReview? = null

    override fun read(): ProviderReview? {
        if (!busy.compareAndSet(false, true)) return null
        latest = null
        return try {
            readProviders(observation, personal, current, providers, overruns).also { latest = it }
        } catch (_: Exception) {
            null
        } finally {
            busy.set(false)
        }
    }

    override fun answer(before: ProviderReview, id: String, choice: ProviderChoice): ProviderOutcome {
        if (!busy.compareAndSet(false, true)) return ProviderOutcome.REFUSED
        return try {
            if (before !== latest) return ProviderOutcome.REFUSED
            latest = null
            if (before.available(id, choice) == null || !current()) return ProviderOutcome.REFUSED
            answerOverrun(id, choice.wire)
            if (current()) ProviderOutcome.ACCEPTED else ProviderOutcome.REFUSED
        } catch (_: Exception) {
            ProviderOutcome.REFUSED
        } finally {
            busy.set(false)
        }
    }
}

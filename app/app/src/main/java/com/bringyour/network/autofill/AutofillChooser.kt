package com.bringyour.network.autofill

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

internal const val EXTRA_BURNER_FILL_GENERATION = "com.bringyour.network.autofill.FILL_GENERATION"

/** No grant or account data is opened here. Both callers check again before answering the OS. */
internal suspend fun awaitAutofillAvailability(
    open: StateFlow<Boolean>,
    current: () -> Boolean,
    cancelled: () -> Boolean,
    settings: AutofillSettings,
): Boolean {
    if (!current() || cancelled()) return false
    if (!open.value) {
        val admitted = withTimeoutOrNull(settings.chooserWaitMillis) {
            open.first { it || !current() || cancelled() }
        }
        if (admitted != true) return false
    }
    return open.value && current() && !cancelled()
}

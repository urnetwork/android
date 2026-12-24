package com.bringyour.network.ui.shell

import com.bringyour.sdk.Sdk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A link that opens the app at one of its sections, as ur.io/app/burner does
 * (Q-UI-34), from the activity that links open to the tabs, which take it
 * once. Which section an address means and where it lands are the sdk's rules
 * (sidecar_shell_rules.go). Nothing else of the address is kept. The section
 * is held for the process alone, and waits while someone signs in.
 */
internal object SectionLinks {
    private val _waiting = MutableStateFlow<String?>(null)

    /** The link's name for the sdk's shell (SidecarAppGate.land). */
    val waiting: StateFlow<String?> = _waiting.asStateFlow()

    /** Keeps the section [address] means. False when it means none: then the link is another's. */
    fun deliver(address: String, sectionOf: (String) -> String = Sdk::sidecarShellSectionForAddress): Boolean {
        val section = sectionOf(address)
        if (section.isEmpty()) return false
        _waiting.value = LINK_PREFIX + section
        return true
    }

    fun take(): String? = _waiting.value.also { _waiting.value = null }

    private const val LINK_PREFIX = "open_"
}

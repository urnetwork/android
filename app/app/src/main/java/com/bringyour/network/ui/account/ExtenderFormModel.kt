package com.bringyour.network.ui.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * The network space as the extenders form reads it (EXTENDER.md K6). The view
 * model reads through the sdk; the tests read a fake.
 */
interface ExtenderFormSource {
    /** The three settings, through the sdk controller. Null while none is open. */
    fun readSettings(): ExtenderSettingsUi?

    /**
     * The legacy private extender, a space value: through the sdk controller,
     * or the space while none is open.
     */
    fun readPrivateExtender(): ExtenderPrivateUi

    /**
     * Resets the space's extenders through the sdk controller (EXTENDER.md
     * E7) and answers the settings the reset leaves, every one the default.
     * Null while no controller is open, when nothing is reset. Called off the
     * main thread, as the other changes are (ExtenderChanges).
     */
    fun resetExtenders(): ExtenderSettingsUi?

    /** Saves the three settings and answers what they resolve to; null while no controller is open. */
    fun saveSettings(dnsName: String, gossipUrl: String, hosts: List<String>): ExtenderSettingsUi?

    /** Saves the private extender; false with no space to save on. */
    fun savePrivateExtender(ip: String, secret: String): Boolean

    /** Applies a share payload (K7); null while no controller is open. */
    fun importShare(text: String, useSettings: Boolean): ExtenderImportUi?
}

/**
 * The values the extenders form shows, as last read from the network space
 * (K6).
 *
 * Every screen of the section gets its own [ExtendersViewModel], so an import
 * on the import screen writes the space through another instance than the
 * form's, and nothing tells the form's. The screen therefore reloads each time
 * it shows: every field is read again, the same way it is read when the screen
 * opens, so the form does not keep showing the dns name and gossip url that an
 * import with settings has replaced.
 *
 * State is compose snapshot state, read by the extenders screen. Mutate on the
 * main thread only.
 */
class ExtenderFormModel(
    private val source: ExtenderFormSource,
    private val changes: ExtenderChanges,
) {
    /** The effective settings, or null until a controller has read them. */
    var settings by mutableStateOf<ExtenderSettingsUi?>(null)
        private set

    var privateExtender by mutableStateOf(ExtenderPrivateUi())
        private set

    /** Shows the settings a controller opened with. */
    fun showSettings(next: ExtenderSettingsUi?) {
        settings = next
    }

    /**
     * Reads every field again. Without a controller there is nothing to read
     * the settings through, and the form is not editable then: the settings
     * shown stay until the next controller opens and reads them.
     */
    fun reload() {
        source.readSettings()?.let { settings = it }
        reloadPrivateExtender()
    }

    /** Reads the legacy private extender again, which needs no controller. */
    fun reloadPrivateExtender() {
        privateExtender = source.readPrivateExtender()
    }

    /**
     * Saves the three settings. As each change here, it does nothing while
     * another one runs (ExtenderChanges). At its end the form shows what it
     * left, and [onEnd] hears whether there was something to save on.
     */
    fun saveSettings(dnsName: String, gossipUrl: String, hosts: List<String>, onEnd: (Boolean) -> Unit) {
        changes.run(ExtenderChange.SETTINGS, { source.saveSettings(dnsName, gossipUrl, hosts) }) { left ->
            showLeft(left)
            onEnd(left != null)
        }
    }

    /** Saves the legacy private extender. */
    fun savePrivateExtender(ip: String, secret: String, onEnd: (Boolean) -> Unit) {
        changes.run(ExtenderChange.PRIVATE_EXTENDER, { source.savePrivateExtender(ip, secret) }) { saved ->
            showLeft(null)
            onEnd(saved)
        }
    }

    /**
     * Applies a share payload (K7). With settings it replaces the dns name and
     * the gossip url. [onEnd] gets null when there was nothing to import into.
     */
    fun importShare(text: String, useSettings: Boolean, onEnd: (ExtenderImportUi?) -> Unit) {
        changes.run(ExtenderChange.IMPORT, { source.importShare(text, useSettings) }) { outcome ->
            showLeft(null)
            onEnd(outcome)
        }
    }

    /**
     * Resets the space's extenders (E7), which leaves every setting its
     * default and no private extender.
     */
    fun reset(onEnd: (Boolean) -> Unit) {
        changes.run(ExtenderChange.RESET, { source.resetExtenders() }) { left ->
            showLeft(left)
            onEnd(left != null)
        }
    }

    // The settings of the controller that is open at the change's end, which
    // can be another device's, else those the change answered with.
    private fun showLeft(left: ExtenderSettingsUi?) {
        (source.readSettings() ?: left)?.let { settings = it }
        reloadPrivateExtender()
    }
}

package com.bringyour.network.sidecar

import android.content.Context
import com.bringyour.network.isCredentialStorageUnlocked
import com.bringyour.sdk.SidecarForwardKeyStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The directory under noBackupFilesDir where the VPN component keeps its
 * forwarding state (the sdk's DeviceLocalSettings.ForwardStateDir), which the
 * sdk seals. The sidecar role keeps its state in another one
 * (SIDECAR_STATE_DIRECTORY_NAME).
 */
internal const val FORWARD_STATE_DIRECTORY_NAME = "forward"

/**
 * What a device must be built with before forwarding can be set up on it: the
 * VPN component's key store [K], and the absolute path of its state directory.
 */
class DeviceForwardingParts<K : Any>(
    val keyStore: K,
    val stateDirectoryPath: String,
)

/**
 * Every VPN device gets the same store and directory, including when the
 * five-tab shell is closed. Only an open app Sidecar can begin setup.
 * The sdk's release switch controls forwarding, so a device can keep
 * enforcing existing rules independently of the shell (QD-1720).
 *
 * Providing the store and path creates no key or state file. If the parts
 * cannot be made, creation fails to avoid losing previously configured rules.
 *
 * [K] is the sdk's SidecarForwardKeyStore in the app, and anything in a JVM
 * test. Touches nothing before [forNextDevice], since the application is
 * injected before the user unlocks (Direct Boot).
 */
open class DeviceForwarding<K : Any>(
    private val noBackupDirectory: () -> File,
    private val newKeyStore: () -> K,
) {
    // one for the process: the store orders the calls on its own files
    private val keyStore: K by lazy { newKeyStore() }

    fun forNextDevice(): DeviceForwardingParts<K> {
        return DeviceForwardingParts(
            keyStore = keyStore,
            stateDirectoryPath = File(noBackupDirectory(), FORWARD_STATE_DIRECTORY_NAME).absolutePath,
        )
    }
}

/**
 * This phone's [AndroidForwardKeyStore] uses an AndroidKeyStore key and files of
 * its own. The store opens once the user has unlocked the phone since it
 * started. From then on it stays open behind a locked screen too, where the VPN
 * keeps running.
 */
@Singleton
class AndroidDeviceForwarding @Inject constructor(
    @ApplicationContext context: Context,
) : DeviceForwarding<SidecarForwardKeyStore>(
    noBackupDirectory = { context.noBackupFilesDir },
    newKeyStore = {
        AndroidForwardKeyStore(
            forwardSecretFiles(
                noBackupDirectory = { context.noBackupFilesDir },
                cipher = AndroidKeyStoreSecretCipher(AndroidForwardKeyStore.KEY_ALIAS),
                userUnlocked = { context.isCredentialStorageUnlocked() },
            ),
        )
    },
)

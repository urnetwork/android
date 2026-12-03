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
 * Decides, for each device the app builds, whether it gets the parts forwarding
 * needs (ANDROID-UI.md L2b; §18.6's Setup; owner decision 197).
 *
 * The VPN component does the forwarding. The sidecar role only sets it up, on
 * the device the sidecar host hands it (SetForwardingDevice). The device keeps
 * forwarding's keys and state itself, so it must be built with a key store and
 * a state directory. While the sidecar gate is open it gets both. While the
 * gate is closed it gets neither, and is built as it was before forwarding.
 *
 * - The gate is read for each device. A device that is already running when the
 *   gate moves stays as it was built: the next start or sign-in follows the gate.
 * - Every device gets the same key store and directory, whichever network it is
 *   for. The sdk keeps each network's forwarding apart inside them.
 * - Making the parts can fail, and then [forNextDevice] throws. The caller must
 *   not build a device without them instead: that device would not restore the
 *   rules forwarding was enforcing.
 *
 * [K] is the sdk's SidecarForwardKeyStore in the app, and anything in a JVM
 * test. Touches nothing before [forNextDevice], since the application is
 * injected before the user unlocks (Direct Boot).
 */
open class DeviceForwarding<K : Any>(
    private val gateOpen: () -> Boolean,
    private val noBackupDirectory: () -> File,
    private val newKeyStore: () -> K,
) {
    // one for the process: the store orders the calls on its own files
    private val keyStore: K by lazy { newKeyStore() }

    /** What the next device is built with, or null while the gate is closed. */
    fun forNextDevice(): DeviceForwardingParts<K>? {
        if (!gateOpen()) {
            return null
        }
        return DeviceForwardingParts(
            keyStore = keyStore,
            stateDirectoryPath = File(noBackupDirectory(), FORWARD_STATE_DIRECTORY_NAME).absolutePath,
        )
    }
}

/**
 * [DeviceForwarding] on this phone: it follows the sidecar gate, and its key
 * store is [AndroidForwardKeyStore], over an AndroidKeyStore key and files of
 * its own. The store opens once the user has unlocked the phone since it
 * started. From then on it stays open behind a locked screen too, where the VPN
 * keeps running.
 */
@Singleton
class AndroidDeviceForwarding @Inject constructor(
    @ApplicationContext context: Context,
    gate: SidecarAppGate,
) : DeviceForwarding<SidecarForwardKeyStore>(
    gateOpen = { gate.open.value },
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

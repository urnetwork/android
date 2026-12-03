package com.bringyour.network.sidecar

import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarForwardKeyStore
import com.bringyour.sdk.SidecarForwardSecret
import java.io.File

/**
 * The SidecarForwardKeyStore answer for a write or a delete, from the answer
 * [SidecarSecretFiles] gave. Each answer maps by its meaning, not by its
 * number. A number this app does not know is Failed.
 */
internal fun forwardKeyStoreStatus(status: Int): Int = when (status) {
    Sdk.SidecarKeyStoreOk -> Sdk.SidecarForwardKeyStoreOk
    Sdk.SidecarKeyStoreLocked -> Sdk.SidecarForwardKeyStoreLocked
    else -> Sdk.SidecarForwardKeyStoreFailed
}

/**
 * The SidecarForwardSecret status for a read, from the status
 * [SidecarSecretFiles] gave, mapped as [forwardKeyStoreStatus] maps a write's.
 * A number this app does not know is Failed, never Absent: where the sdk reads
 * Absent, it may make new keys.
 */
internal fun forwardSecretStatus(status: Int): Int = when (status) {
    Sdk.SidecarSecretPresent -> Sdk.SidecarForwardSecretPresent
    Sdk.SidecarSecretAbsent -> Sdk.SidecarForwardSecretAbsent
    Sdk.SidecarSecretLocked -> Sdk.SidecarForwardSecretLocked
    else -> Sdk.SidecarForwardSecretFailed
}

/**
 * A read of one forwarding secret: a SidecarForwardSecret's status (the sdk's
 * numbers) and, when Present, its value.
 */
data class ForwardSecretRead(
    val status: Int,
    val valueBase64: String = "",
)

/**
 * The forwarding secrets of the app's VPN component (§5.9's Android row; owner
 * decision 197), answered in SidecarForwardKeyStore's numbers. They are its
 * forwarding keys, its forwarding client's token, the key that seals its files,
 * and the highest pin it has committed.
 *
 * [files] seals them as it seals the sidecar role's secrets, but in a directory
 * of their own and under an AndroidKeyStore key of their own
 * ([forwardSecretFiles]). The VPN service shares the app's process until it
 * gets its own (§18.15), so this is what keeps the two apart: neither store can
 * read the other's.
 *
 * The sdk makes keys only at a forwarding setup. While a read is Locked or
 * Failed, forwarding waits and the sdk changes nothing. So Absent means only
 * that a working store holds no such item, and whatever the store cannot vouch
 * for is Failed.
 *
 * Names no gomobile type, so a JVM test can drive it. Never throws. Safe for
 * concurrent use.
 */
class ForwardSecretFiles(
    private val files: SidecarSecretFiles,
) {
    /** Keeps the value under name, replacing any earlier one: Ok, Locked or Failed. */
    fun put(name: String?, valueBase64: String?): Int =
        if (name.isNullOrEmpty() || valueBase64.isNullOrEmpty()) {
            // the sdk keeps no item like it, and the store could not read it back
            Sdk.SidecarForwardKeyStoreFailed
        } else {
            forwardKeyStoreStatus(files.put(name, valueBase64))
        }

    /** The value under name, with its status: Present, Absent, Locked or Failed. */
    fun get(name: String?): ForwardSecretRead {
        if (name.isNullOrEmpty()) {
            return ForwardSecretRead(Sdk.SidecarForwardSecretFailed)
        }
        val read = files.get(name)
        val status = forwardSecretStatus(read.status)
        return if (status == Sdk.SidecarForwardSecretPresent) {
            ForwardSecretRead(status, read.valueBase64)
        } else {
            ForwardSecretRead(status)
        }
    }

    /** Deletes the value under name: Ok whether it was deleted or absent, else Locked or Failed. */
    fun delete(name: String?): Int =
        if (name.isNullOrEmpty()) {
            Sdk.SidecarForwardKeyStoreFailed
        } else {
            forwardKeyStoreStatus(files.delete(name))
        }
}

/**
 * The forwarding secrets, sealed by [cipher] in a directory of their own under
 * [noBackupDirectory] (noBackupFilesDir, which Auto Backup leaves out). They
 * are Locked until [userUnlocked], since that directory cannot be read before
 * the user first unlocks the phone (Direct Boot). Makes and reads nothing until
 * a call comes.
 */
internal fun forwardSecretFiles(
    noBackupDirectory: () -> File,
    cipher: SidecarSecretCipher,
    userUnlocked: () -> Boolean,
): ForwardSecretFiles = ForwardSecretFiles(
    SidecarSecretFiles(
        directory = { File(noBackupDirectory(), AndroidForwardKeyStore.DIRECTORY_NAME) },
        cipher = cipher,
        userUnlocked = userUnlocked,
    ),
)

/**
 * The sdk's SidecarForwardKeyStore (§18.6's Setup; SDK-M8-16) over [secrets].
 * The sdk calls it on Go threads, possibly several at once, with base64 values,
 * and reads statuses, never an exception. Where a SidecarForwardSecret cannot
 * be made it answers null, which the sdk reads as Failed.
 */
class AndroidForwardKeyStore(
    private val secrets: ForwardSecretFiles,
) : SidecarForwardKeyStore {
    companion object {
        // the directory under noBackupFilesDir, and the AndroidKeyStore alias
        // of its key: neither is the sidecar role's (AndroidSidecarKeyStore)
        const val DIRECTORY_NAME = "forward-keys"
        const val KEY_ALIAS = "network.ur.forward.keystore.v1"
    }

    override fun putSecret(name: String?, valueBase64: String?): Int = secrets.put(name, valueBase64)

    override fun getSecret(name: String?): SidecarForwardSecret? = try {
        val read = secrets.get(name)
        SidecarForwardSecret().apply {
            status = read.status
            if (read.status == Sdk.SidecarForwardSecretPresent) {
                valueBase64 = read.valueBase64
            }
        }
    } catch (_: Throwable) {
        null
    }

    override fun deleteSecret(name: String?): Int = secrets.delete(name)
}

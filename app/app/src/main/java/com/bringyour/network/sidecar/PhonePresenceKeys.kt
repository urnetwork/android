package com.bringyour.network.sidecar

import android.content.Context
import com.bringyour.network.ui.settings.approvals.presenceAsk
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarPresenceKeyAnswer
import com.bringyour.sdk.SidecarPresenceKeyHost

/**
 * This phone's presence keys in its Android Keystore (the sdk's
 * SidecarPresenceKeyHost, §16.6's ecdsa-p256-sha256): what lets a build
 * without Google Play's passkeys approve what the network records. The sdk
 * decides which key signs what and when one is made or removed. This makes,
 * finds, uses and drops the key of a name, and says plainly how each went.
 *
 * It never logs, and nothing it throws crosses gobind.
 */
internal class PhonePresenceKeys(
    private val chip: PresenceChip,
    private val ask: (actId: String, subjectId: String) -> PresenceAsk,
) {
    class Answer(val statusId: String, val value: ByteArray? = null)

    fun ready(): String = runCatching(chip::personCheck).getOrDefault(Sdk.SidecarPresenceKeyFailed)

    fun create(name: String?): Answer = answer(name) { chip.create(it) }

    fun find(name: String?): String {
        if (name.isNullOrEmpty()) return Sdk.SidecarPresenceKeyFailed
        return runCatching { if (chip.has(name)) Sdk.SidecarPresenceKeyOk else Sdk.SidecarPresenceKeyLost }
            .getOrDefault(Sdk.SidecarPresenceKeyFailed)
    }

    fun sign(name: String?, actId: String?, subjectId: String?, message: ByteArray?): Answer {
        if (message == null || message.isEmpty()) return Answer(Sdk.SidecarPresenceKeyFailed)
        return answer(name) { chip.sign(it, ask(actId.orEmpty(), subjectId.orEmpty()), message) }
    }

    fun remove(name: String?) {
        if (!name.isNullOrEmpty()) runCatching { chip.remove(name) }
    }

    private fun answer(name: String?, value: (String) -> ByteArray): Answer {
        if (name.isNullOrEmpty()) return Answer(Sdk.SidecarPresenceKeyFailed)
        return try {
            Answer(Sdk.SidecarPresenceKeyOk, value(name))
        } catch (e: PresenceKeyException) {
            Answer(e.statusId)
        } catch (e: Throwable) {
            // the lock may have gone meanwhile, which the person can mend. Anything else is a failure, never a refusal
            // and never a lost key
            Answer(ready().takeIf { it == Sdk.SidecarPresenceKeyNoPasscode } ?: Sdk.SidecarPresenceKeyFailed)
        }
    }
}

/** What the phone's own prompt says: the act, and what it is about. */
internal class PresenceAsk(val title: String, val about: String? = null)

/** Why a key or its person gave nothing: [statusId] is an Sdk.SidecarPresenceKey*. */
internal class PresenceKeyException(val statusId: String) : Exception(statusId)

/** The calls on the phone's key store, so a test can stand a software key in for it. */
internal interface PresenceChip {
    /** Whether the phone can check who holds it: an Sdk.SidecarPresenceKey*, Ok when it can. */
    fun personCheck(): String

    /** Makes a key that asks for the person at each use, and answers its public point: 65 bytes, uncompressed. */
    fun create(name: String): ByteArray

    fun has(name: String): Boolean

    /** Asks the person for [ask], and signs the SHA-256 of [message]. */
    fun sign(name: String, ask: PresenceAsk, message: ByteArray): ByteArray

    fun remove(name: String)
}

/** The keys of this phone's key store, each use of which asks in the words of the act's own page. */
internal fun phonePresenceKeyHost(context: Context): SidecarPresenceKeyHost {
    val app = context.applicationContext
    val prompts = PresencePrompts(app, SidecarPresenceSettings.default().ceremonyTimeoutMillis)
    return SdkPresenceKeyHost(
        PhonePresenceKeys(KeystorePresenceChip(app, prompts)) { actId, subjectId -> presenceAsk(app::getString, actId, subjectId) },
    )
}

/** [PhonePresenceKeys] as the sdk calls it, on its own threads. */
internal class SdkPresenceKeyHost(private val keys: PhonePresenceKeys) : SidecarPresenceKeyHost {
    override fun presenceKeyReady(): String = keys.ready()

    override fun createPresenceKey(name: String?): SidecarPresenceKeyAnswer = answer(keys.create(name))

    override fun findPresenceKey(name: String?): String = keys.find(name)

    override fun signWithPresenceKey(name: String?, actId: String?, subjectId: String?, message: ByteArray?): SidecarPresenceKeyAnswer =
        answer(keys.sign(name, actId, subjectId, message))

    override fun removePresenceKey(name: String?) = keys.remove(name)

    private fun answer(answer: PhonePresenceKeys.Answer) = Sdk.newSidecarPresenceKeyAnswer(answer.statusId, answer.value)
}

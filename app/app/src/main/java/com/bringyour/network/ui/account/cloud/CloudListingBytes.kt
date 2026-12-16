package com.bringyour.network.ui.account.cloud

import java.nio.charset.CharacterCodingException
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// A single callback's public fields. Never hold the native result or log it.
internal class CloudListingBytes(
    val ok: Boolean,
    val data: ByteArray?,
    val code: String?,
    val message: String?,
)

/**
 * Copy on the answering thread. The controller can hand the resulting text
 * to the screen only after rechecking its own device and member binding.
 */
internal fun cloudListingText(failed: Boolean, read: () -> CloudListingBytes?): String? {
    if (failed) return null
    val reply = try {
        read()
    } catch (_: Exception) {
        null
    } ?: return null
    if (!reply.ok) {
        // A refusal's data cannot become choices. Use the shared decoder's
        // top-level refusal shape and preserve the SDK's exact public text.
        return buildJsonObject {
            put("ok", false)
            put("code", reply.code.orEmpty())
            put("message", reply.message.orEmpty())
        }.toString()
    }
    if (!reply.code.isNullOrEmpty() || !reply.message.isNullOrEmpty()) return null
    return try {
        reply.data?.decodeToString(throwOnInvalidSequence = true)
    } catch (_: CharacterCodingException) {
        null
    }
}

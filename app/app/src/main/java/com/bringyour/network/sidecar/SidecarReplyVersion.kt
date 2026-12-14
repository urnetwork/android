package com.bringyour.network.sidecar

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.json.JsonPrimitive

// SDK 1c535605 predates AN-4 on the synchronous Mail, Support and Disclosures
// calls Android uses. Retire this exception when the app pins a versioned AAR.
private const val ALLOW_UNVERSIONED_REPLIES = true

/**
 * Check the SDK response before reading even a refusal or pending action.
 * Keep the original text for readers that also check duplicate payload fields.
 * The SDK fixtures always require a version, even when the app accepts old replies.
 */
internal fun checkedSidecarReply(json: String, allowUnversioned: Boolean = ALLOW_UNVERSIONED_REPLIES): String {
    val versioned = try {
        SidecarJson.decodeFromString(ReplyVersion, json)
    } catch (_: Exception) {
        // A decoder error can quote private mail or support text.
        throw IllegalArgumentException("Invalid SDK reply version")
    }
    require(versioned || allowUnversioned) { "Missing SDK reply version" }
    return json
}

// Read the root directly from the stream. A JsonObject would collapse duplicate
// keys, and numeric conversion can accept a quoted digit or an exponent.
private object ReplyVersion : DeserializationStrategy<Boolean> {
    override val descriptor = buildClassSerialDescriptor("SidecarReplyVersion") {
        element<JsonPrimitive>("v", isOptional = true)
    }

    override fun deserialize(decoder: Decoder): Boolean = decoder.decodeStructure(descriptor) {
        val index = decodeElementIndex(descriptor)
        if (index == CompositeDecoder.DECODE_DONE) return@decodeStructure false
        require(index == 0)
        val v = decodeSerializableElement(descriptor, index, JsonPrimitive.serializer())
        require(!v.isString && v.content == "1")
        require(decodeElementIndex(descriptor) == CompositeDecoder.DECODE_DONE)
        true
    }
}

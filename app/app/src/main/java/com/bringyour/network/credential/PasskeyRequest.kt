package com.bringyour.network.credential

import com.bringyour.network.autofill.AutofillRequester
import com.bringyour.network.autofill.AutofillSettings
import com.bringyour.network.autofill.autofillHostOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.net.URI
import java.util.Base64

/** The two Book calls use only the selected site entry. The private key never reaches Android. */
internal fun interface PasskeyAuthenticator {
    fun answer(create: Boolean, request: String): String
}

/** A validated request as relayed to Book after site delegation and device verification. */
internal class PasskeyRequest private constructor(
    val create: Boolean,
    val rp: String,
    val origin: String,
    val native: AutofillRequester?,
    val username: String?,
    private val userHandle: String?,
    private val challenge: String,
    private val hash: String?,
    private val ids: Set<String>,
) {
    fun permits(credentialId: String): Boolean = if (create) {
        credentialId !in ids
    } else {
        ids.isEmpty() || credentialId in ids
    }

    /** Re-check both the chosen credential and its id in the platform answer. */
    fun answer(
        authenticator: PasskeyAuthenticator,
        entryId: String,
        credentialId: String?,
        deviceVerified: Boolean,
        siteLinked: Boolean,
    ): String {
        require(deviceVerified && (native == null || siteLinked))
        require(entryId.isNotBlank())
        if (create) require(credentialId == null) else require(credentialId != null && permits(credentialId))
        val request = buildJsonObject {
            put("entry_id", entryId)
            put("rp_id", rp)
            put("origin", origin)
            put("user_verified", true)
            if (hash == null) put("challenge", challenge) else put("client_data_hash", hash)
            if (create) {
                put("user_handle", requireNotNull(userHandle))
                put("user_name", requireNotNull(username))
            } else {
                // A replacement key in the selected entry cannot stand in
                // for the key whose account the person just approved.
                putJsonArray("allow_credentials") { add(JsonPrimitive(requireNotNull(credentialId))) }
            }
        }
        val reply = Json.parseToJsonElement(authenticator.answer(create, request.toString())).jsonObject
        require(reply["ok"] == JsonPrimitive(true))
        val credential = reply.getValue(if (create) "registration" else "assertion").jsonObject
        val id = credential.text("id")
        require(credential.text("rawId") == id && credential.text("type") == "public-key")
        require(permits(id) && (create || credentialId == id))
        bytes(id)
        val response = credential.getValue("response").jsonObject
        bytes(response.text("authenticatorData"))
        if (hash == null) bytes(response.text("clientDataJSON"))
        if (create) {
            require(response.getValue("publicKeyAlgorithm").jsonPrimitive.int == ES256)
            bytes(response.text("attestationObject"))
            bytes(response.text("publicKey"))
        } else {
            bytes(response.text("signature"))
            bytes(response.text("userHandle"))
        }
        return credential.toString()
    }

    companion object {
        private const val ES256 = -7

        /** WebAuthn uses canonical unpadded base64url for every binary field. */
        private fun bytes(value: String): ByteArray {
            require(value.isNotEmpty())
            val raw = Base64.getUrlDecoder().decode(value)
            require(raw.encoded() == value)
            return raw
        }

        private fun ByteArray.encoded(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(this)

        private fun JsonObject.text(key: String): String =
            getValue(key).jsonPrimitive.also { require(it.isString && it.content.isNotEmpty()) }.content

        /** The site of a request that isn't checked yet, null where it names none. It decides only that Burner isn't offered. */
        fun siteOf(create: Boolean, json: String, settings: AutofillSettings): String? = try {
            require(json.length <= settings.maxPasskeyRequestChars)
            val request = Json.parseToJsonElement(json).jsonObject
            if (create) request.getValue("rp").jsonObject.text("id") else request.text("rpId")
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: NoSuchElementException) {
            null
        }

        /**
         * The privileged caller's origin was retrieved with Credential Manager's pinned
         * allowlist. Also require every current signer to be a release signer. A native
         * caller can never supply a client data hash or an arbitrary web origin.
         */
        fun parse(
            create: Boolean,
            json: String,
            requester: AutofillRequester,
            browserOrigin: String?,
            clientDataHash: ByteArray?,
            settings: AutofillSettings,
        ): PasskeyRequest {
            require(json.length <= settings.maxPasskeyRequestChars)
            val request = Json.parseToJsonElement(json).jsonObject
            val rp = if (create) request.getValue("rp").jsonObject.text("id") else request.text("rpId")
            require(autofillHostOf(rp) == rp)
            val challenge = request.text("challenge")
            bytes(challenge)
            val signers = requester.signingCertSha256
            require(requester.packageName.isNotBlank() && signers.isNotEmpty())
            require(signers.all { signer -> signer.length == 64 && signer.all { it in '0'..'9' || it in 'a'..'f' } })
            val origin = if (browserOrigin != null) {
                val trusted = settings.trustedBrowsers.single { it.packageName == requester.packageName }
                require(signers.all { it in trusted.signingCertSha256 })
                val uri = URI(browserOrigin)
                val host = requireNotNull(uri.host)
                require(browserOrigin == "https://$host" && autofillHostOf(host) == host)
                require(host == rp || host.endsWith(".$rp"))
                require(clientDataHash == null || clientDataHash.size == 32)
                browserOrigin
            } else {
                require(clientDataHash == null)
                val signer = signers.first().chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                "android:apk-key-hash:" + signer.encoded()
            }
            val ids = mutableSetOf<String>()
            request[if (create) "excludeCredentials" else "allowCredentials"]?.jsonArray?.let { descriptors ->
                require(descriptors.size <= settings.maxPasskeyCredentialCount)
                for (descriptor in descriptors) {
                    require(descriptor.jsonObject.text("type") == "public-key")
                    val id = descriptor.jsonObject.text("id")
                    bytes(id)
                    ids.add(id)
                }
            }
            val user = if (create) {
                val algorithms = request.getValue("pubKeyCredParams").jsonArray
                require(algorithms.any {
                    it.jsonObject.text("type") == "public-key" && it.jsonObject.getValue("alg") == JsonPrimitive(ES256)
                })
                request["authenticatorSelection"]?.jsonObject?.get("authenticatorAttachment")?.let {
                    require(it == JsonPrimitive("platform"))
                }
                request.getValue("user").jsonObject.also { require(bytes(it.text("id")).size <= 64) }
            } else {
                null
            }
            return PasskeyRequest(
                create, rp, origin, requester.takeIf { browserOrigin == null }, user?.text("name"), user?.text("id"),
                challenge, clientDataHash?.encoded(), ids,
            )
        }
    }
}

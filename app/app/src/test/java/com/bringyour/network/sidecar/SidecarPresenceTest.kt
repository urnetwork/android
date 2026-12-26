package com.bringyour.network.sidecar

import java.io.File
import java.security.MessageDigest
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The app's presence signer (ANDROID-UI.md L25; §18.5's SignWithPresence,
 * §16.6's webauthn-es256 profile) over a fake authenticator and a fake
 * encoder: when the app hands the sdk a signer at all, and what one check
 * asks of the platform and hands the sdk. Google Play services' FIDO2 API
 * and the sdk's encoder need a device and the AAR's native code, so their
 * own halves are read from the sources.
 */
class SidecarPresenceTest {
    companion object {
        private val releaseCertificate = "release certificate".toByteArray()
        private val debugCertificate = "debug certificate".toByteArray()
        private val releaseOrigin = androidApkKeyHashOrigin(releaseCertificate)
        private val otherReleaseOrigin = androidApkKeyHashOrigin("a second release certificate".toByteArray())
        private val released = SidecarPresenceSettings.default().copy(releaseOrigins = listOf(otherReleaseOrigin, releaseOrigin))
        private val keyId = byteArrayOf(7, 7, 7, 7)
        private val otherKeyId = byteArrayOf(9, 9)
        private val message = "urnetwork-sidecar-v1/presence-act".toByteArray()
        private val messageBase64: String = Base64.getEncoder().encodeToString(message)

        private fun base64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

        // the rp id hash's 32 bytes, the flags, a 4-byte counter
        private fun authenticatorData(flags: Int): ByteArray =
            ByteArray(32) { 1 } + byteArrayOf(flags.toByte()) + byteArrayOf(0, 0, 0, 5)

        private fun assertion(
            keyId: ByteArray = SidecarPresenceTest.keyId,
            flags: Int = 0x05,
            clientDataJson: ByteArray = "{\"type\":\"webauthn.get\"}".toByteArray(),
            signature: ByteArray = byteArrayOf(0x30, 0x06, 2, 1, 1, 2, 1, 1),
        ) = SidecarPresenceAssertion(keyId, authenticatorData(flags), clientDataJson, signature)

        // gradle runs unit tests with the module directory as the working
        // directory; the other candidates cover runners that start a level up
        private fun moduleFile(path: String): File {
            val file = listOf("", "app/", "app/app/")
                .map { File(it + path) }
                .firstOrNull { it.isFile }
            assertNotNull("$path not found", file)
            return file!!
        }
    }

    private class FakeAuthenticator(var answer: () -> SidecarPresenceAssertion?) : SidecarPresenceAuthenticator {
        val requests = mutableListOf<SidecarPresenceAssertionRequest>()

        override fun assert(request: SidecarPresenceAssertionRequest): SidecarPresenceAssertion? {
            requests.add(request)
            return answer()
        }
    }

    private class FakeEncoder(var answer: String = "ZXZpZGVuY2U=") : SidecarPresenceEvidenceEncoder {
        val calls = mutableListOf<List<String>>()

        override fun encode(
            keyIdBase64: String,
            authenticatorDataBase64: String,
            clientDataJsonBase64: String,
            signatureBase64: String,
        ): String {
            calls.add(listOf(keyIdBase64, authenticatorDataBase64, clientDataJsonBase64, signatureBase64))
            return answer
        }
    }

    private fun signing(
        authenticator: SidecarPresenceAuthenticator,
        encoder: SidecarPresenceEvidenceEncoder = FakeEncoder(),
        keys: SidecarPresenceKeys = SidecarPresenceKeys { instance -> if (instance == "net-a") listOf(keyId) else emptyList() },
        settings: SidecarPresenceSettings = released,
    ) = SidecarPresenceSigning("net-a", settings, authenticator, keys, encoder)

    private fun source(
        settings: SidecarPresenceSettings,
        appOrigin: () -> String?,
        authenticator: SidecarPresenceAuthenticator?,
        asked: MutableList<String>,
    ) = SidecarPresenceSignerSource(
        settings = settings,
        appOrigin = {
            asked.add("origin")
            appOrigin()
        },
        authenticators = {
            asked.add("authenticator")
            authenticator
        },
        keys = NoRegisteredPresenceKeys,
        encoder = FakeEncoder(),
    )

    @Test
    fun theOriginIsTheCertificatesSha256AsUnpaddedBase64Url() {
        // SHA-256("test") = 9f86d081…0a08
        assertEquals(
            "android:apk-key-hash:n4bQgYhMfWWaL-qgxVrQFaO_TxsrC4Is0V1sFbDwCgg",
            androidApkKeyHashOrigin("test".toByteArray()),
        )
        assertFalse(androidApkKeyHashOrigin(releaseCertificate).contains("="))
    }

    @Test
    fun noSignerWhileNoReleaseOriginIsNamed() {
        // the core answered no origin
        val asked = mutableListOf<String>()
        val defaults = SidecarPresenceSettings.default()
        assertEquals(emptyList<String>(), defaults.releaseOrigins)
        val source = source(defaults, { releaseOrigin }, FakeAuthenticator { assertion() }, asked)
        assertNull(source.signingFor("net-a"))
        // nothing of the package manager or the flavor is asked
        assertEquals(emptyList<String>(), asked)
        // an origin that is not an Android one, or the bare prefix, is none too
        for (origin in listOf("https://ur.io", ANDROID_APK_KEY_HASH_ORIGIN_PREFIX)) {
            assertNull(source(defaults.copy(releaseOrigins = listOf(origin)), { origin }, FakeAuthenticator { assertion() }, asked).signingFor("net-a"))
        }
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun noSignerForABuildSignedByAnotherCertificate() {
        val settings = released
        val asked = mutableListOf<String>()
        val debug = androidApkKeyHashOrigin(debugCertificate)
        assertNull(source(settings, { debug }, FakeAuthenticator { assertion() }, asked).signingFor("net-a"))
        // an origin is matched whole, whatever its case or its end
        for (near in listOf(releaseOrigin.uppercase(), releaseOrigin.dropLast(1), "$releaseOrigin=", " $releaseOrigin", "")) {
            assertNull(source(settings, { near }, FakeAuthenticator { assertion() }, asked).signingFor("net-a"))
        }
        // no certificate, several signers or a fault read as none
        assertNull(source(settings, { null }, FakeAuthenticator { assertion() }, asked).signingFor("net-a"))
        assertNull(source(settings, { error("no package") }, FakeAuthenticator { assertion() }, asked).signingFor("net-a"))
        // the flavor's authenticator is never asked for
        assertFalse(asked.contains("authenticator"))
    }

    @Test
    fun noSignerOnAFlavorWithoutAnAuthenticator() {
        val settings = released
        val asked = mutableListOf<String>()
        assertNull(source(settings, { releaseOrigin }, null, asked).signingFor("net-a"))
        assertEquals(listOf("origin", "authenticator"), asked)
    }

    @Test
    fun aSignerOnlyWhenTheReleaseOriginTheBuildAndTheFlavorAgree() {
        val settings = released
        val asked = mutableListOf<String>()
        // each of the certificates that sign released builds
        for (origin in settings.releaseOrigins) {
            val signers = source(settings, { origin }, FakeAuthenticator { assertion() }, asked)
            assertNotNull(signers.signingFor("net-a"))
            // what a registration names is this build's own, never another entry
            assertEquals(origin, signers.releaseOrigin())
        }
    }

    @Test
    fun noPromptWithoutAPresenceKeyRegisteredHere() {
        // A new device has no registration yet.
        val authenticator = FakeAuthenticator { assertion() }
        val encoder = FakeEncoder()
        assertEquals("", signing(authenticator, encoder, keys = NoRegisteredPresenceKeys).signWithPresence(messageBase64))
        // another instance's keys are not this one's
        assertEquals(
            "",
            signing(authenticator, encoder, keys = { instance -> if (instance == "net-b") listOf(keyId) else emptyList() })
                .signWithPresence(messageBase64),
        )
        // an empty credential id is no key
        assertEquals("", signing(authenticator, encoder, keys = { listOf(ByteArray(0)) }).signWithPresence(messageBase64))
        assertTrue(authenticator.requests.isEmpty())
        assertTrue(encoder.calls.isEmpty())
    }

    @Test
    fun theChallengeIsTheMessagesSha256AndTheEvidenceIsTheSdksOverThePlatformsBytes() {
        val answered = assertion()
        val authenticator = FakeAuthenticator { answered }
        val encoder = FakeEncoder(answer = "ZXZpZGVuY2U=")
        assertEquals("ZXZpZGVuY2U=", signing(authenticator, encoder).signWithPresence(messageBase64))

        val request = authenticator.requests.single()
        assertEquals("ur.io", request.rpId)
        assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(message), request.challenge)
        assertEquals(1, request.allowedKeyIds.size)
        assertArrayEquals(keyId, request.allowedKeyIds.single())
        assertEquals(SidecarPresenceSettings.default().ceremonyTimeoutMillis, request.timeoutMillis)
        // the platform's bytes as they came, each standard padded base64
        assertEquals(
            listOf(
                base64(answered.keyId),
                base64(answered.authenticatorData),
                base64(answered.clientDataJson),
                base64(answered.signature),
            ),
            encoder.calls.single(),
        )
    }

    @Test
    fun aRefusalOrAFaultOfTheAuthenticatorSignsNothing() {
        val encoder = FakeEncoder()
        assertEquals("", signing(FakeAuthenticator { null }, encoder).signWithPresence(messageBase64))
        assertEquals("", signing(FakeAuthenticator { error("play services failed") }, encoder).signWithPresence(messageBase64))
        assertEquals("", signing(FakeAuthenticator { throw StackOverflowError() }, encoder).signWithPresence(messageBase64))
        assertTrue(encoder.calls.isEmpty())
    }

    @Test
    fun anAnswerTheCheckDidNotAskForSignsNothing() {
        val encoder = FakeEncoder()
        val answers = listOf(
            // another credential than the ones asked for
            assertion(keyId = otherKeyId),
            // the user present but not verified, verified but not present, neither
            assertion(flags = 0x01),
            assertion(flags = 0x04),
            assertion(flags = 0x00),
            // no client data, no signature
            assertion(clientDataJson = ByteArray(0)),
            assertion(signature = ByteArray(0)),
            // authenticator data too short to hold the flags
            SidecarPresenceAssertion(keyId, ByteArray(32), "{}".toByteArray(), byteArrayOf(1)),
        )
        for (answer in answers) {
            assertEquals("", signing(FakeAuthenticator { answer }, encoder).signWithPresence(messageBase64))
        }
        assertTrue(encoder.calls.isEmpty())
        // other flag bits beside UP and UV do not matter here: the core reads them
        assertEquals("ZXZpZGVuY2U=", signing(FakeAuthenticator { assertion(flags = 0x45) }, encoder).signWithPresence(messageBase64))
    }

    @Test
    fun whatTheEncoderRefusesIsARefusal() {
        assertEquals("", signing(FakeAuthenticator { assertion() }, FakeEncoder(answer = "")).signWithPresence(messageBase64))
        val throwing = SidecarPresenceEvidenceEncoder { _, _, _, _ -> error("the binding failed") }
        assertEquals("", signing(FakeAuthenticator { assertion() }, throwing).signWithPresence(messageBase64))
    }

    @Test
    fun aMessageThatIsNotTheSdksBase64OfAnActIsRefusedBeforeAnyPrompt() {
        val authenticator = FakeAuthenticator { assertion() }
        val settings = released.copy(messageMaxByteCount = 8)
        val messages = listOf(
            "",
            "not base64!",
            // unpadded, URL-safe and line-broken forms are not the sdk's
            base64(ByteArray(4)).trimEnd('='),
            Base64.getUrlEncoder().encodeToString(byteArrayOf(-5, -1, -2)),
            base64(ByteArray(4)).let { it.substring(0, 2) + "\n" + it.substring(2) },
            // one byte past the settings' bound
            base64(ByteArray(9)),
        )
        for (text in messages) {
            assertEquals(text, "", signing(authenticator, settings = settings).signWithPresence(text))
        }
        assertTrue(authenticator.requests.isEmpty())
        // at the bound, it asks
        assertEquals("ZXZpZGVuY2U=", signing(authenticator, settings = settings).signWithPresence(base64(ByteArray(8) { 3 })))
        assertEquals(1, authenticator.requests.size)
    }

    @Test
    fun theFlagsNeedBothUserPresenceAndUserVerification() {
        assertTrue(webAuthnUserPresentAndVerified(authenticatorData(0x05)))
        assertTrue(webAuthnUserPresentAndVerified(authenticatorData(0xC5)))
        assertFalse(webAuthnUserPresentAndVerified(authenticatorData(0x01)))
        assertFalse(webAuthnUserPresentAndVerified(authenticatorData(0x04)))
        assertFalse(webAuthnUserPresentAndVerified(ByteArray(32)))
        assertFalse(webAuthnUserPresentAndVerified(ByteArray(0)))
    }

    @Test
    fun thePlayFlavorAloneHasAnAuthenticatorAndItsCeremonyRunsOverTheApp() {
        // google is the play flavor's source set (app/build.gradle's sourceSets)
        val play = moduleFile("src/google/java/com/bringyour/network/sidecar/Fido2PresenceAuthenticator.kt").readText()
        assertTrue(play.contains("SidecarPresenceAuthenticatorFactory { Fido2PresenceAuthenticator(applicationContext) }"))
        assertTrue(play.contains("Fido.getFido2ApiClient(context).getSignPendingIntent(options)"))
        assertTrue(play.contains(".setRpId(request.rpId)"))
        assertTrue(play.contains(".getRegisterPendingIntent(options)"))
        assertTrue(play.contains(".setAttestationConveyancePreference(AttestationConveyancePreference.NONE)"))
        assertTrue(play.contains("credential.response as? AuthenticatorAttestationResponse ?: return null"))
        assertTrue(play.contains(".setChallenge(request.challenge)"))
        // shown only while the process is in the foreground, one at a time
        assertTrue(play.contains("isAtLeast(Lifecycle.State.STARTED)"))
        assertTrue(play.contains("oneAtATime.tryLock("))
        // a result is an assertion only for RESULT_OK with an assertion response and the credential's id
        val result = play.substringAfter("internal fun sidecarPresenceAssertionOf(").substringBefore("\n}\n")
        assertTrue(result.contains("resultCode != Activity.RESULT_OK"))
        assertTrue(result.contains("credential.response as? AuthenticatorAssertionResponse ?: return null"))
        assertTrue(result.contains("val keyId = credential.rawId ?: return null"))
        val manifest = moduleFile("src/play/AndroidManifest.xml").readText()
        val activity = manifest.substringAfter("android:name=\"com.bringyour.network.sidecar.SidecarPresenceActivity\"").substringBefore("/>")
        assertTrue(activity.contains("android:exported=\"false\""))
        assertTrue(activity.contains("android:excludeFromRecents=\"true\""))
        // the main manifest declares no such activity, so other flavors have none
        assertFalse(moduleFile("src/main/AndroidManifest.xml").readText().contains("SidecarPresenceActivity"))
        for (flavor in listOf("ungoogle", "solana_dapp", "ethos_dapp")) {
            val none = moduleFile("src/$flavor/java/com/bringyour/network/sidecar/SidecarPresenceAuthenticators.kt").readText()
            assertTrue(flavor, none.contains("SidecarPresenceAuthenticatorFactory { null }"))
            assertFalse(flavor, none.contains("Fido"))
            // its phone signs with a key of its own (owner decision 1154)
            assertTrue(flavor, none.contains("SidecarPresenceKeyHost? = phonePresenceKeyHost(context)"))
        }
        // and Play's can, where there is no passkey (owner decision 1455): the same key, and the same checks of it
        assertTrue(play.contains("SidecarPresenceKeyHost? = phonePresenceKeyHost(context)"))
        val page = moduleFile("src/main/java/com/bringyour/network/ui/settings/privacy/PrivacyPage.kt").readText()
        // it is made after the person's tap and yes, and nowhere else
        assertEquals(1, Regex("keyActions\\.add\\(\\)").findAll(page).count())
        assertTrue(page.contains("if (addingOwnKey && approvalKey?.canAdd == true && offer?.lock == true) {"))
    }

    @Test
    fun aPasskeysEndIsToldApart() {
        fun ended(making: () -> SidecarPresenceCreation?, proof: SidecarPresenceAssertion? = assertion()): PasskeyEnd {
            val platform = object : SidecarPresenceAuthenticator {
                override fun create(request: SidecarPresenceCreationRequest) = making()
                override fun assert(request: SidecarPresenceAssertionRequest) = proof
            }
            val enrollment = SidecarPresenceEnrollment(signing(platform, keys = NoRegisteredPresenceKeys), { true }) { base64(it.keyId) }
            if (enrollment.createCredential(message, keyId).isNotEmpty()) enrollment.proveCredential(keyId, messageBase64)
            return enrollment.end
        }
        val made = { SidecarPresenceCreation(keyId, byteArrayOf(1), byteArrayOf(2)) }
        assertEquals(PasskeyEnd.Made, ended(made))
        assertEquals(PasskeyEnd.Cancelled, ended(made, proof = null))
        assertEquals(PasskeyEnd.Cancelled, ended({ throw PasskeyNotMade(PasskeyEnd.Cancelled) }))
        assertEquals(PasskeyEnd.Impossible, ended({ throw PasskeyNotMade(PasskeyEnd.Impossible) }))
        assertEquals(PasskeyEnd.Impossible, ended({ throw IllegalStateException() }))
        assertEquals(PasskeyEnd.Impossible, ended({ null }))
        // a session that changed meanwhile makes none either
        assertEquals(PasskeyEnd.Impossible, SidecarPresenceEnrollment(signing(FakeAuthenticator { assertion() }), { false }) { "create" }.also {
            assertEquals("", it.createCredential(message, keyId))
        }.end)
    }

    @Test
    fun aPasskeyIsOfferedOnlyWhereThePlatformSaysThatItCan() {
        fun can(answer: () -> Boolean) = signing(object : SidecarPresenceAuthenticator {
            override fun canCreate() = answer()
            override fun assert(request: SidecarPresenceAssertionRequest): SidecarPresenceAssertion? = null
        }).canCreateCredential()
        assertTrue(can { true })
        assertFalse(can { false })
        assertFalse(can { throw IllegalStateException() })
        assertFalse(signing(FakeAuthenticator { assertion() }).canCreateCredential())
    }

    @Test
    fun aKeyOfThePhonesOwnIsNeverAWeakerOne() {
        // what only a phone can run: that each use asks, with no time in which an earlier yes counts, and that a key
        // kept in software alone is dropped. A device test runs the rest (PhonePresenceKeysDeviceTest)
        val chip = moduleFile("src/main/java/com/bringyour/network/sidecar/KeystorePresenceChip.kt").readText()
        assertTrue(chip.contains(".setUserAuthenticationRequired(true)"))
        assertTrue(chip.contains("setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)"))
        assertFalse(chip.contains("setUserAuthenticationValidityDurationSeconds"))
        assertTrue(chip.contains("return inside && info.isUserAuthenticationRequirementEnforcedBySecureHardware"))
        val create = chip.substringAfter("override fun create(").substringBefore("\n    }\n")
        assertTrue(create.contains("if (!isInHardware(pair.private))"))
        val prompt = moduleFile("src/main/java/com/bringyour/network/sidecar/PresencePrompt.kt").readText()
        assertTrue(prompt.contains("prompt.authenticate(info(asked.ask), BiometricPrompt.CryptoObject(asked.signature))"))
        val activity = moduleFile("src/main/AndroidManifest.xml").readText()
            .substringAfter("android:name=\".sidecar.PresencePromptActivity\"").substringBefore("/>")
        assertTrue(activity.contains("android:exported=\"false\""))
        assertTrue(activity.contains("android:excludeFromRecents=\"true\""))
    }

    @Test
    fun theHostUsesOnlyTrustedDefaultsAndLiveNativeRegistrations() {
        val host = moduleFile("src/main/java/com/bringyour/network/sidecar/SdkSidecarHost.kt").readText()
        val source = host.substringAfter("private val presenceSigners = SidecarPresenceSignerSource(").substringBefore("\n    )\n")
        assertTrue(source.contains("settings = SidecarPresenceSettings.default().copy(releaseOrigins = presenceReleaseOrigins()),"))
        assertTrue(source.contains("appOrigin = { appSigningOrigin(context) },"))
        assertTrue(source.contains("authenticators = sidecarPresenceAuthenticators(context),"))
        assertTrue(source.contains("keys = SidecarPresenceKeys(::registeredPresenceKeys),"))
        assertTrue(host.contains("opened.sidecar.registeredPresenceKeyIds("))
        assertTrue(host.contains("presenceSigners.releaseOrigin()?.takeIf { Sdk.presenceRegistrationOriginAllowed(it) } ?: return null"))
        assertTrue(host.contains("enrollment.observationCurrent && enrollment.verifiedForRead()"))
        assertTrue(source.contains("Sdk.presenceEvidenceFromWebAuthnAssertion(keyId, authenticatorData, clientDataJson, signature)"))
        assertTrue(host.contains("{ instance -> presenceSigners.signingFor(instance.orEmpty())?.let(::PlayPresenceSigner) },"))
        // Registration is separate from the standing signer.
        val signer = moduleFile("src/main/java/com/bringyour/network/sidecar/PlayPresenceSigner.kt").readText()
        assertTrue(signer.contains("override fun getAttestation(): String = \"\""))
    }

    @Test
    fun theAppHoldsNoCertificateOfItsOwn() {
        // the core's table (sidecar/protocol/bridge/signed_presence.go) is the one place, read through the sdk, whose
        // TestPresenceAndroidOrigins compares what this reads with the released certificates
        val signer = moduleFile("src/main/java/com/bringyour/network/sidecar/PlayPresenceSigner.kt").readText()
        assertTrue(signer.contains("val origins = Sdk.presenceAndroidOrigins()"))
        val origin = Regex("apk-key-hash:[A-Za-z0-9_-]{43}")
        val fingerprint = Regex("(?i)\\b[0-9a-f]{2}(:[0-9a-f]{2}){31}\\b")
        val sources = moduleFile("src/main/AndroidManifest.xml").parentFile!!.parentFile!!.listFiles()!!
            .filter { it.isDirectory && !it.name.lowercase().contains("test") }
            .flatMap { it.walkTopDown().filter { file -> file.extension in listOf("kt", "java", "xml") }.toList() }
        assertTrue(100 < sources.size)
        for (file in sources) {
            val text = file.readText()
            assertFalse(file.path, origin.containsMatchIn(text) || fingerprint.containsMatchIn(text))
        }
    }

    @Test
    fun aStagedCredentialCanOnlyProveItsOwnRegistrationOnce() {
        var creates = 0
        var gets = 0
        val challenge = ByteArray(32) { it.toByte() }
        val handle = ByteArray(32) { (it + 1).toByte() }
        val platform = object : SidecarPresenceAuthenticator {
            override fun create(request: SidecarPresenceCreationRequest): SidecarPresenceCreation {
                creates++
                assertEquals("ur.io", request.rpId)
                assertArrayEquals(challenge, request.challenge)
                assertArrayEquals(handle, request.userHandle)
                return SidecarPresenceCreation(keyId, byteArrayOf(1), byteArrayOf(2))
            }

            override fun assert(request: SidecarPresenceAssertionRequest): SidecarPresenceAssertion {
                gets++
                assertArrayEquals(keyId, request.allowedKeyIds.single())
                assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(message), request.challenge)
                return assertion()
            }
        }
        val signer = signing(platform, keys = NoRegisteredPresenceKeys)
        val callback = SidecarPresenceEnrollment(signer, { true }) { base64(it.keyId) }
        assertEquals("", callback.proveCredential(keyId, messageBase64))
        assertEquals(base64(keyId), callback.createCredential(challenge, handle))
        assertEquals("", callback.createCredential(challenge, handle))
        assertEquals("", signer.signWithPresence(messageBase64))
        assertEquals("ZXZpZGVuY2U=", callback.proveCredential(keyId, messageBase64))
        assertEquals("", callback.proveCredential(keyId, messageBase64))
        assertEquals("", signer.signWithPresence(messageBase64))
        assertEquals(1, creates)
        assertEquals(1, gets)
    }

    @Test
    fun aRefusedOrStaleCeremonyCannotRegisterOrAuthorizeAnything() {
        var current = true
        var gets = 0
        val platform = object : SidecarPresenceAuthenticator {
            override fun create(request: SidecarPresenceCreationRequest) =
                SidecarPresenceCreation(keyId, byteArrayOf(1), byteArrayOf(2))

            override fun assert(request: SidecarPresenceAssertionRequest): SidecarPresenceAssertion {
                gets++
                current = false
                return assertion()
            }
        }
        val signer = signing(platform, keys = { if (current) listOf(keyId) else emptyList() })
        fun staged() = SidecarPresenceEnrollment(signer, { current }) { base64(it.keyId) }.also {
            assertEquals(base64(keyId), it.createCredential(message, keyId))
        }
        val wrongKey = staged()
        assertEquals("", wrongKey.proveCredential(otherKeyId, messageBase64))
        assertEquals("", wrongKey.proveCredential(keyId, messageBase64))
        val stale = staged()
        current = false
        assertEquals("", stale.proveCredential(keyId, messageBase64))
        assertEquals(0, gets)
        current = true
        assertEquals("", staged().proveCredential(keyId, messageBase64))
        assertEquals(1, gets)
        current = true
        assertEquals("", signer.signWithPresence(messageBase64))
        assertEquals(2, gets)
        val noCreate = SidecarPresenceEnrollment(signing(FakeAuthenticator { assertion() }), { true }) { "create" }
        assertEquals("", noCreate.createCredential(message, keyId))
        assertEquals("", noCreate.proveCredential(keyId, messageBase64))
    }
}

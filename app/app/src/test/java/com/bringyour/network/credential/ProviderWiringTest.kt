package com.bringyour.network.credential

import com.bringyour.network.ui.burner.tools.BurnerStoreCandidate
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Platform wiring a host JVM cannot exercise. Runtime behavior is covered by the fake authenticator and book. */
class ProviderWiringTest {
    private val root = listOf("", "app/", "app/app/").map { File(it + "src/main") }.first { it.isDirectory }
    private fun source(name: String) = File(root, "java/com/bringyour/network/$name.kt").readText()

    @Test
    fun theSystemControlsTheServiceAndOnlyThePrivateActivityReadsTheRequest() {
        val manifest = File(root, "AndroidManifest.xml").readText()
        val service = manifest.substringAfter(".credential.BurnerCredentialService").substringBefore("</service>")
        assertTrue(service.contains("android:enabled=\"false\""))
        assertTrue(service.contains("android.permission.BIND_CREDENTIAL_PROVIDER_SERVICE"))
        assertTrue(service.contains("android.service.credentials.CredentialProviderService"))
        assertTrue(service.contains("@xml/burner_credentials"))
        assertTrue(File(root, "res/xml/burner_credentials.xml").readText().contains("androidx.credentials.TYPE_PUBLIC_KEY_CREDENTIAL"))
        for (activity in listOf(".credential.BurnerCredentialActivity", ".ui.burner.tools.BurnerSetupActivity")) {
            assertTrue(manifest.substringAfter(activity).substringBefore("/>").contains("android:exported=\"false\""))
        }
        val switch = source("autofill/AutofillServiceSwitch")
        assertTrue(switch.contains("Build.VERSION.SDK_INT >= 34"))
        assertTrue(switch.contains("BurnerCredentialService::class.java"))
        val chooser = source("credential/BurnerCredentialService")
        assertTrue(chooser.contains("PendingIntent.FLAG_ONE_SHOT"))
        assertTrue(chooser.contains("gate.open.value"))
        assertFalse(chooser.contains("SidecarMailBook"))
        val provider = source("credential/BurnerCredentialActivity")
        assertTrue(provider.contains("caller.getOrigin(privileged)"))
        assertTrue(provider.contains("BIOMETRIC_STRONG or DEVICE_CREDENTIAL"))
        assertTrue(provider.contains("onAuthenticationSucceeded"))
        assertTrue(provider.contains("SidecarFillActivity"))
        assertFalse(provider.contains("Log."))
    }

    /** Which site has approval keys is the sdk's to say (SidecarPasskeyApproves). */
    @Test
    fun anApprovalKeyIsNeitherOfferedNorAskedFor() {
        val service = source("credential/BurnerCredentialService")
        assertTrue(service.contains("!approves(false, option.requestJson)"))
        assertTrue(service.contains("!approves(true, request.requestJson)"))
        assertTrue(service.contains("Sdk::sidecarPasskeyApproves"))
        val window = source("credential/ProviderWindow")
        val refusal = window.indexOf("Sdk.sidecarPasskeyApproves(passkey.rp)")
        assertTrue(refusal in 0 until window.indexOf("host.beginFill("))
        assertTrue(window.contains("R.string.fill_passkey_approval"))
    }

    @Test
    fun aColdSessionIsMailOnlyBoundedByTheGrantAndSeparateFromSetup() {
        val host = source("sidecar/SdkSidecarHost")
        // the sdk's host opens it with mail alone, and paused until its grant (sidecar_app_host_test.go)
        assertTrue(host.contains("tell { setWindow(Sdk.SidecarAppWindowFill, budgetMillis) }"))
        assertTrue(host.contains("tell { setWindow(Sdk.SidecarAppWindowFill, 0) }"))
        val window = source("sidecar/SidecarFillWindow")
        assertTrue(window.contains("if (activity !is SidecarFillActivity) foreground()"))
        assertTrue(window.contains("SystemClock.elapsedRealtime() < until"))
        val provider = source("credential/ProviderWindow")
        assertTrue(provider.contains("onDispose { active?.close() }"))
        assertTrue(provider.contains("grant.close()"))
        assertTrue(provider.contains("AutofillAppLink.LINKED"))
        assertFalse(provider.contains("setMailStoreReceiver("))
        val setup = source("ui/burner/tools/BurnerSetupActivity")
        assertFalse(setup.contains("SidecarFillActivity"))
        assertTrue(setup.contains("onChooseStore = burnerStoreAction()"))
        assertTrue(setup.contains("enrollment.verifiedForRead()"))
        assertTrue(setup.contains("storage.setMailStoreReceiver(Sdk.parseId(candidate.id), callback)"))
    }

    @Test
    fun storeCandidatesRequireAValidSpecificTargetAndPositiveSpace() {
        val id = "97357101-d04b-43d0-a997-11c799c97dd6"
        fun candidate(target: String, free: Long) = BurnerStoreCandidate.parse(
            """{"sidecar_id":"$target","name":"test-computer","free_bytes":$free}""",
        )
        assertNotNull(candidate(id, 1024))
        assertEquals(id, candidate(id, 1024)?.id)
        assertEquals(id, candidate(id.replace("-", "").uppercase(), 1024)?.id)
        assertNull(candidate(id.replaceFirst("-", ""), 1024))
        assertNull(candidate("0".repeat(32), 12))
        assertNull(candidate(id, 0))
        assertNull(candidate(id, -1))
        assertNull(candidate("not-an-id", 12))
        assertNull(candidate("00000000-0000-0000-0000-000000000000", 12))
        assertNull(BurnerStoreCandidate.parse("{}"))
    }
}

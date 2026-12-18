package com.bringyour.network.credential

import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.annotation.RequiresApi
import androidx.credentials.CreatePublicKeyCredentialRequest
import androidx.credentials.CreatePublicKeyCredentialResponse
import androidx.credentials.GetCredentialResponse
import androidx.credentials.GetPublicKeyCredentialOption
import androidx.credentials.PublicKeyCredential
import androidx.credentials.provider.CallingAppInfo
import androidx.credentials.provider.PendingIntentHandler
import com.bringyour.network.R
import com.bringyour.network.autofill.AutofillRequester
import com.bringyour.network.autofill.AutofillSettings
import com.bringyour.network.autofill.EXTRA_BURNER_FILL_GENERATION
import com.bringyour.network.autofill.autofillAppSettings
import com.bringyour.network.sidecar.SdkSidecarHost
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.network.sidecar.SidecarFillActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.suspendCancellableCoroutine
import java.security.MessageDigest
import javax.inject.Inject
import kotlin.coroutines.resume

/** A single provider operation, without restoring or replaying its authentication after recreation. */
@RequiresApi(34)
@AndroidEntryPoint
class BurnerCredentialActivity : ComponentActivity(), SidecarFillActivity {
    @Inject lateinit var host: SdkSidecarHost
    @Inject lateinit var gate: SidecarAppGate

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        if (savedInstanceState != null || !gate.open.value) {
            finish()
            return
        }
        val generation = runCatching { intent.getStringExtra(EXTRA_BURNER_FILL_GENERATION) }.getOrNull()
        if (generation == null || host.fillSignIn()?.acceptsFill(generation) != true) {
            finish()
            return
        }
        val settings = autofillAppSettings(this)
        val request = runCatching { request(settings) }.getOrNull()
        if (request == null) {
            finish()
            return
        }
        showProvider(
            host = host,
            generation = generation,
            settings = settings,
            browserSite = request.rp,
            requester = request.native,
            passkey = request,
            verifyPerson = { verify(request.rp) },
            onPasskey = { response ->
                check(gate.open.value)
                val result = Intent()
                if (request.create) {
                    PendingIntentHandler.setCreateCredentialResponse(result, CreatePublicKeyCredentialResponse(response))
                } else {
                    PendingIntentHandler.setGetCredentialResponse(result, GetCredentialResponse(PublicKeyCredential(response)))
                }
                setResult(RESULT_OK, result)
            },
        )
    }

    private fun request(settings: AutofillSettings): PasskeyRequest {
        val caller: CallingAppInfo
        val json: String
        val hash: ByteArray?
        when (intent.action) {
            CREATE -> {
                val request = requireNotNull(PendingIntentHandler.retrieveProviderCreateCredentialRequest(intent))
                caller = request.callingAppInfo
                val key = request.callingRequest as CreatePublicKeyCredentialRequest
                json = key.requestJson
                hash = key.clientDataHash
            }
            GET -> {
                val request = requireNotNull(PendingIntentHandler.retrieveProviderGetCredentialRequest(intent))
                caller = request.callingAppInfo
                val key = request.credentialOptions.single() as GetPublicKeyCredentialOption
                json = key.requestJson
                hash = key.clientDataHash
            }
            else -> error("unknown provider request")
        }
        require(caller.packageName != packageName)
        val signers = caller.signingInfo.apkContentsSigners.map { signer ->
            MessageDigest.getInstance("SHA-256").digest(signer.toByteArray())
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        }
        val privileged = resources.openRawResource(R.raw.autofill_privileged_browsers).use { it.readBytes().decodeToString() }
        // getOrigin refuses a forged privileged request. PasskeyRequest
        // additionally requires all signing certificates in the pinned release list.
        return PasskeyRequest.parse(
            intent.action == CREATE, json, AutofillRequester(caller.packageName, signers),
            caller.getOrigin(privileged), hash, settings,
        )
    }

    /** Only the platform's successful result permits the SDK's user_verified bit. */
    private suspend fun verify(site: String): Boolean = suspendCancellableCoroutine { answer ->
        val cancellation = CancellationSignal()
        answer.invokeOnCancellation { cancellation.cancel() }
        val prompt = BiometricPrompt.Builder(this)
            .setTitle(getString(R.string.burner_provider_verify))
            .setSubtitle(site)
            .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
            .build()
        prompt.authenticate(cancellation, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (answer.isActive) answer.resume(true)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (answer.isActive) answer.resume(false)
            }
        })
    }

    companion object {
        const val CREATE = "com.bringyour.network.credential.CREATE"
        const val GET = "com.bringyour.network.credential.GET"
    }
}

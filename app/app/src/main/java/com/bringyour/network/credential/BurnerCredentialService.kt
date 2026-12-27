package com.bringyour.network.credential

import android.app.PendingIntent
import android.content.Intent
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import androidx.credentials.exceptions.ClearCredentialException
import androidx.credentials.exceptions.CreateCredentialException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.provider.BeginCreateCredentialRequest
import androidx.credentials.provider.BeginCreateCredentialResponse
import androidx.credentials.provider.BeginCreatePublicKeyCredentialRequest
import androidx.credentials.provider.BeginGetCredentialRequest
import androidx.credentials.provider.BeginGetCredentialResponse
import androidx.credentials.provider.BeginGetPublicKeyCredentialOption
import androidx.credentials.provider.CreateEntry
import androidx.credentials.provider.CredentialProviderService
import androidx.credentials.provider.ProviderClearCredentialStateRequest
import androidx.credentials.provider.PublicKeyCredentialEntry
import com.bringyour.network.R
import com.bringyour.network.autofill.AutofillSettings
import com.bringyour.network.autofill.EXTRA_BURNER_FILL_GENERATION
import com.bringyour.network.autofill.awaitAutofillAvailability
import com.bringyour.network.sidecar.SdkSidecarHost
import com.bringyour.network.sidecar.SidecarAppGate
import com.bringyour.sdk.Sdk
import dagger.hilt.android.AndroidEntryPoint
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The system chooser gets a single generic entry, with no account data. Only
 * the private activity opened by the person's choice can read the book.
 */
@RequiresApi(34)
@AndroidEntryPoint
class BurnerCredentialService : CredentialProviderService() {
    @Inject lateinit var gate: SidecarAppGate

    @Inject lateinit var host: SdkSidecarHost
    private val chooser = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onDestroy() {
        chooser.cancel()
        super.onDestroy()
    }

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>,
    ) {
        val signIn = host.fillSignIn()
        chooser.launch {
            val allowed = signIn != null && awaitAutofillAvailability(
                gate.open, { signIn.current }, { cancellationSignal.isCanceled }, AutofillSettings.default(),
            )
            val response = BeginGetCredentialResponse.Builder()
            val option = request.beginGetCredentialOptions.filterIsInstance<BeginGetPublicKeyCredentialOption>().singleOrNull()
            if (allowed && signIn != null && gate.open.value && option != null && !approves(false, option.requestJson) && !cancellationSignal.isCanceled) {
                response.addCredentialEntry(
                    PublicKeyCredentialEntry.Builder(
                        this@BurnerCredentialService,
                        getString(R.string.tab_burner),
                        pendingIntent(BurnerCredentialActivity.GET, signIn.fillGeneration),
                        option,
                    ).build(),
                )
            }
            if (!cancellationSignal.isCanceled) {
                callback.onResult(
                    if (signIn?.current == true && gate.open.value) response.build()
                    else BeginGetCredentialResponse.Builder().build(),
                )
            }
        }
    }

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>,
    ) {
        val signIn = host.fillSignIn()
        chooser.launch {
            val allowed = signIn != null && awaitAutofillAvailability(
                gate.open, { signIn.current }, { cancellationSignal.isCanceled }, AutofillSettings.default(),
            )
            val response = BeginCreateCredentialResponse.Builder()
            if (allowed && signIn != null && gate.open.value && request is BeginCreatePublicKeyCredentialRequest &&
                !approves(true, request.requestJson) && !cancellationSignal.isCanceled
            ) {
                response.addCreateEntry(
                    CreateEntry.Builder(
                        getString(R.string.tab_burner),
                        pendingIntent(BurnerCredentialActivity.CREATE, signIn.fillGeneration),
                    ).build(),
                )
            }
            if (!cancellationSignal.isCanceled) {
                callback.onResult(
                    if (signIn?.current == true && gate.open.value) response.build()
                    else BeginCreateCredentialResponse.Builder().build(),
                )
            }
        }
    }

    override fun onClearCredentialStateRequest(
        request: ProviderClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void?, ClearCredentialException>,
    ) {
        // No credential or sign-in state is cached by this service.
        callback.onResult(null)
    }

    // An approval key of ur.io's stays with the phone's own unlock, so Burner isn't among the places for it.
    private fun approves(create: Boolean, json: String): Boolean =
        PasskeyRequest.siteOf(create, json, AutofillSettings.default())?.let(Sdk::sidecarPasskeyApproves) ?: false

    // Android adds the provider request. Fix the component and action here,
    // and never share an intent between two callers or use one twice.
    private fun pendingIntent(operation: String, generation: String): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, BurnerCredentialActivity::class.java).apply {
            action = operation
            putExtra(EXTRA_BURNER_FILL_GENERATION, generation)
            identifier = UUID.randomUUID().toString()
        },
        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_ONE_SHOT,
    )
}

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
import com.bringyour.network.sidecar.SidecarAppGate
import dagger.hilt.android.AndroidEntryPoint
import java.util.UUID
import javax.inject.Inject

/**
 * The system chooser gets a single generic entry, with no account data. Only
 * the private activity opened by the person's choice can read the book.
 */
@RequiresApi(34)
@AndroidEntryPoint
class BurnerCredentialService : CredentialProviderService() {
    @Inject lateinit var gate: SidecarAppGate

    override fun onBeginGetCredentialRequest(
        request: BeginGetCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginGetCredentialResponse, GetCredentialException>,
    ) {
        val response = BeginGetCredentialResponse.Builder()
        val option = request.beginGetCredentialOptions.filterIsInstance<BeginGetPublicKeyCredentialOption>().singleOrNull()
        if (gate.open.value && option != null && !cancellationSignal.isCanceled) {
            response.addCredentialEntry(
                PublicKeyCredentialEntry.Builder(
                    this, getString(R.string.tab_burner), launch(BurnerCredentialActivity.GET), option,
                ).build(),
            )
        }
        callback.onResult(response.build())
    }

    override fun onBeginCreateCredentialRequest(
        request: BeginCreateCredentialRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<BeginCreateCredentialResponse, CreateCredentialException>,
    ) {
        val response = BeginCreateCredentialResponse.Builder()
        if (gate.open.value && request is BeginCreatePublicKeyCredentialRequest && !cancellationSignal.isCanceled) {
            response.addCreateEntry(
                CreateEntry.Builder(getString(R.string.tab_burner), launch(BurnerCredentialActivity.CREATE)).build(),
            )
        }
        callback.onResult(response.build())
    }

    override fun onClearCredentialStateRequest(
        request: ProviderClearCredentialStateRequest,
        cancellationSignal: CancellationSignal,
        callback: OutcomeReceiver<Void?, ClearCredentialException>,
    ) {
        // No credential or sign-in state is cached by this service.
        callback.onResult(null)
    }

    // Android adds the provider request. Fix the component and action here,
    // and never share an intent between two callers or use one twice.
    private fun launch(operation: String): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, BurnerCredentialActivity::class.java).apply {
            action = operation
            identifier = UUID.randomUUID().toString()
        },
        PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_ONE_SHOT,
    )
}

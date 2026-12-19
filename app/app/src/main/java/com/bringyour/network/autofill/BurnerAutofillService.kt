package com.bringyour.network.autofill

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.util.Log
import android.widget.RemoteViews
import com.bringyour.network.R
import com.bringyour.network.sidecar.SdkSidecarHost
import com.bringyour.network.sidecar.SidecarAppGate
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Burner as Android's autofill service (B8; DESIGN-UI.md Q-UI-10; the
 * answer to question android-ui-plan-autofill-window, QD-1705), for
 * passwords and one-time codes on a site's sign-in form. The component is
 * enabled only while the sidecar gate is open (AutofillServiceSwitch), and
 * answers nothing while it is closed.
 *
 * A request reads no vault. It reads the window's form, checks who asked
 * (checkAutofillSite: a verified https page in a trusted browser, or a
 * native app the platform names with its signers; nothing for any other
 * browser), and offers one entry, Fill with Burner, whose authentication is
 * [BurnerAutofillActivity]. Picking it is the person's act: the app opens
 * for that one request, opens its Sidecar as any foreground does (owner
 * decision 197), reads the matching login (for a native app, only once the
 * picked login's site has named the app, QD-1828) and hands its values back
 * for this form's fields alone, then closes. So no account name, password
 * or code reaches the platform's chooser or an app the fill has not tied to
 * a site, and nothing of the vault stays with Android.
 *
 * Sign-up makes a login only after explicit confirmation in the private
 * activity. No SaveInfo is set. Android 14 passkeys use BurnerCredentialService.
 */
@AndroidEntryPoint
class BurnerAutofillService : AutofillService() {
    @Inject
    lateinit var gate: SidecarAppGate

    @Inject lateinit var host: SdkSidecarHost
    private val chooser = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onDestroy() {
        chooser.cancel()
        super.onDestroy()
    }

    private val settings by lazy { autofillAppSettings(this) }

    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback,
    ) {
        val signIn = host.fillSignIn()
        chooser.launch {
            val response = try {
                if (signIn != null && awaitAutofillAvailability(
                        gate.open, { signIn.current }, { cancellationSignal.isCanceled }, settings,
                    )
                ) respond(request, signIn.fillGeneration) else null
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (e: Throwable) {
                // No form details, site or error message reach the log.
                Log.i(TAG, "[autofill]no answer: ${e.javaClass.simpleName}")
                null
            }
            if (!cancellationSignal.isCanceled) {
                callback.onSuccess(response.takeIf { gate.open.value && signIn?.current == true })
            }
        }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        // never asked: no response sets SaveInfo
        callback.onSuccess()
    }

    private fun respond(request: FillRequest, generation: String): FillResponse? {
        if (!gate.open.value) {
            return null
        }
        val structure = request.fillContexts.lastOrNull()?.structure ?: return null
        val parse = parseAutofillForm(autofillNodesOf(structure, settings), settings)
        val requester = autofillRequesterOf(packageManager, structure.activityComponent.packageName)
        val check = checkAutofillSite(parse, requester, packageName, settings)
        if (check is AutofillSiteCheck.Refused) {
            return null
        }
        val form = (parse as AutofillParse.Form).form
        val intent = Intent(this, BurnerAutofillActivity::class.java)
            .putExtra(EXTRA_BURNER_FILL_GENERATION, generation)
        val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        // the platform adds the structure to the intent: it must stay mutable
        val pending = PendingIntent.getActivity(
            this,
            request.id,
            intent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_ONE_SHOT or mutable,
        )
        val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
            setTextViewText(android.R.id.text1, getString(R.string.burner_autofill_fill))
        }
        @Suppress("DEPRECATION")
        val dataset = Dataset.Builder(presentation).apply {
            form.fields.forEach { field -> setValue(field.id, null) }
            setAuthentication(pending.intentSender)
        }.build()
        return FillResponse.Builder().addDataset(dataset).build()
    }

    private companion object {
        const val TAG = "BurnerAutofillService"
    }
}

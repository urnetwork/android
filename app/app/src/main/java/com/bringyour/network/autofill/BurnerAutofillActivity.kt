package com.bringyour.network.autofill

import android.app.assist.AssistStructure
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.autofill.Dataset
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import com.bringyour.network.R
import com.bringyour.network.credential.showProvider
import com.bringyour.network.sidecar.SdkSidecarHost
import com.bringyour.network.sidecar.SidecarFillActivity
import com.bringyour.network.ui.theme.URNetworkTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * The authentication of BurnerAutofillService's Fill with Burner: Android
 * starts it when the person picks that entry, with the form's window in its
 * intent. It checks the request again from that window, exactly as the
 * service did, fills [AutofillFillModel]'s values into this form's fields
 * alone, and returns them as the dataset Android fills; anything else
 * returns nothing. For a native app the values come only once the picked
 * login's site has named the app (QD-1828). The fill alone holds a cold
 * Sidecar open when no app session is running (QD-1705).
 */
@AndroidEntryPoint
class BurnerAutofillActivity : ComponentActivity(), SidecarFillActivity {
    @Inject lateinit var host: SdkSidecarHost
    private val viewModel: AutofillFillViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val generation = runCatching { intent.getStringExtra(EXTRA_BURNER_FILL_GENERATION) }.getOrNull()
        if (generation == null || host.fillSignIn()?.acceptsFill(generation) != true) {
            finish()
            return
        }
        val settings = autofillAppSettings(this)
        val structure = assistStructureOf(intent)
        if (structure == null) {
            finish()
            return
        }
        val parse = parseAutofillForm(autofillNodesOf(structure, settings), settings)
        val requester = autofillRequesterOf(packageManager, structure.activityComponent.packageName)
        val check = checkAutofillSite(parse, requester, packageName, settings)
        val target: AutofillTarget = when (check) {
            is AutofillSiteCheck.Verified -> check
            is AutofillSiteCheck.App -> check
            is AutofillSiteCheck.Refused -> {
                finish()
                return
            }
        }
        if (parse !is AutofillParse.Form) {
            finish()
            return
        }
        val form = parse.form
        if (form.signUp) {
            if (savedInstanceState != null) {
                finish()
                return
            }
            showProvider(
                host = host,
                generation = generation,
                settings = settings,
                browserSite = (target as? AutofillSiteCheck.Verified)?.site?.host,
                requester = (target as? AutofillSiteCheck.App)?.requester,
                passkey = null,
                onPassword = { fill -> deliver(form, fill) },
            )
            return
        }
        viewModel.start(target, form.roles, settings, generation)
        val model = viewModel.model
        if (model == null) {
            finish()
            return
        }
        setContent {
            URNetworkTheme {
                val ui = model.ui
                LaunchedEffect(ui) {
                    when (ui) {
                        is AutofillFillUi.Filled -> {
                            if (viewModel.canDeliver(ui)) deliver(form, ui.fill)
                            model.delivered()
                            finish()
                        }
                        AutofillFillUi.Ended -> finish()
                        else -> Unit
                    }
                }
                AutofillFillScreen(
                    // a site's host, or the app's package name as Android names it (never its label, which it writes itself)
                    asking = when (target) {
                        is AutofillSiteCheck.Verified -> AutofillAsking.Site(target.site.host)
                        is AutofillSiteCheck.App -> AutofillAsking.App(target.requester.packageName)
                    },
                    ui = ui,
                    onChoose = model::choose,
                    onSearch = model::search,
                    onMore = model::more,
                    onRetry = model::retry,
                    onCancel = model::cancel,
                )
            }
        }
    }

    // the chosen login's values for this form's fields, as the dataset Android fills
    private fun deliver(form: AutofillForm<AutofillId>, fill: AutofillFill) {
        val values = autofillValues(form, fill)
        if (values.isEmpty()) {
            return
        }
        val presentation = RemoteViews(packageName, android.R.layout.simple_list_item_1).apply {
            setTextViewText(android.R.id.text1, getString(R.string.burner_autofill_fill))
        }
        @Suppress("DEPRECATION")
        val dataset = Dataset.Builder(presentation).apply {
            values.forEach { (id, value) -> setValue(id, AutofillValue.forText(value)) }
        }.build()
        setResult(RESULT_OK, Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset))
    }

    private fun assistStructureOf(intent: Intent): AssistStructure? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(AutofillManager.EXTRA_ASSIST_STRUCTURE, AssistStructure::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra<AssistStructure>(AutofillManager.EXTRA_ASSIST_STRUCTURE)
        }
    }.getOrNull()
}

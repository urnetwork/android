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
import com.bringyour.network.ui.theme.URNetworkTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * The authentication of BurnerAutofillService's Fill with Burner: Android
 * starts it when the person picks that entry, with the form's window in its
 * intent. It checks the request again from that window, exactly as the
 * service did, fills [AutofillFillModel]'s values into this form's fields
 * alone, and returns them as the dataset Android fills; anything else
 * returns nothing. While it shows the app is open, so the app's Sidecar
 * runs, and it closes as the activity ends (owner decision 197, QD-1705).
 */
@AndroidEntryPoint
class BurnerAutofillActivity : ComponentActivity() {
    private val viewModel: AutofillFillViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val settings = autofillAppSettings(this)
        val structure = assistStructureOf(intent)
        if (structure == null) {
            finish()
            return
        }
        val parse = parseAutofillForm(autofillNodesOf(structure, settings), settings)
        val requester = autofillRequesterOf(packageManager, structure.activityComponent.packageName)
        val check = checkAutofillSite(parse, requester, packageName, settings)
        if (check !is AutofillSiteCheck.Verified || parse !is AutofillParse.Form) {
            finish()
            return
        }
        val form = parse.form
        viewModel.start(check.site, form.roles, settings)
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
                            deliver(form, ui.fill)
                            model.delivered()
                            finish()
                        }
                        AutofillFillUi.Ended -> finish()
                        else -> Unit
                    }
                }
                AutofillFillScreen(
                    site = check.site.host,
                    ui = ui,
                    onChoose = model::choose,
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

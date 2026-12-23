package com.bringyour.network.ui.account.team

import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.kit.KitAction
import com.bringyour.network.ui.kit.KitButton
import com.bringyour.network.ui.kit.KitChoice
import com.bringyour.network.ui.kit.KitNote
import com.bringyour.network.ui.kit.KitOption
import com.bringyour.network.ui.kit.KitSpace
import com.bringyour.network.ui.kit.KitType
import com.bringyour.network.ui.kit.KitWeight
import com.bringyour.network.ui.theme.TextPrimary
import java.text.NumberFormat
import java.util.Currency

private data class TeamPlanPrices(val monthlyUsd: Int, val yearlyUsd: Int) {
    companion object {
        fun default() = TeamPlanPrices(monthlyUsd = 10, yearlyUsd = 80)
    }
}

/** What a network of the person's own becomes with the Team plan (A4). Nothing sells it yet. */
@Composable
internal fun TeamPlanInformation() {
    var yearly by remember { mutableStateOf(false) }
    val locale = LocalConfiguration.current.locales[0]
    val periods = remember(locale) {
        val units = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.WIDE)
        listOf(
            KitOption(false, units.format(Measure(1, MeasureUnit.MONTH))),
            KitOption(true, units.format(Measure(1, MeasureUnit.YEAR))),
        )
    }
    val price = remember(yearly, locale) {
        val prices = TeamPlanPrices.default()
        NumberFormat.getCurrencyInstance(locale).apply {
            currency = Currency.getInstance("USD")
            minimumFractionDigits = 0
            maximumFractionDigits = 0
        }.format(if (yearly) prices.yearlyUsd else prices.monthlyUsd)
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(KitSpace.l)) {
        KitChoice(periods, yearly, onSelect = { yearly = it })
        Text(
            stringResource(if (yearly) R.string.plan_price_per_year else R.string.plan_price_per_month, price),
            style = KitType.figure,
            color = TextPrimary,
        )
        Text(stringResource(R.string.team_create_features), style = KitType.body, color = TextPrimary)
        KitNote(stringResource(R.string.team_create_continuity))
        KitNote(stringResource(R.string.team_create_storage))
        KitNote(stringResource(R.string.team_create_credit))
        KitNote(stringResource(R.string.team_create_seats))
        KitButton(
            KitAction(stringResource(R.string.team_create_upgrade), enabled = false, onClick = {}),
            KitWeight.Primary,
            fill = true,
        )
        KitNote(stringResource(R.string.coming_soon))
    }
}

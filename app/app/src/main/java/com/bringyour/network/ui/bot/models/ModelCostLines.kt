package com.bringyour.network.ui.bot.models

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import com.bringyour.network.R
import com.bringyour.network.ui.bot.BotModelSwitch
import com.bringyour.network.ui.kit.KitGroup
import com.bringyour.network.ui.kit.KitMoney
import com.bringyour.network.ui.kit.KitRow
import com.bringyour.network.ui.kit.KitSectionTitle
import com.bringyour.network.ui.kit.kitMoney
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

/** How much of each model's input this month was read back from its cache. A model with no input has no line. */
@Composable
internal fun ModelCacheLines(models: List<ModelCacheShare>) {
    val locale = LocalConfiguration.current.locales[0]
    val lines = models.mapNotNull { model -> modelCacheShare(model, locale)?.let { model to it } }
    if (lines.isEmpty()) return
    KitSectionTitle(stringResource(R.string.compute_window_month))
    KitGroup {
        lines.forEach { (model, share) ->
            KitRow(
                title = model.model,
                supporting = stringResource(R.string.compute_tier_cache, share, NumberFormat.getIntegerInstance(locale).format(model.writes)),
            )
        }
    }
}

/** The share of the input that was cached, over all of the window's input; null where there is none to say. */
internal fun modelCacheShare(model: ModelCacheShare, locale: Locale): String? {
    if (model.input <= 0 || model.cached !in 0..model.input || model.writes < 0) return null
    val share = BigDecimal.valueOf(model.cached).divide(BigDecimal.valueOf(model.input), 4, RoundingMode.DOWN)
    return NumberFormat.getPercentInstance(locale).apply { maximumFractionDigits = 2 }.format(share)
}

/** What a change of an agent's model costs once: the new model reads the whole context, and the old one's cache is lost. */
@Composable
internal fun ModelSwitchCost(cost: BotModelSwitch) {
    val locale = LocalConfiguration.current.locales[0]
    KitGroup {
        KitRow(
            title = cost.from + " → " + cost.to,
            supporting = stringResource(
                R.string.compute_tier_switch,
                NumberFormat.getIntegerInstance(locale).format(cost.tokens),
                kitMoney(cost.write, KitMoney.Exact, locale),
                kitMoney(cost.read, KitMoney.Exact, locale),
                NumberFormat.getPercentInstance(locale).format(BigDecimal.valueOf(cost.cached.toLong(), 2)),
            ),
        )
    }
}

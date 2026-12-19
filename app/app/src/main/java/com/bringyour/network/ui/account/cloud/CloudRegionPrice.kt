package com.bringyour.network.ui.account.cloud

import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** CL5 only. The selected size and disk carry no request to plan or create. */
internal data class RegionChoice(val kind: CloudKind, val shape: String, val diskGiB: Long) {
    fun valid() = kind != CloudKind.INDEXER && shape in setOf("cpu-2", "cpu-4", "cpu-8") &&
        diskGiB in 10L..16_384L
}

/** The same choices the wizard just priced. No SDK-provided copy reaches the screen unchecked. */
@Serializable
internal data class CloudRegionPrice(
    val region: String,
    @SerialName("hour_nano_usd") val price: Long,
    @SerialName("round_trip_micros") val micros: Long,
    val label: String,
    val holder: String,
    val disclosure: String,
    val preferred: Boolean,
) {
    fun summary(locale: Locale): String {
        val usd = NumberFormat.getCurrencyInstance(locale).apply {
            currency = Currency.getInstance("USD")
            maximumFractionDigits = 9
        }
        val time = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 3 }
        return listOf(region, usd.format(BigDecimal.valueOf(price, 9)) + "/h", time.format(BigDecimal.valueOf(micros, 3)) + " ms")
            .joinToString(" · ")
    }
}

/** AWS permits only the two enclave regions. The price order, the complete set and the exact
 * recommendation must all agree with this visit, including when every region was too slow. */
internal fun cloudRegionPrices(text: String?, offered: List<String>): List<CloudRegionPrice>? {
    if (text == null || offered.isEmpty() || offered.size != offered.toSet().size ||
        !setOf("us-east-2", "eu-west-1").containsAll(offered)
    ) return null
    val rows = try {
        Json.decodeFromString<List<CloudRegionPrice>>(text)
    } catch (_: IllegalArgumentException) {
        return null
    }
    if (rows.size != offered.size || rows.map { it.region }.toSet() != offered.toSet() ||
        rows.zipWithNext().any { (earlier, later) -> earlier.price > later.price }
    ) return null
    val preferred = rows.firstOrNull { it.micros <= 50_000 }
    if (rows.any {
            it.label != "AP" || it.holder != "AWS" || it.price <= 0 || it.micros <= 0 ||
                it.preferred != (it === preferred) ||
                it.disclosure != "AWS, and whoever holds this AWS account, could change what it boots without your devices seeing"
        }
    ) return null
    return rows
}

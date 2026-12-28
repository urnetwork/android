package com.bringyour.network.ui.limits

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** What a person reads where a limit of the network refuses: every text of the store is known here, with what it takes. */
class LimitWordsTest {
    private val texts: Map<String, String> = listOf("src/main/res/values/strings.xml", "app/src/main/res/values/strings.xml")
        .map(::File).first { it.isFile }.readText()
        .let { xml -> Regex("""<string name="(limit_(?:fact|help)_\w+)">([^<]*)</string>""").findAll(xml).associate { it.groupValues[1] to it.groupValues[2] } }

    @Test
    fun everyTextIsKnownAndIsGivenWhatItTakes() {
        assertTrue(texts.isNotEmpty())
        assertEquals(texts.keys, limitStrings.keys)
        for ((key, text) in texts) {
            val takes = Regex("""%\d\${'$'}s""").findAll(text).map { it.value }.toSet().size
            val given = when (limitString(key)) {
                in limitDays -> 1
                in limitPlain -> 0
                else -> 2
            }
            assertEquals("$key: $text", takes, given)
        }
    }

    @Test
    fun aKeyOfALaterSdkReadsAsOneOfTheNetworksLimits() = assertEquals(R.string.limit_fact_other, limitString("limit_fact_later"))

    @Test
    fun aBiggerPlanIsNamedOnlyWhereItIsSoldHere() {
        val limit = LimitUi(factKey = "limit_fact_addresses", helpKey = "limit_help_stop", offerKey = "limit_help_stop_plan", offerId = Sdk.SidecarLimitOfferPlan)
        assertEquals(listOf("limit_fact_addresses", "limit_help_stop_plan"), limitKeys(limit, sellsBiggerPlan = true))
        assertEquals(listOf("limit_fact_addresses", "limit_help_stop"), limitKeys(limit, sellsBiggerPlan = false))
        // only a plan lifts it, and none is sold here: what it is, and nothing about buying
        val planOnly = LimitUi(factKey = "limit_fact_plan", offerKey = "limit_help_plan", offerId = Sdk.SidecarLimitOfferPlan)
        assertEquals(listOf("limit_fact_plan"), limitKeys(planOnly, sellsBiggerPlan = false))
        // credit isn't sold by this app
        val credit = LimitUi(factKey = "limit_fact_credit", offerKey = "limit_help_credit", offerId = Sdk.SidecarLimitOfferCredit)
        assertEquals(listOf("limit_fact_credit"), limitKeys(credit, sellsBiggerPlan = true))
    }
}

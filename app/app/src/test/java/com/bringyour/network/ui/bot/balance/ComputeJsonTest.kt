package com.bringyour.network.ui.bot.balance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * T7's reading of Compute()'s JSON, over answers in the sdk's exact shapes
 * (the root's compute_client_api.go and compute_labels.go, the sdk's
 * sidecar_compute.go and sidecar_compute_terms.go), and the requests it sends.
 */
class ComputeJsonTest {
    @Test
    fun onlyPositiveLocalSettlementInAnUnrefundedWindowMayNameASaving() {
        val json = """{"days":["2026-12-01"],"saved_by_waiting_nano_usd":4,
            "lines":[{"kind":1,"total":{"count":1,"amount_nano_usd":6},
            "days":[{"count":1,"amount_nano_usd":6,"refunded_nano_usd":0}]}]}"""
        fun amount(text: String) = (ComputeJson.spend(text) as ComputeRead.Ok).value.localRecentSaving
        assertEquals(4L, amount(json))
        assertNull(amount(json.replace(":4,", ":0,")))
        assertNull(amount(json.replace(":4,", """:"4",""")))
        assertNull(amount(json.replace(":0}", ":1}")))
        assertNull(amount(json.replace("saved_by_waiting_nano_usd", "absent")))
        assertNull(amount(json.replace(":1,", ":6,")))
    }


    @Test
    fun onlyTheCurrentSdkWarningOffersTheWizardAndAvailableCredit() {
        val deadline = 1_800_000_000_000L
        val json = """{
            "balance_nano_usd":0,"available_nano_usd":0,"state":"suspended","may_buy":true,"sales_open":true,
            "storage_warning":{"delete_time_ms":$deadline,"days_left":7,"move_to_islands":true,"add_credit":true}
        }"""
        fun warning(source: String, now: Long = deadline - 600_000_000L): ComputeStorageWarning? =
            (ComputeJson.accountAt(source, now) as ComputeRead.Ok).value.storageWarning

        assertEquals(ComputeStorageWarning(deadline, 7, true), warning(json))
        assertEquals(ComputeStorageWarning(deadline, 7, false), warning(json.replace("\"sales_open\":true", "\"sales_open\":false")))
        assertEquals(ComputeStorageWarning(deadline, 7, false), warning(json.replace("\"add_credit\":true", "\"add_credit\":false")))
        assertNull(warning(json, deadline))
        assertNull(warning(json.replace("suspended", "active")))
        assertNull(warning(json.replace("\"may_buy\":true", "\"may_buy\":false")))
        assertNull(warning(json.replace("\"move_to_islands\":true", "\"move_to_islands\":false")))
        assertNull(warning(json.replace("\"days_left\":7", "\"days_left\":0")))
        assertNull(warning(json.replace("storage_warning", "unrecognized")))
        assertNull(warning("""{"balance_nano_usd":0,"available_nano_usd":0,"state":"suspended",
            "may_buy":true,"sales_open":true,"storage_delete_time_ms":$deadline}"""))
    }

    @Test
    fun theBalanceReadsItsAmountsStateAndAutoRenew() {
        val json = """{
            "available_nano_usd":11900000000,"held_nano_usd":500000000,"balance_nano_usd":12400000000,
            "promo_nano_usd":2000000000,"state":"low","version":41,
            "auto_renew":{
                "threshold":{"on":false,"below_nano_usd":5000000000,"pack_credits":20,"month_limit_nano_usd":100000000000,
                    "off_reason":"authentication_required","payer_member_id":null,"top_ups_today":0,"failures_today":1,
                    "month_nano_usd":0},
                "monthly":{"on":true,"credits":25,"market":1,"payer_member_id":"0193a2b4-5c6d-7e8f-9a0b-1c2d3e4f5a6b"}
            },
            "may_buy":true,"sales_open":true,
            "at_risk_enclave_ids":["0193a2b4-5c6d-7e8f-9a0b-1c2d3e4f5a6c","0193a2b4-5c6d-7e8f-9a0b-1c2d3e4f5a6d"],
            "indexer_days_left":null,"update_time":"2026-12-08T12:00:00Z"
        }"""
        assertEquals(
            ComputeRead.Ok(
                ComputeAccount(
                    balanceNanoUsd = 12_400_000_000,
                    availableNanoUsd = 11_900_000_000,
                    heldNanoUsd = 500_000_000,
                    promoNanoUsd = 2_000_000_000,
                    state = ComputeAccountState.LOW,
                    threshold = ComputeThreshold(
                        on = false,
                        belowNanoUsd = 5_000_000_000,
                        packCredits = 20,
                        monthLimitNanoUsd = 100_000_000_000,
                        offReason = "authentication_required",
                    ),
                    monthly = ComputeMonthly(on = true, credits = 25, market = ComputeMarket.STRIPE),
                    mayBuy = true,
                    salesOpen = true,
                    atRiskEnclaveCount = 2,
                ),
            ),
            ComputeJson.account(json),
        )
        // the balance card's own reading: no auto-renew is off, and a state this app does not know is unknown
        val bare = """{"balance_nano_usd":-500000000,"available_nano_usd":-500000000,"state":"later","auto_renew":null}"""
        val account = (ComputeJson.account(bare) as ComputeRead.Ok).value
        assertEquals(ComputeAccountState.UNKNOWN, account.state)
        assertNull(account.threshold)
        assertNull(account.monthly)
        assertEquals(false, account.mayBuy)
    }

    @Test
    fun aMonthlyPlansMarketReadsAsTheBalanceWritesIt() {
        fun market(written: String): ComputeMarket? {
            val json = """{"balance_nano_usd":0,"available_nano_usd":0,"state":"active",
                "auto_renew":{"threshold":null,"monthly":{"on":true,"credits":25$written,"payer_member_id":null}}}"""
            return (ComputeJson.account(json) as ComputeRead.Ok).value.monthly?.market
        }
        // sidecar.ComputeMarket is written as its number
        assertEquals(ComputeMarket.STRIPE, market(""","market":1"""))
        assertEquals(ComputeMarket.APP_STORE, market(""","market":2"""))
        assertEquals(ComputeMarket.GOOGLE_PLAY, market(""","market":3"""))
        assertEquals(ComputeMarket.OTHER, market(""","market":0"""))
        assertEquals(ComputeMarket.OTHER, market(""","market":4"""))
        // or its word, as String() writes it
        assertEquals(ComputeMarket.GOOGLE_PLAY, market(""","market":"google_play""""))
        assertEquals(ComputeMarket.OTHER, market(""","market":"market9""""))
        // absent, the one market the app ends a plan in
        assertEquals(ComputeMarket.STRIPE, market(""))
    }

    @Test
    fun aBalanceWithoutWholeAmountsOrARefusalIsNoAccount() {
        assertEquals(ComputeRead.Refused("forbidden"), ComputeJson.account("""{"refusal":{"code":"forbidden","retry_after_ms":0}}"""))
        for (json in listOf("", "[]", """{"balance_nano_usd":10}""", """{"balance_nano_usd":"10","available_nano_usd":20}""")) {
            assertEquals(json, ComputeRead.Failed(""), ComputeJson.account(json))
        }
        assertEquals(mapOf("active" to ComputeAccountState.ACTIVE, "grace" to ComputeAccountState.GRACE,
            "suspended" to ComputeAccountState.SUSPENDED, "closed" to ComputeAccountState.CLOSED),
            listOf("active", "grace", "suspended", "closed").associateWith(ComputeJson::accountState))
    }

    @Test
    fun packsAreOfferedOnlyToOneWhoMayBuyWhileSalesAreOpen() {
        val json = """{"market":"stripe","may_buy":true,"sales_open":true,"packs":[
            {"monthly":true,"credits":25},{"monthly":false,"credits":100},{"monthly":false,"credits":10},
            {"monthly":false,"credits":0},{"monthly":false,"credits":10}]}"""
        assertEquals(
            ComputeRead.Ok(listOf(ComputePack(10, false), ComputePack(100, false), ComputePack(25, true))),
            ComputeJson.packs(json),
        )
        assertEquals(
            ComputeRead.Refused(ComputeJson.REFUSAL_MAY_NOT_BUY),
            ComputeJson.packs("""{"market":"stripe","may_buy":false,"sales_open":true,"packs":[]}"""),
        )
        assertEquals(
            ComputeRead.Refused(ComputeJson.REFUSAL_SALES_CLOSED),
            ComputeJson.packs("""{"market":"stripe","may_buy":true,"sales_open":false,"packs":[]}"""),
        )
        assertEquals(ComputeRead.Refused("rate_limited"), ComputeJson.packs("""{"refusal":{"code":"rate_limited"}}"""))
    }

    @Test
    fun checkoutAndAutoRenewSendTheApisRequests() {
        assertEquals("""{"pack_credits":10}""", ComputeJson.checkoutRequest(ComputeCheckoutRequest.Pack(10, threshold = false)))
        assertEquals(
            """{"pack_credits":20,"auto_renew":"threshold"}""",
            ComputeJson.checkoutRequest(ComputeCheckoutRequest.Pack(20, threshold = true)),
        )
        assertEquals(
            """{"auto_renew":"monthly","monthly_credits":25}""",
            ComputeJson.checkoutRequest(ComputeCheckoutRequest.Monthly(25)),
        )
        // the amounts the saved card tops up at, as POST /compute/checkout names them
        val amounts = ComputeThresholdAmounts(belowNanoUsd = 7_500_000_000, packCredits = 50, monthLimitNanoUsd = 300_000_000_000)
        assertEquals(
            """{"pack_credits":20,"auto_renew":"threshold","below_nano_usd":7500000000,"top_up_pack_credits":50,""" +
                """"month_limit_nano_usd":300000000000}""",
            ComputeJson.checkoutRequest(ComputeCheckoutRequest.Pack(20, threshold = true, amounts = amounts)),
        )
        // no amounts without the mode
        assertEquals("""{"pack_credits":20}""", ComputeJson.checkoutRequest(ComputeCheckoutRequest.Pack(20, threshold = false, amounts = amounts)))
        assertEquals("""{"mode":"threshold","on":true}""", ComputeJson.thresholdChange(true))
        // and as AutoRenew's change names them (sidecar.ComputeAutoRenewChange)
        assertEquals(
            """{"mode":"threshold","on":true,"below_nano_usd":7500000000,"pack_credits":50,"month_limit_nano_usd":300000000000}""",
            ComputeJson.thresholdAmountsChange(amounts),
        )
        assertEquals("""{"mode":"monthly","on":false}""", ComputeJson.monthlyStop())
        assertEquals("""{"by":"model"}""", ComputeJson.spendRequest("model"))
        // Checkout and AutoRenew answer a refusal as an error naming its code
        assertEquals("card_required", ComputeJson.refusalOfError("compute refused: card_required"))
        assertEquals(ComputeJson.REFUSAL_BAD_REQUEST, ComputeJson.refusalOfError("compute refused: bad_request"))
        assertNull(ComputeJson.refusalOfError("context deadline exceeded"))
        assertNull(ComputeJson.refusalOfError("compute refused: "))
        assertNull(ComputeJson.refusalOfError(null))
    }

    @Test
    fun aRedemptionReadsItsCreditAndLapseOrItsRefusal() {
        assertEquals(
            ComputeRead.Ok(ComputeRedemption(creditNanoUsd = 5_000_000_000, expireTime = "2027-01-08T00:00:00Z")),
            ComputeJson.redemption(
                """{"lot_id":"0193a2b4-5c6d-7e8f-9a0b-1c2d3e4f5a6e","credit_nano_usd":5000000000,"expire_time":"2027-01-08T00:00:00Z"}""",
            ),
        )
        assertEquals(ComputeRead.Refused("code_redeemed"), ComputeJson.redemption("""{"refusal":{"code":"code_redeemed"}}"""))
        assertEquals(ComputeRead.Failed(""), ComputeJson.redemption("""{"lot_id":"x"}"""))
    }

    @Test
    fun theSpendViewReadsEachLinesServiceFiguresAndNamedRows() {
        val json = """{
            "by":"model","days":["2026-12-06","2026-12-07","2026-12-08"],
            "window_start":"2026-12-06T00:00:00Z","window_end":"2026-12-09T00:00:00Z",
            "first_charge_day":"2026-11-20","update_time":"2026-12-08T12:00:00Z","held_nano_usd":40000000,
            "lines":[
                {"service":"inference","kind":1,
                 "total":{"amount_nano_usd":9000000000,"refunded_nano_usd":100000000,"count":12,"units":{"input_tokens":1}},
                 "days":[{"amount_nano_usd":1000000000,"refunded_nano_usd":0,"count":2,"units":{}},null,
                         {"amount_nano_usd":2000000000,"refunded_nano_usd":0,"count":3,"units":{}}],
                 "rows":[
                    {"name":{"text":"Qwen 3.8 27B\u0007","trust":"plain"},
                     "row":{"provider":null,"catalog_id":"chutes-qwen3.8-27b","enclave_id":null,"member_id":null,"agent_id":null,
                            "total":{"amount_nano_usd":9000000000,"refunded_nano_usd":100000000,"count":12,"units":{}},
                            "days":[{"amount_nano_usd":1000000000,"refunded_nano_usd":0,"count":2,"units":{}}]}},
                    {"name":{"text":"","trust":"unknown"},"row":{"catalog_id":"gone-model","days":[]}}
                 ]},
                {"service":"","kind":6,
                 "total":{"amount_nano_usd":30000000,"refunded_nano_usd":0,"count":6,"units":{"searches":6}},
                 "days":[],"rows":[]}
            ],
            "all_total":{"amount_nano_usd":9030000000},"all_days":[],"without_charge":["web_fetch"]
        }"""
        val spend = (ComputeJson.spend(json) as ComputeRead.Ok).value
        assertEquals(listOf("2026-12-06", "2026-12-07", "2026-12-08"), spend.days)
        assertEquals("2026-11-20", spend.firstChargeDay)
        assertEquals(40_000_000L, spend.heldNanoUsd)
        val inference = spend.lines[0]
        assertEquals(ComputeService.INFERENCE, inference.service)
        assertEquals(ComputeFigures(9_000_000_000, 100_000_000, 12, 0, input = 1), inference.total)
        // a day the answer left out or wrote null is nothing spent, so every line has the window's days
        assertEquals(
            listOf(ComputeFigures(1_000_000_000, 0, 2, 0), ComputeFigures(), ComputeFigures(2_000_000_000, 0, 3, 0)),
            inference.days,
        )
        val named = inference.rows[0]
        // a name is shown sanitized; its key is the catalog's id
        assertEquals(ComputeRowName("Qwen 3.8 27B", known = true), named.name)
        assertEquals("chutes-qwen3.8-27b", named.key)
        assertEquals(3, named.days.size)
        assertEquals(ComputeRowName("", known = false), inference.rows[1].name)
        assertNull(inference.rows[1].total)
        // a line that names no service counts to its kind's
        val search = spend.lines[1]
        assertEquals(ComputeService.WEB_SEARCH, search.service)
        assertEquals(6L, search.total.searches)
        assertEquals(List(3) { ComputeFigures() }, search.days)
        assertEquals(ComputeRead.Refused("forbidden"), ComputeJson.spend("""{"refusal":{"code":"forbidden"}}"""))
        assertEquals(ComputeRead.Failed(""), ComputeJson.spend("""{"days":"today"}"""))
    }

    @Test
    fun theTermsReadTheSearchClauseAndItsAcceptancesLatestFirst() {
        val json = """{
            "terms_version":7,
            "web_search_clause":{"version":3,"text":"Searches go to the search provider\nwith the query alone."},
            "accepted":[
                {"clause":"compute","version":7,"member_id":"0193a2b4-5c6d-7e8f-9a0b-1c2d3e4f5a6b","accept_time":"2026-11-01T10:00:00Z"},
                {"clause":"web_search","version":2,"member_id":"0193a2b4-5c6d-7e8f-9a0b-1c2d3e4f5a6b","accept_time":"2026-11-02T10:00:00Z"},
                {"clause":"web_search","version":3,"member_id":"0193a2b4-5c6d-7e8f-9a0b-1c2d3e4f5a6f","accept_time":"2026-12-01T10:00:00Z"}
            ],
            "may_accept":true,"search_accepted":true,"search_current":true
        }"""
        assertEquals(
            ComputeRead.Ok(
                ComputeTerms(
                    clauseVersion = 3,
                    clauseText = "Searches go to the search provider\nwith the query alone.",
                    accepted = listOf(
                        ComputeTermsAcceptance(3, "0193a2b4-5c6d-7e8f-9a0b-1c2d3e4f5a6f", "2026-12-01T10:00:00Z"),
                        ComputeTermsAcceptance(2, "0193a2b4-5c6d-7e8f-9a0b-1c2d3e4f5a6b", "2026-11-02T10:00:00Z"),
                    ),
                    mayAccept = true,
                    searchAccepted = true,
                    searchCurrent = true,
                ),
            ),
            ComputeJson.terms(json),
        )
        // no clause published: nothing to accept
        val none = (ComputeJson.terms("""{"terms_version":7,"accepted":[],"may_accept":true}""") as ComputeRead.Ok).value
        assertNull(none.clauseVersion)
        assertEquals("", none.clauseText)
    }
}

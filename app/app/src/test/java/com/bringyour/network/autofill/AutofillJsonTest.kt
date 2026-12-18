package com.bringyour.network.autofill

import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerRead
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The sdk's Book answers as the fill reads them. The fixtures have the
 * shape of the sdk's own (sdk sidecar_mail_book_test.go,
 * TestMailBookStateJoinsCategoriesAndCarriesNoSecrets and
 * TestMailBookPutEntryAndEntry, which BurnerJsonTest and
 * BurnerCategoryJsonTest copy), with the logins the fill needs.
 * Synthetic values only.
 */
class AutofillJsonTest {
    private fun <T> value(read: BurnerRead<T>): T {
        assertTrue("$read", read is BurnerRead.Ok)
        return (read as BurnerRead.Ok<T>).value
    }

    private fun failure(read: BurnerRead<*>): BurnerFailure {
        assertTrue("$read", read is BurnerRead.Failed)
        return (read as BurnerRead.Failed).failure
    }

    @Test
    fun theLoginsAreEveryLiveEntryOfLiveAndPausedCategoriesAndOfNone() {
        val logins = value(AutofillLegacyFixtureDecoder.logins(AutofillFixtures.state))
        assertEquals(
            listOf(
                AutofillLogin(
                    entryId = AutofillFixtures.shopOtter,
                    title = "shop.example",
                    username = "shop@otter-4821.net.example",
                    urls = listOf("https://shop.example/login"),
                    hasPassword = true,
                    hasCode = true,
                ),
                AutofillLogin(
                    entryId = AutofillFixtures.shopHeron,
                    title = "shop.example",
                    username = "orders@heron-0937.net.example",
                    urls = listOf("shop.example"),
                    hasPassword = true,
                    hasCode = false,
                ),
                AutofillLogin(
                    entryId = AutofillFixtures.news,
                    title = "news.example",
                    username = "news@heron-0937.net.example",
                    urls = listOf("https://news.example/"),
                    hasPassword = true,
                    hasCode = false,
                ),
                AutofillLogin(
                    entryId = AutofillFixtures.mainLogin,
                    title = "a login for the main address",
                    username = "sam@net.example",
                    urls = listOf("https://bank.example/"),
                    hasPassword = true,
                    hasCode = false,
                ),
            ),
            logins,
        )
        // the burned category's login and the burned entry are not among them
        assertFalse(logins.any { it.entryId == AutofillFixtures.burned || it.entryId == AutofillFixtures.burnedEntry })
    }

    @Test
    fun aPartOfTheVaultTheSdkCouldNotReadFailsTheList() {
        val refused =
            """{"coverage":"none","addresses":[],"groups":[],"categories":[],"people":[],"unavailable":[{"part":"vault","code":"MAIL_NOT_CONSENTED","message":"this device is not one of the owner's consented devices"}]}"""
        assertEquals(
            BurnerFailure("MAIL_NOT_CONSENTED", "this device is not one of the owner's consented devices"),
            failure(AutofillLegacyFixtureDecoder.logins(refused)),
        )
        // the people part alone does not stop a fill
        val peopleOnly =
            """{"coverage":"none","addresses":[],"groups":[],"categories":[],"people":[],"unavailable":[{"part":"people","code":"MAIL_UNAVAILABLE"}]}"""
        assertEquals(emptyList<AutofillLogin>(), value(AutofillLegacyFixtureDecoder.logins(peopleOnly)))
    }

    @Test
    fun aStateWithoutItsCategoriesOrNotJsonIsAFailedReadNeverAnEmptyOne() {
        assertEquals(SidecarAnswers.CODE_MALFORMED_ANSWER, failure(AutofillLegacyFixtureDecoder.logins("""{"coverage":"none"}""")).code)
        assertEquals(
            BurnerFailure(SidecarAnswers.CODE_MALFORMED_ANSWER, ""),
            failure(AutofillLegacyFixtureDecoder.logins("""{"categories":[{"sites":[{"entry_id":"a synthetic password"""")),
        )
    }

    @Test
    fun anEntryIsReadOnlyForTheIdAskedAndOnlyLive() {
        val secret = value(AutofillLegacyFixtureDecoder.secret(AutofillFixtures.entry(AutofillFixtures.shopHeron), AutofillFixtures.shopHeron))
        assertEquals(AutofillFixtures.shopHeron, secret.entryId)
        assertEquals("orders@heron-0937.net.example", secret.username)
        assertEquals("a synthetic heron password", secret.password)
        assertEquals(listOf("shop.example"), secret.urls)
        assertFalse(secret.toString().contains(secret.password))
        assertEquals(
            SidecarAnswers.CODE_MALFORMED_ANSWER,
            failure(AutofillLegacyFixtureDecoder.secret(AutofillFixtures.entry(AutofillFixtures.shopHeron), AutofillFixtures.shopOtter)).code,
        )
        val burned = AutofillFixtures.entry(AutofillFixtures.shopHeron).replace("\"state\":\"live\"", "\"state\":\"burned\"")
        assertEquals(SidecarAnswers.CODE_MALFORMED_ANSWER, failure(AutofillLegacyFixtureDecoder.secret(burned, AutofillFixtures.shopHeron)).code)
    }

    @Test
    fun anEntryRefusalCarriesTheSdksCode() {
        // TestMailBookPutEntryAndEntry's refusal on a device that is not consented
        val refused = """{"ok":false,"code":"MAIL_NOT_CONSENTED","message":"mail vault: not one of the owner's consented devices"}"""
        assertEquals(
            BurnerFailure("MAIL_NOT_CONSENTED", "mail vault: not one of the owner's consented devices"),
            failure(AutofillLegacyFixtureDecoder.secret(refused, AutofillFixtures.shopHeron)),
        )
    }
}

/** The fill's fixtures, in the shape of the sdk's answers. Synthetic values only. */
internal object AutofillFixtures {
    const val shopOtter = "21000000-0000-0000-0000-000000000000"
    const val shopHeron = "23000000-0000-0000-0000-000000000000"
    const val news = "24000000-0000-0000-0000-000000000000"
    const val burned = "25000000-0000-0000-0000-000000000000"
    const val mainLogin = "22000000-0000-0000-0000-000000000000"
    const val burnedEntry = "26000000-0000-0000-0000-000000000000"

    // Book().State: two logins for shop.example in two categories, another
    // site's, a burned category's login for shop.example, a login of the main
    // address under no category and a burned entry
    val state =
        """{"coverage":"foreground-only","addresses":[{"address":"sam@net.example","kind":"id","known":true,"mine":true}],"groups":[],""" +
            """"categories":[""" +
            """{"label":"otter-4821","domain":"otter-4821.net.example","addresses":["shop@otter-4821.net.example"],"state":"live","created_millis":1000,"sites":[""" +
            """{"entry_id":"$shopOtter","address":"shop@otter-4821.net.example","title":"shop.example","username":"shop@otter-4821.net.example","urls":["https://shop.example/login"],"has_password":true,"has_notes":true,"has_totp":true,"created_millis":1100,"state":"live"}]},""" +
            """{"label":"heron-0937","domain":"heron-0937.net.example","addresses":["orders@heron-0937.net.example","news@heron-0937.net.example"],"state":"paused","created_millis":2000,"sites":[""" +
            """{"entry_id":"$shopHeron","address":"orders@heron-0937.net.example","title":"shop.example","username":"orders@heron-0937.net.example","urls":["shop.example"],"has_password":true,"has_notes":false,"has_totp":false,"state":"live"},""" +
            """{"entry_id":"$news","address":"news@heron-0937.net.example","title":"news.example","username":"news@heron-0937.net.example","urls":["https://news.example/"],"has_password":true,"has_notes":false,"has_totp":false,"state":"live"}]},""" +
            """{"label":"wren-5512","domain":"wren-5512.net.example","addresses":[],"state":"burned","created_millis":3000,"sites":[""" +
            """{"entry_id":"$burned","address":"old@wren-5512.net.example","title":"shop.example","username":"old@wren-5512.net.example","urls":["https://shop.example/"],"has_password":true,"has_notes":false,"has_totp":false,"state":"live"}]}],""" +
            """"entries":[""" +
            """{"entry_id":"$mainLogin","address":"sam@net.example","title":"a login for the main address","username":"sam@net.example","urls":["https://bank.example/"],"has_password":true,"has_notes":false,"has_totp":false,"state":"live"},""" +
            """{"entry_id":"$burnedEntry","address":"sam@net.example","title":"shop.example","username":"sam@net.example","urls":["https://shop.example/"],"has_password":true,"has_notes":false,"has_totp":false,"state":"burned"}],""" +
            """"people":[{"member_id":"01000000-0000-0000-0000-000000000000","role":"owner","me":true,"addresses":["sam@net.example"]}]}"""

    private val passwords = mapOf(
        shopOtter to "a synthetic otter password",
        shopHeron to "a synthetic heron password",
        news to "a synthetic news password",
        mainLogin to "a synthetic bank password",
    )

    private val entries = mapOf(
        shopOtter to Triple("shop@otter-4821.net.example", "https://shop.example/login", true),
        shopHeron to Triple("orders@heron-0937.net.example", "shop.example", false),
        news to Triple("news@heron-0937.net.example", "https://news.example/", false),
        mainLogin to Triple("sam@net.example", "https://bank.example/", false),
    )

    // Book().Entry(entryId)
    fun entry(entryId: String): String {
        val (username, url, totp) = entries.getValue(entryId)
        return """{"ok":true,"entry":{"entry_id":"$entryId","address":"$username","title":"t","username":"$username","password":"${passwords.getValue(entryId)}","urls":["$url"],"notes":"a synthetic note","has_totp":$totp,"state":"live"}}"""
    }

    // Book().Codes(0) at [now]: the otter login's own code, an older one that
    // ended, and a message's code to the same address
    fun codes(now: Long): String =
        """{"ok":true,"codes":[""" +
            """{"code":"418207","source":"vault","entry_id":"$shopOtter","address":"shop@otter-4821.net.example","time_millis":${now - 1_000},"expires_millis":${now + 20_000}},""" +
            """{"code":"092551","source":"mail","address":"shop@otter-4821.net.example","message_id":"4d010000-0000-0000-0000-000000000000","month":202612,"time_millis":${now - 2_000}},""" +
            """{"code":"777001","source":"vault","entry_id":"$shopOtter","address":"shop@otter-4821.net.example","time_millis":${now - 40_000},"expires_millis":${now - 10_000}}]}"""
}

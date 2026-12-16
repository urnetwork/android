package com.bringyour.network.ui.settings.connections

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionServicesStateTest {
    @Test
    fun projectsTheNativeCatalogueInServiceAndFeatureOrder() {
        val featuresJson = """[{"name":"read","words":"Lire les articles"},{"name":"add","words":"Ajouter des articles"}]"""
        val zeta = disclosureFields("zeta") + ("summary" to "\"Texte de Zeta.\"")
        val alpha = disclosureFields("alpha") + ("summary" to "\"Texte d’Alpha.\"")
        val json = "[${serviceJson("zeta", "Zeta", featuresJson, zeta)},${serviceJson("alpha", "Alpha", featuresJson, alpha)}]"
        val features = listOf(
            ConnectionServiceFeature("read", "Lire les articles"),
            ConnectionServiceFeature("add", "Ajouter des articles"),
        )

        assertEquals(
            ConnectionServicesState.Loaded(
                listOf(
                    ConnectionServiceRow("zeta", "Zeta", features, frenchDisclosure("zeta", "Texte de Zeta."), 742uL),
                    ConnectionServiceRow("alpha", "Alpha", features, frenchDisclosure("alpha", "Texte d’Alpha."), 742uL),
                ),
            ),
            decodeConnectionServices(json),
        )
    }

    @Test
    fun anAuthorizedEmptyCatalogueNeedsNoDisclosure() {
        assertEquals(ConnectionServicesState.Empty, decodeConnectionServices("[]"))
    }

    @Test
    fun preservesEnglishFallbackWithEmptySections() {
        val json = connectionServicesCatalogueFixture()
        val row = (decodeConnectionServices(json) as ConnectionServicesState.Loaded).rows.single()

        assertEquals(
            ConnectionServiceDisclosure("connect:zeta", 2u, 0u, "en", "Zeta disclosure", emptyList(), emptyList()),
            row.disclosure,
        )
    }

    @Test
    fun malformedJsonAndNonArrayRootsAreUnavailable() {
        listOf("", "[{", "[] {}", "[{},]", """{"services":[]}""", "\"[]\"", "null", "[null]").forEach(::assertInvalid)
        assertInvalid("""[{"id":"zeta","name":"Zeta","policy_version":742,"features":$featuresJson,"extra":undefined}]""")
        assertInvalid(serviceWithFeature("{\"name\":\"read\",\"words\":\"Read\nitems\"}"))
    }

    @Test
    fun aRepeatedUnknownFieldCannotHideAnInvalidLiteral() {
        val valid = jsonObject(disclosureFields("zeta"))
        val disclosure = valid.dropLast(1) + ""","extra":undefined,"extra":null}"""
        assertInvalid("""[{"id":"zeta","name":"Zeta","policy_version":742,"features":$featuresJson,"disclosure":$disclosure}]""")
    }

    @Test
    fun serviceFieldsMustBePresentNonBlankAndCorrectlyTyped() {
        val valid = mapOf(
            "policy_version" to "742",
            "id" to "\"zeta\"",
            "name" to "\"Zeta\"",
            "features" to featuresJson,
            "disclosure" to jsonObject(disclosureFields("zeta")),
        )
        for (field in listOf("id", "name")) {
            assertInvalid("[${jsonObject(valid - field)}]")
            for (value in listOf("\"\"", "\"  \"", "null", "14", "true", "{}")) {
                assertInvalid("[${jsonObject(valid + (field to value))}]")
            }
        }
        assertInvalid("[${jsonObject(valid - "features")}]")
        for (value in listOf("null", "\"\"", "true", "{}", "[]", "[false]")) {
            assertInvalid("[${jsonObject(valid + ("features" to value))}]")
        }
    }

    @Test
    fun featureNamesAndWordsMustBePresentNonBlankStrings() {
        val valid = mapOf("name" to "\"read\"", "words" to "\"Read items\"")
        for (field in valid.keys) {
            assertInvalid(serviceWithFeature(jsonObject(valid - field)))
            for (value in listOf("\"\"", "\"  \"", "null", "14", "true", "{}")) {
                assertInvalid(serviceWithFeature(jsonObject(valid + (field to value))))
            }
        }
    }

    @Test
    fun duplicateIdentitiesRefuseTheWholeCatalogue() {
        assertInvalid("[${serviceJson()},${serviceJson(name = "Another name")}]")
        assertInvalid(
            serviceWithFeature("""{"name":"read","words":"Read"},{"name":"read","words":"Read again"}"""),
        )
    }

    @Test
    fun acceptsOnlyOneCompleteUnsignedPolicyVersionAcrossTheCatalogue() {
        val row = serviceJson()
        val version = "\"policy_version\":742"
        val valid = "[$row]"
        val maximum = decodeConnectionServices(valid.replace(version, "\"policy_version\":${ULong.MAX_VALUE}"))
            as ConnectionServicesState.Loaded
        assertEquals(ULong.MAX_VALUE, maximum.rows.single().policyVersion)
        assertInvalid(valid.replace("$version, ", ""))
        for (value in listOf("0", "-1", "1.5", "\"742\"", "18446744073709551616", "null")) {
            assertInvalid(valid.replace(version, "\"policy_version\":$value"))
        }
        val changed = serviceJson("alpha", "Alpha").replace(version, "\"policy_version\":743")
        assertInvalid("[$row,$changed]")
    }

    @Test
    fun unknownFieldsAreIgnoredAndSignedTextIsPreserved() {
        val disclosure = jsonObject(disclosureFields("zeta") + ("summary" to "\" Texte signé. \""))
        val json = """
            [{
              "id":"zeta","name":"Zeta","policy_version":742,
              "account":{"label":"unused","values":[null,true,-2.5e+3]},
              "extra":false,"extra":null,
              "features":[{"name":"read","words":" Read  items & \"notes\". ","scopes":["undefined"]}],
              "disclosure":$disclosure
            }]
        """.trimIndent()

        assertEquals(
            ConnectionServicesState.Loaded(
                listOf(
                    ConnectionServiceRow(
                        "zeta",
                        "Zeta",
                        listOf(ConnectionServiceFeature("read", " Read  items & \"notes\". ")),
                        frenchDisclosure("zeta", " Texte signé. "),
                        742uL,
                    ),
                ),
            ),
            decodeConnectionServices(json),
        )
    }

    @Test
    fun everyServiceNeedsItsMatchingNonBlankDisclosure() {
        val zeta = serviceJson()
        val alpha = disclosureFields("alpha")
        val invalid = listOf<Map<String, String>?>(
            null,
            alpha - "id",
            alpha + ("id" to "\"connect:zeta\""),
            alpha + ("id" to "\"connect:unknown\""),
            alpha + ("id" to "\"Connect:alpha\""),
            alpha - "summary",
            alpha + ("summary" to "\"  \""),
            alpha + ("summary" to "true"),
            alpha - "locale",
            alpha + ("locale" to "\"fr_CA\""),
            alpha + ("locale" to "\"f\""),
            alpha + ("locale" to "\"fr--CA\""),
            alpha - "exposed",
            alpha - "private",
            alpha + ("exposed" to "null"),
            alpha + ("private" to """["Un détail"," "]"""),
            alpha + ("exposed" to """["Un détail",14]"""),
        )
        for (fields in invalid) {
            assertInvalid("[$zeta,${serviceJson("alpha", "Alpha", disclosure = fields)}]")
        }
    }

    @Test
    fun disclosureMetadataRequiresUnsigned32BitIntegersAndPositiveVersion() {
        val valid = disclosureFields("alpha")
        val zeta = serviceJson()
        for (field in listOf("version", "revision")) {
            assertInvalid("[$zeta,${serviceJson("alpha", "Alpha", disclosure = valid - field)}]")
            for (value in listOf("-1", "4294967296", "1.0", "1e1", "\"1\"", "null", "true", "{}")) {
                assertInvalid("[$zeta,${serviceJson("alpha", "Alpha", disclosure = valid + (field to value))}]")
            }
        }
        assertInvalid("[$zeta,${serviceJson("alpha", "Alpha", disclosure = valid + ("version" to "0"))}]")
        val largest = valid + mapOf("version" to "4294967295", "revision" to "4294967295")
        val result = decodeConnectionServices("[${serviceJson("alpha", "Alpha", disclosure = largest)}]")
        val row = (result as ConnectionServicesState.Loaded).rows.single()
        assertEquals(UInt.MAX_VALUE, row.disclosure.version)
        assertEquals(UInt.MAX_VALUE, row.disclosure.revision)
    }

    private fun frenchDisclosure(id: String, summary: String) = ConnectionServiceDisclosure(
        "connect:$id",
        2u,
        0u,
        "fr",
        summary,
        listOf("Premier élément public", "Second élément public"),
        listOf("Premier élément privé", "Second élément privé"),
    )

    private fun assertInvalid(json: String) {
        assertEquals(json, ConnectionServicesState.Unavailable.InvalidCatalogue, decodeConnectionServices(json))
    }

    private fun jsonObject(fields: Map<String, String>): String =
        fields.entries.joinToString(prefix = "{", postfix = "}") { (key, value) -> "\"$key\":$value" }

    private fun serviceJson(
        id: String = "zeta",
        name: String = "Zeta",
        features: String = featuresJson,
        disclosure: Map<String, String>? = disclosureFields(id),
    ): String = jsonObject(
        mapOf("id" to "\"$id\"", "name" to "\"$name\"", "features" to features, "policy_version" to "742") +
            (disclosure?.let { mapOf("disclosure" to jsonObject(it)) } ?: emptyMap()),
    )

    private fun serviceWithFeature(feature: String): String = "[${serviceJson(features = "[$feature]")}]"

    private fun disclosureFields(id: String): Map<String, String> = mapOf(
        "id" to "\"connect:$id\"",
        "version" to "2",
        "revision" to "0",
        "locale" to "\"fr\"",
        "summary" to "\"Texte signé.\"",
        "exposed" to """["Premier élément public","Second élément public"]""",
        "private" to """["Premier élément privé","Second élément privé"]""",
    )

    private companion object {
        const val featuresJson = """[{"name":"read","words":"Read items"}]"""
    }
}

internal fun connectionServicesCatalogueFixture(
    summary: String = "Zeta disclosure",
    locale: String = "en",
    revision: Int = 0,
    serviceId: String = "zeta",
    serviceName: String = "Zeta",
    policyVersion: ULong = 742uL,
): String = """
    [{
      "id":"$serviceId","name":"$serviceName","policy_version":$policyVersion,"features":[{"name":"read","words":"Read items"}],
      "disclosure":{"id":"connect:$serviceId","version":2,"revision":$revision,"locale":"$locale",
        "summary":"$summary","exposed":[],"private":[]}
    }]
""".trimIndent()

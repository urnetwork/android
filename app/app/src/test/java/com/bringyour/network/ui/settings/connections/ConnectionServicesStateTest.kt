package com.bringyour.network.ui.settings.connections

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionServicesStateTest {
    @Test
    fun projectsTheNativeCatalogueInServiceAndFeatureOrder() {
        val json = """
            [
              {"id":"zeta","name":"Zeta","features":[{"name":"read","words":"Read items"},{"name":"add","words":"Add items"}]},
              {"id":"alpha","name":"Alpha","features":[{"name":"read","words":"Read items"},{"name":"add","words":"Add items"}]}
            ]
        """.trimIndent()
        val features = listOf(
            ConnectionServiceFeature("read", "Read items"),
            ConnectionServiceFeature("add", "Add items"),
        )

        assertEquals(
            ConnectionServicesState.Loaded(
                listOf(
                    ConnectionServiceRow("zeta", "Zeta", features, "Zeta disclosure"),
                    ConnectionServiceRow("alpha", "Alpha", features, "Alpha disclosure"),
                ),
            ),
            decodeConnectionServices(
                ConnectionServicesRead(
                    json,
                    mapOf("connect:alpha" to "Alpha disclosure", "connect:zeta" to "Zeta disclosure"),
                ),
            ),
        )
    }

    @Test
    fun anAuthorizedEmptyCatalogueNeedsNoDisclosure() {
        assertEquals(ConnectionServicesState.Empty, decodeConnectionServices(ConnectionServicesRead("[]")))
    }

    @Test
    fun malformedJsonAndNonArrayRootsAreUnavailable() {
        listOf("", "[{", "[] {}", "[{},]", """{"services":[]}""", "\"[]\"", "null", "[null]").forEach {
            assertInvalid(it)
        }
        assertInvalid("""[{"id":"zeta","name":"Zeta","features":$featuresJson,"extra":undefined}]""")
        assertInvalid(serviceWithFeature("{\"name\":\"read\",\"words\":\"Read\nitems\"}"))
    }

    @Test
    fun aRepeatedUnknownFieldCannotHideAnInvalidLiteral() {
        assertInvalid(
            """[{"id":"zeta","name":"Zeta","features":$featuresJson,"extra":undefined,"extra":null}]""",
        )
    }

    @Test
    fun serviceFieldsMustBePresentNonBlankAndCorrectlyTyped() {
        val valid = mapOf("id" to "\"zeta\"", "name" to "\"Zeta\"", "features" to featuresJson)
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
        assertInvalid(
            """
                [
                  {"id":"zeta","name":"Zeta","features":$featuresJson},
                  {"id":"zeta","name":"Another name","features":$featuresJson}
                ]
            """.trimIndent(),
        )
        assertInvalid(
            """[{"id":"zeta","name":"Zeta","features":[{"name":"read","words":"Read"},{"name":"read","words":"Read again"}]}]""",
        )
    }

    @Test
    fun unknownFieldsAreIgnoredAndSignedTextIsPreserved() {
        val json = """
            [{
              "id":"zeta","name":"Zeta","account":{"label":"unused","values":[null,true,-2.5e+3]},
              "extra":false,"extra":null,
              "features":[{"name":"read","words":" Read  items & \"notes\". ","scopes":["undefined"]}]
            }]
        """.trimIndent()

        assertEquals(
            ConnectionServicesState.Loaded(
                listOf(
                    ConnectionServiceRow(
                        "zeta",
                        "Zeta",
                        listOf(ConnectionServiceFeature("read", " Read  items & \"notes\". ")),
                        " Signed summary. ",
                    ),
                ),
            ),
            decodeConnectionServices(
                ConnectionServicesRead(json, mapOf("connect:zeta" to " Signed summary. ", "connect:alpha" to "unused")),
            ),
        )
    }

    @Test
    fun everyServiceNeedsItsMatchingNonBlankDisclosure() {
        val json = """
            [
              {"id":"zeta","name":"Zeta","features":$featuresJson},
              {"id":"alpha","name":"Alpha","features":$featuresJson}
            ]
        """.trimIndent()
        for (summaries in listOf(
            emptyMap(),
            mapOf("connect:zeta" to "Zeta disclosure"),
            mapOf("connect:zeta" to "Zeta disclosure", "alpha" to "Wrong key"),
            mapOf("connect:zeta" to "Zeta disclosure", "connect:alpha" to "  "),
        )) {
            assertEquals(
                ConnectionServicesState.Unavailable.MissingDisclosure,
                decodeConnectionServices(ConnectionServicesRead(json, summaries)),
            )
        }
    }

    private fun assertInvalid(json: String) {
        assertEquals(
            json,
            ConnectionServicesState.Unavailable.InvalidCatalogue,
            decodeConnectionServices(ConnectionServicesRead(json, mapOf("connect:zeta" to "Zeta disclosure"))),
        )
    }

    private fun jsonObject(fields: Map<String, String>): String =
        fields.entries.joinToString(prefix = "{", postfix = "}") { (key, value) -> "\"$key\":$value" }

    private fun serviceWithFeature(feature: String): String =
        """[{"id":"zeta","name":"Zeta","features":[$feature]}]"""

    private companion object {
        const val featuresJson = """[{"name":"read","words":"Read items"}]"""
    }
}

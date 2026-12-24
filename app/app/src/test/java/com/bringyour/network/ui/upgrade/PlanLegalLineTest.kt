package com.bringyour.network.ui.upgrade

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Terms and Privacy line's links (by_subscribing_you_agree_to_urnetwork_s_terms,
 * as Apple, Windows and Linux show it), and where the paywalls show it.
 */
class PlanLegalLineTest {

    @Test
    fun theTwoLinksAreLinksAndTheRestIsText() {
        assertEquals(
            listOf(
                LinkedRun("By subscribing, you agree to URnetwork's ", null),
                LinkedRun("Terms and Services", "https://ur.io/terms"),
                LinkedRun(" and ", null),
                LinkedRun("Privacy Policy", "https://ur.io/privacy"),
            ),
            markdownLinkRuns(
                "By subscribing, you agree to URnetwork's [Terms and Services](https://ur.io/terms) " +
                    "and [Privacy Policy](https://ur.io/privacy)"
            ),
        )
    }

    @Test
    fun aBrokenOrInsecureLinkStaysAsWritten() {
        // a space between the label and its url is no link
        val broken = "[Terms] URnetwork (https://ur.io/terms)"
        assertEquals(listOf(LinkedRun(broken, null)), markdownLinkRuns(broken))
        val insecure = "[Terms](http://ur.io/terms)"
        assertEquals(listOf(LinkedRun(insecure, null)), markdownLinkRuns(insecure))
        assertEquals(emptyList<LinkedRun>(), markdownLinkRuns(""))
    }

    @Test
    fun everySubscriptionPaywallShowsIt() {
        val root = listOf("", "app/", "app/app/").map { File(it + "src/main/java/com/bringyour/network/ui") }
            .first { it.isDirectory }
        for (path in listOf("upgrade/PlanPicker.kt", "introduction/IntroductionOffer.kt")) {
            val text = File(root, path).readText()
            val terms = text.indexOf("PlanTermsLine(")
            val legal = text.indexOf("PlanLegalLine()")
            assertTrue(path, 0 <= terms && terms < legal)
        }
    }
}

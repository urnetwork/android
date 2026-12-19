package com.bringyour.network.ui.burner.actions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BurnerRecordModelTest {
    private val domain = "shop.example"
    private val key = MailDnsRow("selector._domainkey.shop.example.", "TXT", "missing", want = "expected")
    private val zone = MailDnsZone(domain, "label", "fix", "", 1, listOf(key))

    @Test
    fun onlyTheExactVisibleFixesCanBeApproved() {
        val changes = MailDnsSnapshot(1, listOf(zone), listOf(key.proposal), true)
        assertTrue(changes.reviewed)
        assertFalse(changes.copy(version = 0).reviewed)
        assertFalse(changes.copy(canApply = false).reviewed)
        assertFalse(changes.copy(fixes = listOf("not the same")).reviewed)
        assertFalse(changes.copy(domains = listOf(zone.copy(departed = 1))).reviewed)
        assertFalse(changes.copy(domains = listOf(zone.copy(prompt = "ask_admin"))).reviewed)
        val conflict = key.copy(replacement = "separate")
        val offered = changes.copy(domains = listOf(zone.copy(rows = listOf(conflict))))
        assertFalse(offered.reviewed)
        assertEquals(listOf(conflict), offered.replacements)
    }

    @Test
    fun consentAndCopyNeverAcceptAnotherDomainOrUnapprovedGroup() {
        assertEquals("""{"domain":"shop.example","groups":["delegate"]}""", domainRequest(domain, MailDomainAction.Delegate))
        assertEquals("""{"domain":"shop.example","manage":false}""", domainRequest(domain, MailDomainAction.Stop))
        val copy = """{"ok":true,"domain":"shop.example","records":[{"owner":"_dmarc.shop.example.","type":"CNAME","state":"propagating","want":"managed.example."}]}"""
        assertNotNull(domainAnswer(domain, MailDomainAction.Manage, copy))
        assertNull(domainAnswer(domain, MailDomainAction.Stop, copy))
        assertNull(domainAnswer(domain, MailDomainAction.Manage, copy.replace("_dmarc.shop", "_dmarc.another")))
        assertNull(domainAnswer(domain, MailDomainAction.Manage, copy.replace("true", "false")))
        val consent = """{"ok":true,"domain":"shop.example","apply_url":"https://dns.example/v2/domainTemplates/providers/bringyour.com/services/mail/apply?domain=shop.example&groupId=delegate&sig=signed"}"""
        assertNotNull(domainAnswer(domain, MailDomainAction.Delegate, consent))
        assertNull(domainAnswer(domain, MailDomainAction.Stop, consent))
        assertNull(domainAnswer(domain, MailDomainAction.Delegate, consent.replace("https", "http")))
        assertNull(domainAnswer(domain, MailDomainAction.Delegate, consent.replace("dns.example", "someone@dns.example")))
        assertNull(domainAnswer(domain, MailDomainAction.Delegate, consent.replace("domain=shop", "domain=other")))
        assertNull(domainAnswer(domain, MailDomainAction.Delegate, consent.replace("delegate", "mx")))
        assertNull(domainAnswer(domain, MailDomainAction.Delegate, consent.replace("sig=signed", "sig=")))
    }

    @Test
    fun authoritativeProgressWindowIsBounded() {
        val settings = BurnerRecordSettings.default()
        assertEquals(30_000L, settings.refreshMillis)
        assertEquals(600_000L, settings.refreshMillis * settings.refreshCount)
    }

    @Test
    fun teamProofsAreBoundToTheCurrentMemberAndVerifiedNames() {
        val text = """{"team":true,"signed_in":true,"member_id":"local","role":"admin","domains":[{"domain":"shop.example","verified":true,"txt_name":"_owner.shop.example","txt_value":"synthetic","dkim_cnames":[{"name":"a._domainkey.other.example","target":"other.example"}]},{"domain":"pending.example","verified":false}]}"""
        assertNull(verifiedDomains(text, "other"))
        assertNull(verifiedDomains(text.replace("admin", "member"), "local"))
        val visible = requireNotNull(verifiedDomains(text, "local"))
        assertEquals(listOf(domain), visible.keys.toList())
        val proof = requireNotNull(visible[domain])
        assertTrue(proof.rows(zone).isEmpty())
        val custom = zone.copy(kind = "custom")
        assertEquals("TXT", proof.rows(custom).single().type)
        assertTrue(proof.rows(custom.copy(departed = 10)).isEmpty())
    }

    @Test
    fun teamProofsRemainVisibleWhenMailIsUnavailableAndNeverReviveDepartedNames() {
        val proof = DomainProof(
            domain,
            verified = true,
            txtName = "_owner.shop.example",
            txtValue = "keep",
            acme = "token.acme.example",
        )
        val proofs = mapOf(domain to proof)
        val independent = teamDomains(proofs, null).single()
        assertEquals(domain, independent.domain)
        assertNull(independent.zone)
        assertEquals(listOf("ok", "unknown"), proof.rows(null).map { it.state })
        assertEquals(listOf("CNAME"), proof.copy(txtName = "_owner.other.example").rows(null).map { it.type })
        val custom = zone.copy(kind = "custom")
        val snapshot = MailDnsSnapshot(1, listOf(custom), emptyList(), false)
        assertTrue(teamDomains(emptyMap(), snapshot).isEmpty())
        assertEquals(custom, teamDomains(proofs, snapshot).single().zone)
        val cleanup = teamDomains(proofs, snapshot.copy(domains = listOf(custom.copy(departed = 1)))).single()
        assertNull(cleanup.proof)
        assertEquals(1L, cleanup.zone?.departed)
    }

    @Test
    fun personalMailSetupRequiresTheOwnerAndNeverSubstitutesATeamRole() {
        assertTrue(mayChangeMailDomain("owner", personal = true))
        assertFalse(mayChangeMailDomain("admin", personal = true))
        assertTrue(mayChangeMailDomain("owner", personal = false))
        assertTrue(mayChangeMailDomain("admin", personal = false))
        for (personal in listOf(false, true)) {
            for (role in listOf("", "member", "network_admin", "billing_admin", "auditor", "it_admin")) {
                assertFalse(mayChangeMailDomain(role, personal))
            }
        }
    }

    @Test
    fun providerConsentMatchesOnlyTheGroupsTheOwnerChose() {
        val mx = MailDnsRow("shop.example.", "MX", "missing", want = "10 mx.network.example.")
        val personal = zone.copy(kind = "custom", rows = listOf(mx))
        assertTrue(personal.canIncludeMx)
        assertFalse(personal.copy(rows = listOf(mx.copy(have = "10 other.example."))).canIncludeMx)
        assertFalse(personal.copy(rows = listOf(mx.copy(state = "wrong"))).canIncludeMx)
        assertFalse(personal.copy(rows = listOf(mx, MailDnsRow("mta-sts.shop.example.", "A", "missing"))).canIncludeMx)
        val selected = MailDomainAction.DelegateDelivery
        assertEquals("""{"domain":"shop.example","groups":["delegate","mx"]}""", domainRequest(domain, selected))
        val consent = """{"ok":true,"domain":"shop.example","provider":"Example DNS","apply_url":"https://dns.example/v2/domainTemplates/providers/bringyour.com/services/mail/apply?domain=shop.example&groupId=delegate%2Cmx&sig=signed"}"""
        assertEquals("Example DNS", domainAnswer(domain, selected, consent)?.provider)
        assertNull(domainAnswer(domain, selected, consent, BurnerRecordSettings.default().copy(providerNameMaxBytes = 1)))
        assertNull(domainAnswer(domain, MailDomainAction.Delegate, consent))
        assertNull(domainAnswer(domain, selected, consent.replace("groupId=", "groupId=mx&groupId=")))
        assertNull(domainAnswer(domain, selected, consent.replace("sig=", "%73ig=wrong&sig=")))
        assertNull(domainAnswer(domain, selected, consent.replace("delegate%2Cmx", "managed")))
        assertNotNull(domainAnswer(domain, MailDomainAction.ManagedConsent, consent.replace("delegate%2Cmx", "managed")))
    }
}

package com.bringyour.network.ui.settings.disclosures

import com.bringyour.network.sidecar.SidecarMemberEnrollment
import com.bringyour.sdk.Api
import com.bringyour.sdk.Sidecar

/** The person's disclosures for a review outside their page: a skill's and a plan's. */
internal interface PersonalDisclosureSource {
    fun current(): Boolean
    fun review(): PersonalDisclosureReceipt
}

/** These operations retain the native review that produced this catalogue. */
internal class PersonalDisclosureReceipt(
    val catalogue: PersonalDisclosures,
    private val open: (PersonalDisclosure, () -> Boolean) -> Unit,
    private val acknowledge: (PersonalDisclosure, () -> Boolean) -> Unit,
) {
    fun apply(shown: PersonalDisclosure, acknowledgment: Boolean, active: () -> Boolean) {
        check(active() && catalogue.rows.any { it === shown } && shown.scope == "person")
        if (acknowledgment) {
            check(shown.canAcknowledge)
            acknowledge(shown, active)
        } else open(shown, active)
    }
}

internal class NativePersonalDisclosures(
    private val sidecar: Sidecar,
    private val api: Api,
    private val network: String,
    private val enrollment: SidecarMemberEnrollment,
    private val tag: String,
    private val owner: () -> Boolean,
) : PersonalDisclosureSource {
    @Volatile private var retired = false
    fun close() { retired = true }
    fun observeNotice(notify: () -> Unit) = checkNotNull(api.addAccountSignInRequiredListener {
        close()
        notify()
    })

    override fun current(): Boolean {
        if (!retired && owner() && enrollment.observationCurrent &&
            runCatching { !api.hasAccountSignInNotice() }.getOrDefault(false) && !retired) return true
        close()
        return false
    }

    private fun verify() {
        if (current() && enrollment.verifiedForRead() && current()) return
        close()
        error("Disclosure scope unavailable")
    }

    override fun review(): PersonalDisclosureReceipt {
        verify()
        val receipt = sidecar.openPersonalDisclosureReview(api, network, enrollment.expectedMemberId, enrollment.generation, tag)
        val catalogue = personalDisclosures(receipt.disclosures(), tag)
        verify()
        return PersonalDisclosureReceipt(catalogue,
            open = { shown, active ->
                verify()
                check(active())
                receipt.openShown(shown.id, shown.version, shown.revision, shown.locale)
                verify()
            },
            acknowledge = { shown, active ->
                verify()
                check(active())
                receipt.ackShown(shown.id, shown.version, shown.revision, shown.locale)
                verify()
            },
        )
    }
}

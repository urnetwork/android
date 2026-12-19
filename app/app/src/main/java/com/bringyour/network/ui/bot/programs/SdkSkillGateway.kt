package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.settings.disclosures.NativePersonalDisclosures
import com.bringyour.network.ui.settings.disclosures.PersonalDisclosureSource
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.SidecarHarness

/** Called on the Programs worker. Hold the original enrollment and exact locale through every write. */
internal fun openSdkSkillSession(
    sidecar: Sidecar,
    access: SidecarSdkAccess,
    harness: () -> SidecarHarness?,
    language: () -> String,
    verified: () -> Boolean,
): SkillSession {
    check(verified())
    val signIn = checkNotNull(access.teamSignIn(sidecar))
    val enrollment = checkNotNull(access.memberEnrollment(sidecar))
    val network = checkNotNull(access.teamNetworkId(sidecar))
    val tag = language()
    val disclosures = NativePersonalDisclosures(sidecar, checkNotNull(signIn.api()), network, enrollment, tag) {
        verified() && access.sidecar.value === sidecar && signIn.current && tag.equals(language(), true)
    }
    return SkillSession(SdkSkillGateway(sidecar, disclosures, harness)) {
        disclosures.current() && enrollment.verifiedForRead() && disclosures.current()
    }
}

/** No network, model token or approval capability is taken from the link. */
private class SdkSkillGateway(
    sidecar: Sidecar,
    private val source: PersonalDisclosureSource,
    private val harness: () -> SidecarHarness?,
) : SkillGateway {
    private val compute by lazy { sidecar.compute() }
    private val programs by lazy { sidecar.programs() }

    override fun featured(): String = programs.featured("")
    override fun installed(name: String): String = programs.installedPacks(name)
    override fun detect(request: String): String = programs.detect(request)
    override fun get(request: String): String = programs.get(request)
    override fun reviewUpdate(request: String): String = programs.reviewPackUpdate(request)
    override fun update(request: String): String = programs.update(request)
    override fun reviewRemoval(name: String): String = programs.reviewPackRemoval(name)
    override fun remove(request: String) = programs.remove(request)
    override fun warning(name: String): String = programs.packWarning(name)
    override fun keep(request: String) = programs.keepPack(request)
    override fun raise(request: String): String = compute.raiseBudget(request)
    override fun control(request: String): String = programs.controlPack(request)
    override fun talk(request: String): String {
        val current = checkNotNull(harness())
        val agent = current.talkPack(request)
        check(harness() === current)
        return agent
    }

    override fun disclosures() = source.review()
}

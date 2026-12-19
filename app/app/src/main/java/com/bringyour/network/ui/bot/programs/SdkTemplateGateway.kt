package com.bringyour.network.ui.bot.programs

import com.bringyour.sdk.Sidecar

/** Reads the same authenticated page that offered the update. All SDK calls are on the Programs worker. */
internal class SdkTemplateGateway(sidecar: Sidecar) : TemplateGateway {
    private val programs by lazy { sidecar.programs() }

    override fun templates(): String = programs.templates()

    override fun installedVersion(upgrade: TemplateUpgrade): String {
        val id = upgrade.programId
        val page = ProgramDetail.read(id, programs.show(id))
        if (upgrade.draftChange) {
            val shown = checkNotNull(page.templateDrafts)
            check(page.owner && shown.programId == id && shown.entryId == upgrade.entryId)
            check(shown.template == upgrade.template && shown.repository == upgrade.repository)
            check(shown.version == upgrade.version && shown.priorDraftModel == upgrade.priorDraftModel)
            return shown.version
        }
        val offer = checkNotNull(page.templateUpdate)
        check(offer.entryId == upgrade.entryId && offer.template == upgrade.template)
        check(offer.repository == upgrade.repository && offer.version == upgrade.version)
        check(offer.proposal == upgrade.proposal)
        return checkNotNull(page.row.templateOrigin).substringAfterLast(' ')
    }

    override fun preview(request: String): String = programs.preview(request)
    override fun install(request: String): String = programs.install(request)

    override fun checks(id: String): String = programs.templateChecks(id)
    override fun report(id: String): String = programs.templateReport(id)
    override fun mark(request: String) = programs.templateFinding(request)
    override fun resume(request: String) = programs.resumeTemplateCheck(request)
}

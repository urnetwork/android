package com.bringyour.network.ui.bot.programs

/** A single sign-in and device. An update must still point to the selected entry on T14. */
internal interface TemplateGateway {
    fun templates(): String
    fun installedVersion(upgrade: TemplateUpgrade): String
    fun preview(request: String): String
    fun install(request: String): String
    fun checks(id: String): String
    fun report(id: String): String
    fun mark(request: String)
    fun resume(request: String)
}

/**
 * The page owns the exact preview until the person dismisses or confirms it. Each edit
 * replaces it. A failed write can have succeeded at the host, so a retry must start from
 * a fresh read. Calls run on the Programs worker and never reopen a closed session.
 */
internal class TemplateSession(
    private val gateway: TemplateGateway,
    private val verified: () -> Boolean,
) : AutoCloseable {
    private class Current(
        val selection: TemplateSelection,
        val upgrade: TemplateUpgrade?,
        val preview: TemplatePreview,
    )

    @Volatile private var closed = false
    private var cards: List<TemplateCard> = emptyList()
    private var current: Current? = null
    private var checks: TemplateResults? = null

    private fun live() {
        check(!closed && verified() && !closed)
    }

    fun list(): List<TemplateCard> {
        current = null
        checks = null
        cards = emptyList()
        live()
        val result = TemplateReview.cards(gateway.templates())
        live()
        cards = result
        return result
    }

    fun preview(
        card: TemplateCard,
        selection: TemplateSelection,
        upgrade: TemplateUpgrade? = null,
    ): TemplatePreview {
        current = null
        checks = null
        require(cards.any { it === card } && card.id == selection.template)
        require(selection.digest == null && selection.update == (upgrade != null))
        if (upgrade != null) {
            require(upgrade.template == card.id && upgrade.version == card.version)
            require(upgrade.entryId == selection.entryId && upgrade.repository == selection.repository)
        }
        val request = TemplateReview.request(selection)
        live()
        val installed = upgrade?.let(gateway::installedVersion)
        live()
        val result = TemplateReview.preview(gateway.preview(request), card, selection, upgrade)
        live()
        require(result.previous == installed)
        if (result.canInstall) current = Current(selection, upgrade, result)
        return result
    }

    /** Requires the same object whose full diff and costs were presented. */
    fun confirm(reviewed: TemplatePreview): TemplateReceipt {
        val selected = checkNotNull(current)
        current = null
        checks = null
        check(reviewed === selected.preview && reviewed.canInstall && !reviewed.proposal)
        live()
        selected.upgrade?.let { check(gateway.installedVersion(it) == reviewed.previous) }
        val request = TemplateReview.request(selected.selection.copy(digest = reviewed.digest))
        live()
        val result = TemplateReview.receipt(gateway.install(request), reviewed, selected.upgrade)
        live()
        return result
    }

    fun checks(id: String): TemplateResults {
        discard()
        require(TemplateReview.id(id))
        live()
        val result = TemplateResults.read(id, gateway.checks(id))
        live()
        checks = result
        return result
    }

    fun report(id: String): TemplateReport {
        discard()
        require(TemplateReview.id(id))
        live()
        val result = TemplateReport.read(id, gateway.report(id))
        live()
        return result
    }

    /** Consume the displayed version before attempting either write, even on an uncertain result. */
    fun change(view: TemplateResults, row: TemplateCheckResult, finding: TemplateFinding?): TemplateResults {
        val shown = checks
        discard()
        require(view === shown)
        val request = view.change(row, finding)
        live()
        if (finding == null) gateway.resume(request) else gateway.mark(request)
        return checks(view.programId)
    }

    fun discard() {
        current = null
        checks = null
    }

    override fun close() {
        closed = true
        current = null
        checks = null
        cards = emptyList()
    }
}

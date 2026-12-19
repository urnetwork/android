package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.settings.disclosures.PersonalDisclosure
import com.bringyour.network.ui.settings.disclosures.PersonalDisclosureReceipt
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Mobile operations on the current enrollment. Opening Talk never supplies a message. */
internal interface SkillGateway {
    fun featured(): String
    fun installed(name: String): String
    fun detect(request: String): String
    fun get(request: String): String
    fun reviewUpdate(request: String): String
    fun update(request: String): String
    fun reviewRemoval(name: String): String
    fun remove(request: String)
    fun warning(name: String): String
    fun keep(request: String)
    fun talk(request: String): String
    fun control(request: String): String
    fun disclosures(): PersonalDisclosureReceipt
}

/** Each page is an identity. A replacement, error or navigation retires its action. */
internal sealed interface SkillPage {
    data object Busy : SkillPage
    data object Failed : SkillPage
    data object Done : SkillPage
    class Gallery(val cards: List<SkillCard>, val installed: List<SkillProgress>) : SkillPage
    class Link(val input: String) : SkillPage
    class Review(
        val source: String,
        val card: SkillCard?,
        val preview: SkillPreview,
        val settings: JsonObject,
        val original: SkillReference? = null,
        val archive: String? = null,
    ) : SkillPage
    class Edit(val shown: SkillReference, val source: String, val original: SkillReference?, val settings: JsonObject) : SkillPage
    class Control(val detail: Detail, val effect: SkillEffect) : SkillPage
    class Talk(val agent: String) : SkillPage
    class Raise(val detail: Detail, val budget: SkillBudget, val amount: Long) : SkillPage
    class Raised(val current: SkillBudget, val pending: Boolean) : SkillPage
    class Detail(val state: SkillProgress, val warning: SkillWarning?) : SkillPage
    class Changes(val update: SkillUpdate) : SkillPage
    class Compare(val changes: Changes, val file: SkillComparison) : SkillPage
    class Notices(
        val next: SkillPage,
        val receipt: PersonalDisclosureReceipt,
        val shown: List<PersonalDisclosure>,
    ) : SkillPage
    class Removal(val current: SkillReference, val action: SkillRemoval) : SkillPage
    class Keep(val current: SkillReference, val warning: SkillWarning) : SkillPage
    class Result(val receipt: SkillProgress) : SkillPage
}

/** One worker, member, network and device. Disclosures are separate from confirming the effect. */
internal class SkillSession(
    private val gateway: SkillGateway,
    private val verified: () -> Boolean,
) : AutoCloseable {
    @Volatile private var closed = false
    private var current: SkillPage? = null
    var reach: String = ""
        private set

    private fun active(): Boolean = !closed && verified() && !closed
    private fun live() = check(active())

    private fun take(page: SkillPage) {
        check(page === current)
        current = null
        live()
    }

    private fun <T : SkillPage> show(page: T): T {
        live()
        current = page
        return page
    }

    fun gallery(): SkillPage.Gallery {
        current = null
        live()
        val cards = SkillReplies.cards(gateway.featured())
        live()
        val installed = SkillReplies.installed(gateway.installed(""))
        return show(SkillPage.Gallery(cards, installed))
    }

    fun link(page: SkillPage.Gallery, input: String = ""): SkillPage.Link {
        take(page)
        return show(SkillPage.Link(input))
    }

    /** The reference comes back from the native detector. The only editable values are options. */
    fun detect(page: SkillPage, source: String, card: SkillCard?, settings: JsonObject = JsonObject(emptyMap())): SkillPage {
        take(page)
        val original = (page as? SkillPage.Review)?.original
        when (page) {
            is SkillPage.Gallery -> {
                require(card != null && card.skill.name == source && page.cards.any { it === card })
                require(page.installed.none { it.reference?.name == source })
            }
            is SkillPage.Link -> require(card == null)
            is SkillPage.Review -> require(page.card === card && page.source == source && page.archive == null)
            else -> error("Review no longer available")
        }
        return review(source, card, settings, original, (page as? SkillPage.Review)?.preview?.data?.reference)
    }

    fun receive(archive: SkillPreview, digest: String): SkillPage {
        live()
        require(archive.data.reference.values.featured == null && current == null)
        SkillReplies.verifiedDigest(digest)
        return withNotices(SkillPage.Review(archive.data.reference.values.source, null, archive, JsonObject(emptyMap()), archive = digest))
    }

    fun change(page: SkillPage): SkillPage.Edit {
        take(page)
        val empty = JsonObject(emptyMap())
        val edit = when (page) {
            is SkillPage.Review -> {
                require(page.archive == null)
                val shown = page.preview.data.reference
                if (page.card != null) SkillPage.Edit(shown, shown.name, shown, empty)
                else SkillPage.Edit(shown, page.source, page.original, page.settings)
            }
            is SkillPage.Detail -> {
                val shown = checkNotNull(page.state.reference)
                requireCurrent(shown)
                SkillPage.Edit(shown, shown.name, shown, empty)
            }
            else -> error("No editable import")
        }
        return show(edit)
    }

    fun revise(page: SkillPage.Edit, settings: JsonObject): SkillPage {
        take(page)
        return review(page.source, null, settings, page.original, page.shown)
    }

    private fun review(
        source: String,
        card: SkillCard?,
        settings: JsonObject,
        original: SkillReference?,
        prior: SkillReference?,
    ): SkillPage {
        SkillReplies.identity(source)
        require(source.length <= 4096 && (card == null || settings.isEmpty()))
        if (original != null) {
            val name = settings.getValue("name").jsonPrimitive.content
            require(source == original.name && name != original.name && validSkillName(name))
            if (original.enclave.isNotEmpty()) requireCurrent(original)
        }
        val request = buildJsonObject {
            put("input", source)
            if (original != null) put("copy", checkNotNull(original.wire))
            if (settings.isNotEmpty()) put("options", settings)
        }
        live()
        val preview = SkillReplies.preview(gateway.detect(request.toString()), card)
        val next = preview.data.reference
        if (prior != null) {
            val before = prior.values
            val after = next.values
            require(before.source == after.source && before.commit == after.commit && before.tree == after.tree)
        }
        settings["name"]?.let { require(next.name == it.jsonPrimitive.content) }
        val choices = settings["items"]?.jsonObject.orEmpty()
        val items = preview.data.items.orEmpty()
        for ((path, enabled) in choices) {
            require(items.single { it.path == path }.enabled == enabled.jsonPrimitive.boolean)
        }
        if (original != null) {
            require(next.values.featured == null)
            require(items.filter { it.enabled }.map { it.path }.toSet() == next.values.on.toSet())
            for (item in items.filter { it.enabled }) {
                if (item.kind == "skill" && item.path in original.values.on) continue
                require(choices[item.path]?.jsonPrimitive?.boolean == true)
            }
        }
        return withNotices(SkillPage.Review(source, card, preview, settings, original))
    }

    private fun required(page: SkillPage): List<String> {
        val provider = when (page) {
            is SkillPage.Review -> page.preview.data.offer.provider
            is SkillPage.Changes -> page.update.after.offer.provider
            else -> error("No current offer")
        }
        return listOf("import:enclave", "enclave:" + provider)
    }

    private fun missing(page: SkillPage, receipt: PersonalDisclosureReceipt): List<PersonalDisclosure> =
        required(page).map { id -> receipt.catalogue.rows.single { it.id == id } }.filter {
            if (!it.covered && it.asks) {
                require(it.canAcknowledge)
                true
            } else false
        }

    private fun withNotices(page: SkillPage): SkillPage {
        live()
        val receipt = gateway.disclosures()
        val pending = missing(page, receipt)
        reach = receipt.catalogue.rows.single { it.id == "import:enclave" }.summary
        if (pending.isEmpty()) return show(page)
        return show(SkillPage.Notices(page, receipt, pending))
    }

    /** Continue acknowledges only the notices that were shown. The approval remains a fresh gesture. */
    fun acknowledge(page: SkillPage.Notices): SkillPage {
        take(page)
        page.shown.forEach {
            live()
            page.receipt.apply(it, acknowledgment = false, active = ::active)
            live()
            page.receipt.apply(it, acknowledgment = true, active = ::active)
        }
        live()
        require(missing(page.next, gateway.disclosures()).isEmpty())
        return show(page.next)
    }

    fun get(page: SkillPage.Review): SkillPage.Result {
        take(page)
        require(missing(page, gateway.disclosures()).isEmpty())
        page.original?.takeIf { it.enclave.isNotEmpty() }?.let { requireCurrent(it) }
        val request = page.preview.confirmation()
        live()
        val result = SkillReplies.progress(gateway.get(request))
        result.reference?.let {
            val expected = page.preview.data.reference
            require(SkillReplies.matchesReceipt(expected, it))
        }
        return show(SkillPage.Result(result))
    }

    private fun requireCurrent(ref: SkillReference): SkillProgress {
        live()
        val latest = SkillReplies.installed(gateway.installed(ref.name)).single()
        require(SkillReplies.same(ref, checkNotNull(latest.reference)))
        live()
        return latest
    }

    fun detail(page: SkillPage.Gallery, state: SkillProgress): SkillPage.Detail {
        take(page)
        require(page.installed.any { it === state })
        val ref = checkNotNull(state.reference)
        return detail(ref)
    }

    fun detail(ref: SkillReference): SkillPage.Detail {
        current = null
        val latest = requireCurrent(ref)
        val warning = warning(ref)
        live()
        reach = gateway.disclosures().catalogue.rows.single { it.id == "import:enclave" }.summary
        return show(SkillPage.Detail(latest, warning))
    }

    /** A failed warning read fails this refresh as a whole. Retain verified rows for the same owner. */
    fun installed(): List<SkillPage.Detail> {
        live()
        return SkillReplies.installed(gateway.installed("")).map { state ->
            SkillPage.Detail(state, warning(checkNotNull(state.reference)))
        }.also { live() }
    }

    private fun warning(ref: SkillReference): SkillWarning? {
        live()
        val warning = if (ref.values.featured != null) {
            SidecarJson.decodeFromString<SkillWarning?>(gateway.warning(ref.name))
        } else null
        if (warning != null) {
            val item = warning.withdrawal
            require(item.name == ref.name && warning.commit == ref.values.commit && warning.commit in item.commits)
            require(item.code in setOf("security", "ownership", "dead-repository"))
            SkillReplies.identity(item.reason)
            SkillReplies.verifiedDigest(warning.digest)
        }
        return warning
    }

    fun talk(page: SkillPage.Detail): SkillPage.Talk {
        take(page)
        val ref = checkNotNull(page.state.reference)
        val allowed = checkNotNull(page.state.live)
        require(allowed.talk)
        val latest = checkNotNull(requireCurrent(ref).live)
        require(latest.talk && latest.review == allowed.review && latest.session == allowed.session)
        val request = buildJsonObject {
            put("input", ref.name)
            put("session", checkNotNull(allowed.session))
            put("review", checkNotNull(allowed.review))
        }
        live()
        val agent = gateway.talk(request.toString())
        require(ProgramsJson.validId(agent))
        return show(SkillPage.Talk(agent))
    }

    /** Both taps require the exact installation, month, usage and enrolled service review. */
    private fun currentRaise(page: SkillPage.Detail, amount: Long): SkillEffect {
        val shown = checkNotNull(page.state.live)
        val budget = checkNotNull(shown.budget)
        val offer = checkNotNull(shown.raise)
        require(amount > budget.limit && budget.spent >= budget.limit)
        val current = checkNotNull(requireCurrent(checkNotNull(page.state.reference)).live)
        require(current.budget == budget && current.raise == offer)
        return offer
    }

    fun reviewLimit(page: SkillPage.Detail, amount: Long): SkillPage.Raise {
        take(page)
        currentRaise(page, amount)
        return show(SkillPage.Raise(page, checkNotNull(page.state.live?.budget), amount))
    }

    /** Only the enrolled service can identify this installation's billing subject. */
    fun raise(page: SkillPage.Raise): SkillPage.Raised {
        take(page)
        val ref = checkNotNull(page.detail.state.reference)
        val offer = currentRaise(page.detail, page.amount)
        val request = buildJsonObject {
            put("input", ref.name)
            put("action", offer.action)
            put("review", offer.review)
            put("amount_nano_usd", page.amount)
        }
        live()
        val receipt = SkillReplies.raiseResponse(gateway.control(request.toString()))
        require(SkillReplies.same(ref, checkNotNull(receipt.reference)))
        val result = checkNotNull(receipt.live)
        val pending = when (result.raiseOutcome) {
            "approval_pending" -> true
            "done" -> false
            else -> error("No budget decision")
        }
        val effective = if (pending) page.budget.limit else page.amount
        fun checkedBudget(view: SkillLive): SkillBudget {
            require(view.actions.none { it.review == offer.review })
            val current = checkNotNull(view.budget)
            require(current.period == page.budget.period && current.limit == effective)
            return current
        }
        checkedBudget(result)
        val refreshed = checkedBudget(checkNotNull(requireCurrent(ref).live))
        return show(SkillPage.Raised(refreshed, pending))
    }

    fun propose(page: SkillPage.Detail, effect: SkillEffect): SkillPage.Control {
        take(page)
        require(effect.action != "raise" && page.state.live?.actions?.any { it === effect } == true)
        val ref = checkNotNull(page.state.reference)
        require(effect in requireCurrent(ref).live?.actions.orEmpty())
        return show(SkillPage.Control(page, effect))
    }

    fun confirm(page: SkillPage.Control): SkillPage.Result {
        take(page)
        val ref = checkNotNull(page.detail.state.reference)
        val current = requireCurrent(ref)
        require(page.effect.action != "raise" && page.effect in current.live?.actions.orEmpty())
        val request = buildJsonObject {
            put("input", ref.name)
            put("action", page.effect.action)
            put("review", page.effect.review)
        }
        live()
        val result = SkillReplies.progress(gateway.control(request.toString()))
        require(SkillReplies.same(ref, checkNotNull(result.reference)))
        return show(SkillPage.Result(result))
    }

    fun changes(page: SkillPage.Detail): SkillPage {
        take(page)
        val current = checkNotNull(page.state.reference)
        requireCurrent(current)
        val request = buildJsonObject { put("input", current.name) }
        val update = SkillReplies.update(gateway.reviewUpdate(request.toString()), current)
        return withNotices(SkillPage.Changes(update))
    }

    fun file(page: SkillPage.Changes, item: SkillFileChange): SkillPage.Compare {
        take(page)
        val update = page.update
        require(update.files.orEmpty().any { it === item })
        requireCurrent(update.before)
        val request = buildJsonObject {
            put("input", update.before.name)
            put("reviewed", update.digest)
            put("path", item.path)
        }
        val comparison = SkillReplies.update(gateway.reviewUpdate(request.toString()), update.before, item.path)
        require(comparison.digest == update.digest)
        return show(SkillPage.Compare(page, checkNotNull(comparison.file)))
    }

    fun backToChanges(page: SkillPage.Compare): SkillPage.Changes {
        take(page)
        return show(page.changes)
    }

    fun update(page: SkillPage.Changes, licenceReviewed: Boolean): SkillPage.Result {
        take(page)
        val change = page.update
        require(licenceReviewed == change.needsLicence)
        requireCurrent(change.before)
        require(missing(page, gateway.disclosures()).isEmpty())
        val request = buildJsonObject {
            put("input", change.before.name)
            put("reviewed", change.digest)
            if (licenceReviewed) put("licence_reviewed", true)
        }
        live()
        val result = SkillReplies.progress(gateway.update(request.toString()))
        val after = checkNotNull(result.reference)
        require(SkillReplies.matchesReceipt(change.after.reference, after))
        require(after.enclave != change.before.enclave && result.phase == "ready")
        return show(SkillPage.Result(result))
    }

    fun removal(page: SkillPage.Detail): SkillPage.Removal {
        take(page)
        val current = checkNotNull(page.state.reference)
        requireCurrent(current)
        val review = SidecarJson.decodeFromString<SkillRemoval>(gateway.reviewRemoval(current.name))
        require(review.name == current.name && review.enclave == current.enclave && review.commit == current.values.commit)
        SkillReplies.verifiedDigest(review.digest)
        return show(SkillPage.Removal(current, review))
    }

    fun remove(page: SkillPage.Removal): SkillPage {
        take(page)
        requireCurrent(page.current)
        gateway.remove(buildJsonObject {
            put("input", page.current.name)
            put("reviewed", page.action.digest)
        }.toString())
        return show(SkillPage.Done)
    }

    fun reviewKeep(page: SkillPage.Detail): SkillPage.Keep {
        take(page)
        return show(SkillPage.Keep(checkNotNull(page.state.reference), checkNotNull(page.warning)))
    }

    fun keep(page: SkillPage.Keep): SkillPage {
        take(page)
        requireCurrent(page.current)
        val warning = SidecarJson.decodeFromString<SkillWarning>(gateway.warning(page.current.name))
        require(warning.digest == page.warning.digest && warning.withdrawal.reason == page.warning.withdrawal.reason)
        live()
        gateway.keep(buildJsonObject {
            put("input", page.current.name)
            put("reviewed", page.warning.digest)
            put("reason", page.warning.withdrawal.reason)
        }.toString())
        return show(SkillPage.Done)
    }

    override fun close() { closed = true }
}

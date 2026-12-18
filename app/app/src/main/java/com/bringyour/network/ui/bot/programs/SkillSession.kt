package com.bringyour.network.ui.bot.programs

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.settings.disclosures.PersonalDisclosure
import com.bringyour.network.ui.settings.disclosures.PersonalDisclosureReceipt
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Mobile operations on the current enrollment. Only the four acts below can write an import. */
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
    ) : SkillPage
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
        when (page) {
            is SkillPage.Gallery -> {
                require(card != null && card.skill.name == source && page.cards.any { it === card })
                require(page.installed.none { it.reference?.name == source })
            }
            is SkillPage.Link -> require(card == null)
            is SkillPage.Review -> require(page.card === card && page.source == source)
            else -> error("Review no longer available")
        }
        SkillReplies.identity(source)
        require(source.length <= 4096 && (card == null || settings.isEmpty()))
        val request = buildJsonObject {
            put("input", source)
            if (settings.isNotEmpty()) put("options", settings)
        }
        val preview = SkillReplies.preview(gateway.detect(request.toString()), card)
        return withNotices(SkillPage.Review(source, card, preview, settings))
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
        val request = page.preview.confirmation()
        live()
        val result = SkillReplies.progress(gateway.get(request))
        result.reference?.let {
            val expected = page.preview.data.reference
            require(it.name == expected.name && it.values.commit == expected.values.commit && it.values.tree == expected.values.tree)
        }
        return show(SkillPage.Result(result))
    }

    private fun requireCurrent(ref: SkillReference) {
        live()
        val latest = SkillReplies.installed(gateway.installed(ref.name)).single()
        require(SkillReplies.same(ref, checkNotNull(latest.reference)))
        live()
    }

    fun detail(page: SkillPage.Gallery, state: SkillProgress): SkillPage.Detail {
        take(page)
        require(page.installed.any { it === state })
        val ref = checkNotNull(state.reference)
        requireCurrent(ref)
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
        return show(SkillPage.Detail(state, warning))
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
        require(after.name == change.before.name && after.values.commit == change.after.reference.values.commit)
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

package com.bringyour.network.ui.burner

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.sidecar.checkedSidecarReply
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The sdk's mail answers and the requests it takes, as JSON text
 * (sidecar_mail_book.go, sidecar_mail_inbox.go). Text that is not the answer
 * it should be is a failed read, never an empty one: an empty book would ask
 * a person for an address they already have.
 */
internal object BurnerJson {
    /** Book().State. */
    fun book(json: String): BurnerRead<BurnerBook> = read {
        val state = SidecarJson.decodeFromString<BookJson>(checkedSidecarReply(json))
        require(state.coverage.isNotEmpty()) { "a book without its coverage" }
        BurnerBook(
            coverage = when (state.coverage) {
                COVERAGE_INDEXER -> BurnerCoverage.INDEXER
                COVERAGE_NONE -> BurnerCoverage.NONE
                // a word the app does not know claims no indexer, as in the sdk
                else -> BurnerCoverage.FOREGROUND_ONLY
            },
            coverageCopy = state.coverageCopy,
            addresses = requireNotNull(state.addresses) { "a book without its addresses" }.mapNotNull { address ->
                val kind = when (address.kind) {
                    "admin" -> BurnerAddressKind.ADMIN
                    "id" -> BurnerAddressKind.ID
                    "agent" -> BurnerAddressKind.AGENT
                    else -> null
                }
                if (kind == null || address.address.isEmpty()) {
                    null
                } else {
                    BurnerAddress(address = address.address, kind = kind, known = address.known, mine = address.mine)
                }
            },
            groups = requireNotNull(state.groups) { "a book without its groups" }
                .filter { it.address.isNotEmpty() }
                .map { group ->
                    BurnerGroup(
                        address = group.address,
                        localPart = group.localPart,
                        known = group.known,
                        manages = group.manages,
                        members = group.members.orEmpty().map { member ->
                            BurnerMember(
                                memberId = member.memberId,
                                me = member.me,
                                addresses = member.addresses.orEmpty(),
                            )
                        },
                        repoId = group.repoId,
                    )
                },
            categories = requireNotNull(state.categories) { "a book without its categories" }
                .filter { it.label.isNotEmpty() }
                .map { category ->
                    BurnerCategory(
                        label = category.label,
                        domain = category.domain,
                        addresses = category.addresses.orEmpty(),
                        state = when (category.state) {
                            "live" -> BurnerCategoryState.LIVE
                            "paused" -> BurnerCategoryState.PAUSED
                            "burned" -> BurnerCategoryState.BURNED
                            else -> BurnerCategoryState.UNKNOWN
                        },
                        sites = category.sites.orEmpty().map { site ->
                            BurnerSite(
                                entryId = site.entryId,
                                address = site.address,
                                title = site.title,
                                urls = site.urls.orEmpty(),
                                hasPassword = site.hasPassword,
                                hasNotes = site.hasNotes,
                                hasCode = site.hasTotp,
                                burned = site.state == "burned",
                                username = site.username,
                            )
                        },
                        createdMillis = category.createdMillis,
                    )
                },
            people = requireNotNull(state.people) { "a book without its people" }.map { person ->
                BurnerPerson(
                    memberId = person.memberId, role = person.role, me = person.me,
                    addresses = person.addresses.orEmpty(),
                )
            },
            unavailable = state.unavailable.orEmpty().mapNotNull { missing ->
                BurnerBookPart.entries.firstOrNull { it.word == missing.part }
                    ?.let { it to BurnerFailure(missing.code, missing.message) }
            }.toMap(),
        )
    }

    /** Inbox().State: the counts, or why they could not be read. */
    fun unread(json: String): BurnerRead<BurnerUnread> {
        val state = try {
            SidecarJson.decodeFromString<UnreadJson>(checkedSidecarReply(json))
        } catch (e: Exception) {
            return malformed(e)
        }
        state.unavailable.orEmpty().firstOrNull()?.let {
            return BurnerRead.Failed(BurnerFailure(it.code, it.message))
        }
        return read {
            val inboxes = requireNotNull(state.inboxes) { "counts without All inboxes" }
            require(0 <= inboxes) { "a count below 0" }
            BurnerUnread(
                addresses = requireNotNull(state.addresses) { "counts without their addresses" }
                    .associate { it.address.lowercase() to checkedCount(it.unread) },
                categories = requireNotNull(state.burners) { "counts without their categories" }
                    .associate { it.label to checkedCount(it.unread) },
                inboxes = inboxes,
                complete = requireNotNull(state.complete) { "counts without complete" },
                newestMillis = state.newestMillis.coerceAtLeast(0),
            )
        }
    }

    /** Inbox().Status. */
    fun status(json: String): BurnerRead<BurnerMailStatus> = answer(json) {
        SidecarJson.decodeFromString(StatusAnswerJson, json)
    }

    /** Book().Codes. The sdk leaves the list out where there are none. */
    fun codes(json: String): BurnerRead<List<BurnerCode>> = answer(json) {
        val answer = SidecarJson.decodeFromString<CodesAnswerJson>(json)
        require(answer.ok == true) { "codes without ok" }
        answer.codes.orEmpty().filterNotNull().filter { it.code.isNotEmpty() }.map { code ->
            BurnerCode(
                code = code.code,
                fromLogin = code.source == CODE_SOURCE_VAULT,
                entryId = code.entryId,
                address = code.address,
                timeMillis = code.timeMillis.coerceAtLeast(0),
                expiresMillis = code.expiresMillis.coerceAtLeast(0),
            )
        }
    }

    /** Book().CheckAddress. */
    fun check(json: String): BurnerRead<BurnerAddressCheck> = answer(json) {
        val check = SidecarJson.decodeFromString<CheckAnswerJson>(json)
        BurnerAddressCheck(
            address = check.address,
            available = requireNotNull(check.available) { "a check without its verdict" },
            reason = check.reason,
        )
    }

    /** Book().CreateAddress' request. */
    fun createAddressRequest(localPart: String): String = buildJsonObject {
        put("local_part", localPart)
    }.toString()

    // Both the reads below and SdkBurnerMail.act classify a refusal or
    // approval before any method-specific payload is read.
    fun action(json: String): SidecarAnswer = try {
        SidecarAnswers.ofJson(checkedSidecarReply(json))
    } catch (_: IllegalArgumentException) {
        SidecarAnswer.Refused(SidecarAnswers.CODE_MALFORMED_ANSWER, "")
    }

    // an answer whose refusal is {"ok": false, "code", "message"}
    internal fun <T> answer(json: String, decode: () -> T): BurnerRead<T> =
        when (val answer = action(json)) {
            is SidecarAnswer.Done -> read(decode)
            is SidecarAnswer.Refused -> BurnerRead.Failed(BurnerFailure(answer.code, answer.message))
            // a read that waits on people is none the sdk documents
            else -> BurnerRead.Failed(BurnerFailure(SidecarAnswers.CODE_MALFORMED_ANSWER, ""))
        }

    private fun <T> read(decode: () -> T): BurnerRead<T> = try {
        BurnerRead.Ok(decode())
    } catch (e: Exception) {
        malformed(e)
    }

    // the decoder's own words can quote the text it read, which holds the
    // person's addresses and codes: none of it is kept
    private fun malformed(e: Exception): BurnerRead.Failed =
        BurnerRead.Failed(BurnerFailure(SidecarAnswers.CODE_MALFORMED_ANSWER, ""))

    private fun checkedCount(count: Int): Int {
        require(0 <= count) { "a count below 0" }
        return count
    }

    private const val COVERAGE_INDEXER = "indexer"
    private const val COVERAGE_NONE = "none"
    private const val CODE_SOURCE_VAULT = "vault"
}

@Serializable
private class BookJson(
    val coverage: String = "",
    @SerialName("coverage_copy") val coverageCopy: String = "",
    val addresses: List<AddressJson>? = null,
    val groups: List<GroupJson>? = null,
    val categories: List<CategoryJson>? = null,
    val people: List<PersonJson>? = null,
    val unavailable: List<UnavailableJson>? = null,
)

@Serializable
private class AddressJson(
    val address: String = "",
    val kind: String = "",
    val known: Boolean = false,
    val mine: Boolean = false,
)

@Serializable
private class GroupJson(
    val address: String = "",
    @SerialName("local_part") val localPart: String = "",
    @SerialName("repo_id") val repoId: String = "",
    val known: Boolean = false,
    val manages: Boolean = false,
    val members: List<MemberJson>? = null,
)

@Serializable
private class MemberJson(
    @SerialName("member_id") val memberId: String = "",
    val me: Boolean = false,
    val addresses: List<String>? = null,
)

@Serializable
private class CategoryJson(
    val label: String = "",
    val domain: String = "",
    val addresses: List<String>? = null,
    val state: String = "",
    val sites: List<SiteJson>? = null,
    @SerialName("created_millis") val createdMillis: Long = 0,
)

@Serializable
private class SiteJson(
    @SerialName("entry_id") val entryId: String = "",
    val address: String = "",
    val title: String = "",
    val username: String = "",
    val urls: List<String>? = null,
    @SerialName("has_password") val hasPassword: Boolean = false,
    @SerialName("has_notes") val hasNotes: Boolean = false,
    @SerialName("has_totp") val hasTotp: Boolean = false,
    val state: String = "",
)

@Serializable
private class PersonJson(
    @SerialName("member_id") val memberId: String = "",
    val role: String = "",
    val me: Boolean = false,
    val addresses: List<String>? = null,
)

@Serializable
private class UnavailableJson(
    val part: String = "",
    val code: String = "",
    val message: String = "",
)

@Serializable
private class UnreadJson(
    val addresses: List<UnreadAddressJson>? = null,
    val burners: List<UnreadBurnerJson>? = null,
    val inboxes: Int? = null,
    val complete: Boolean? = null,
    @SerialName("newest_time_millis") val newestMillis: Long = 0,
    val unavailable: List<UnavailableJson>? = null,
)

@Serializable
private class UnreadAddressJson(
    val address: String = "",
    val unread: Int = 0,
)

@Serializable
private class UnreadBurnerJson(
    val label: String = "",
    val unread: Int = 0,
)

@OptIn(ExperimentalSerializationApi::class)
private object StatusAnswerJson : DeserializationStrategy<BurnerMailStatus> {
    override val descriptor = buildClassSerialDescriptor("BurnerStatusAnswer") {
        element("status", StatusJson.descriptor)
    }

    override fun deserialize(decoder: Decoder): BurnerMailStatus = decoder.decodeStructure(descriptor) {
        require(decodeElementIndex(descriptor) == 0) { "no status" }
        val status = decodeSerializableElement(descriptor, 0, StatusJson)
        require(decodeElementIndex(descriptor) == CompositeDecoder.DECODE_DONE) { "duplicate status" }
        status
    }
}

/** Read the SDK's status directly from the stream to detect repeated fields. */
@OptIn(ExperimentalSerializationApi::class)
private object StatusJson : DeserializationStrategy<BurnerMailStatus> {
    override val descriptor = buildClassSerialDescriptor("BurnerMailStatus") {
        element<Boolean>("enabled")
        element<Boolean>("storage_full", isOptional = true)
        element("mail_indexer", JsonElement.serializer().descriptor, isOptional = true)
        element("mail_indexer_known", JsonElement.serializer().descriptor, isOptional = true)
        element("indexer_notice", JsonElement.serializer().descriptor, isOptional = true)
    }

    override fun deserialize(decoder: Decoder): BurnerMailStatus = decoder.decodeStructure(descriptor) {
        var enabled: Boolean? = null
        var storageFull = false
        var indexer: Boolean? = null
        var indexerKnown = false
        var indexerNotice = ""
        val seen = mutableSetOf<String>()
        var field = decodeElementIndex(descriptor)
        while (field != CompositeDecoder.DECODE_DONE) {
            val name = descriptor.getElementName(field)
            require(seen.add(name)) { "duplicate status field" }
            when (name) {
                "enabled" -> enabled = decodeBooleanElement(descriptor, field)
                "storage_full" -> storageFull = decodeBooleanElement(descriptor, field)
                "mail_indexer" -> {
                    indexer = decodeSerializableElement(descriptor, field, JsonElement.serializer()).explicitBoolean()
                }
                "mail_indexer_known" -> {
                    indexerKnown = decodeSerializableElement(descriptor, field, JsonElement.serializer()).explicitBoolean() == true
                }
                "indexer_notice" -> {
                    indexerNotice = noticeText(decodeSerializableElement(descriptor, field, JsonElement.serializer()))
                }
            }
            field = decodeElementIndex(descriptor)
        }
        BurnerMailStatus(
            enabled = requireNotNull(enabled) { "a status without enabled" },
            storageFull = storageFull,
            mailIndexer = indexer.takeIf { indexerKnown },
            indexerNotice = indexerNotice,
        )
    }

    /** The notice's words. One that names an enclave without them is refused, never left out. */
    private fun noticeText(notice: JsonElement): String {
        if (notice is JsonNull) return ""
        val text = (notice as? JsonObject)?.get("text") as? JsonPrimitive
        return requireNotNull(text?.takeIf { it.isString && it.content.isNotBlank() }) { "an indexer notice without its words" }.content
    }
}

private fun JsonElement.explicitBoolean(): Boolean? =
    when ((this as? JsonPrimitive)?.takeUnless { it.isString }?.content) {
        "true" -> true
        "false" -> false
        else -> null
    }

@Serializable
private class CodesAnswerJson(
    val ok: Boolean? = null,
    val codes: List<CodeJson?>? = null,
)

@Serializable
private class CodeJson(
    val code: String = "",
    val source: String = "",
    @SerialName("entry_id") val entryId: String = "",
    val address: String = "",
    @SerialName("time_millis") val timeMillis: Long = 0,
    @SerialName("expires_millis") val expiresMillis: Long = 0,
)

@Serializable
private class CheckAnswerJson(
    val address: String = "",
    val available: Boolean? = null,
    val reason: String = "",
)

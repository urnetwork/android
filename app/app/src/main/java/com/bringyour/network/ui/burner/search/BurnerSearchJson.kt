package com.bringyour.network.ui.burner.search

import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.burner.BurnerJson
import com.bringyour.network.ui.burner.BurnerIndexerState
import com.bringyour.network.ui.burner.BurnerRead
import java.security.MessageDigest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The sdk's answers search reads, and the words it names things with
 * (sidecar_mail_book.go, sidecar_mail_inbox.go, sidecar_search_types.go,
 * sidecar_search_remote_host.go). Text that is not the answer it should be is
 * a failed read, never an empty one.
 */
internal object BurnerSearchJson {
    /** Book().State, with the repo each group's mail is in. */
    fun book(json: String): BurnerRead<BurnerSearchBook> = when (val read = BurnerJson.book(json)) {
        is BurnerRead.Failed -> read
        is BurnerRead.Ok -> BurnerRead.Ok(BurnerSearchBook(read.value, groupRepos(json)))
    }

    /** Inbox().List of every folder but the trash. */
    fun landings(json: String): BurnerRead<BurnerLandingPage> = BurnerJson.answer(json) {
        val page = SidecarJson.decodeFromString<LandingPageJson>(json)
        require(page.ok == true) { "a page without ok" }
        BurnerLandingPage(
            messages = requireNotNull(page.messages) { "a page without its messages" }.map { message ->
                require(message.id.isNotEmpty() && message.repoId.isNotEmpty()) { "a message without its id or repo" }
                BurnerLanding(
                    id = message.id,
                    repoId = message.repoId.lowercase(),
                    landed = BurnerLanded(address = message.address, burnerLabel = message.burnerLabel),
                    group = message.addressKind == ADDRESS_KIND_GROUP,
                    timeMillis = message.timeMillis.coerceAtLeast(0),
                )
            },
            nextCursor = page.nextCursor,
            unreadable = page.unreadable > 0,
        )
    }

    /** Inbox().List's request for [landings]: no selection takes every message. */
    fun landingsRequest(cursor: String, limit: Int): String = buildJsonObject {
        put("folder", FOLDER_ALL)
        if (cursor.isNotEmpty()) {
            put("cursor", cursor)
        }
        put("limit", limit)
    }.toString()

    // the group repos a book names; a book that names none, or that this
    // cannot read, names none
    private fun groupRepos(json: String): Map<String, String> = runCatching {
        SidecarJson.decodeFromString<GroupReposJson>(json).groups.orEmpty()
            .filter { it.address.isNotEmpty() && it.repoId.isNotEmpty() }
            .associate { it.address.lowercase() to it.repoId.lowercase() }
    }.getOrDefault(mapOf())

    // the folder of every message but the trash's
    private const val FOLDER_ALL = "all"

    // what the core calls a group's address (mailInboxKindWord)
    private const val ADDRESS_KIND_GROUP = "group"
}

@Serializable
private class GroupReposJson(
    val groups: List<GroupRepoJson>? = null,
)

@Serializable
private class GroupRepoJson(
    val address: String = "",
    @SerialName("repo_id") val repoId: String = "",
)

@Serializable
private class LandingPageJson(
    val ok: Boolean? = null,
    val messages: List<LandingJson>? = null,
    @SerialName("next_cursor") val nextCursor: String = "",
    val unreadable: Int = 0,
)

@Serializable
private class LandingJson(
    val id: String = "",
    @SerialName("repo_id") val repoId: String = "",
    val address: String = "",
    @SerialName("address_kind") val addressKind: String = "",
    @SerialName("burner_label") val burnerLabel: String = "",
    @SerialName("time_millis") val timeMillis: Long = 0,
)

/**
 * The sdk's words for search, as its format values spell them. A word the app
 * does not know is read as the one that claims the least: a hit as unknown,
 * an indexer's state as unknown, no wait, no remote state.
 */
internal object BurnerSearchWords {
    fun indexerState(word: String?): BurnerIndexerState = when (word) {
        "online" -> BurnerIndexerState.ONLINE
        "busy" -> BurnerIndexerState.BUSY
        "unreachable" -> BurnerIndexerState.UNREACHABLE
        else -> BurnerIndexerState.UNKNOWN
    }

    fun hitState(word: String?): BurnerHitState = when (word) {
        "verified" -> BurnerHitState.VERIFIED
        "confirmed" -> BurnerHitState.CONFIRMED
        "possible" -> BurnerHitState.POSSIBLE
        "near" -> BurnerHitState.NEAR
        "unmatched" -> BurnerHitState.UNMATCHED
        else -> BurnerHitState.UNKNOWN
    }

    fun waiting(word: String?): BurnerSearchWaiting = when (word) {
        "metered" -> BurnerSearchWaiting.METERED
        "offline" -> BurnerSearchWaiting.OFFLINE
        "update" -> BurnerSearchWaiting.UPDATE
        else -> BurnerSearchWaiting.NONE
    }

    fun remote(word: String?): BurnerRemoteState = when (word) {
        "notice" -> BurnerRemoteState.NOTICE
        "asking" -> BurnerRemoteState.ASKING
        "answered" -> BurnerRemoteState.ANSWERED
        "partial" -> BurnerRemoteState.PARTIAL
        "fallback" -> BurnerRemoteState.FALLBACK
        "off" -> BurnerRemoteState.OFF
        else -> BurnerRemoteState.NONE
    }

    fun fallback(word: String?): BurnerFallback = when (word) {
        "none" -> BurnerFallback.NO_INDEXER
        "offline" -> BurnerFallback.OFFLINE
        "busy" -> BurnerFallback.BUSY
        "refused" -> BurnerFallback.REFUSED
        "unreachable" -> BurnerFallback.UNREACHABLE
        "off" -> BurnerFallback.OFF
        "notice" -> BurnerFallback.NOTICE
        else -> BurnerFallback.NONE
    }

    /** A page's code; a code the app does not know is a failure, never none. */
    fun code(word: String?): BurnerSearchCode = when (word) {
        null, "" -> BurnerSearchCode.NONE
        "SEARCH_UNAVAILABLE" -> BurnerSearchCode.UNAVAILABLE
        "SEARCH_INVALID" -> BurnerSearchCode.INVALID
        "SEARCH_BUSY" -> BurnerSearchCode.BUSY
        "SEARCH_EXPIRED" -> BurnerSearchCode.EXPIRED
        "SEARCH_REFUSED" -> BurnerSearchCode.REFUSED
        else -> BurnerSearchCode.FAILED
    }

    /** The remote mode GetStatus names; null for none, or one the app does not know. */
    fun mode(word: String?): BurnerSearchMode? = BurnerSearchMode.entries.firstOrNull { it.word == word }
}

/**
 * The id Inbox().Read takes for a hit's path, null for a path that is no
 * message's. A message's path is m/<yyyymm>/<h>/<n> (the core's
 * MailMessagePath): its month, two hex digits of the SHA-256 of n, and n, its
 * 16-byte id in lowercase base32 with no padding. Only the one spelling the
 * core makes is taken, and the id is <yyyymm>/<the id as a UUID>, as a list
 * names a message.
 */
internal fun burnerMessageIdOfPath(path: String): String? {
    val parts = path.split('/')
    if (parts.size != 4 || parts[0] != MESSAGE_FAMILY) {
        return null
    }
    val (month, shard, name) = Triple(parts[1], parts[2], parts[3])
    if (!burnerMailMonth(month)) {
        return null
    }
    val id = burnerBase32Decode(name) ?: return null
    if (id.size != ID_BYTE_COUNT || id.all { it == 0.toByte() } ||
        burnerBase32Encode(id) != name || burnerMailShard(name) != shard
    ) {
        return null
    }
    return "$month/${burnerUuid(id)}"
}

// m/: a message's raw bytes (MAIL-FORMAT.md)
private const val MESSAGE_FAMILY = "m"

// an id's bytes
private const val ID_BYTE_COUNT = 16

// the first month a path spells (mailYearMonthFirst)
private const val FIRST_MONTH = 197001

// <yyyymm>: six digits, a month from 01 to 12, from 197001 on (ParseMailYearMonth)
private fun burnerMailMonth(text: String): Boolean {
    if (text.length != 6 || !text.all { it in '0'..'9' }) {
        return false
    }
    val number = text.toInt()
    return FIRST_MONTH <= number && number % 100 in 1..12
}

// the evs token alphabet: lowercase base32 (evsTokenEncoding)
private const val BASE32 = "abcdefghijklmnopqrstuvwxyz234567"

private fun burnerBase32Decode(text: String): ByteArray? {
    val bytes = java.io.ByteArrayOutputStream()
    var buffer = 0
    var bits = 0
    for (char in text) {
        val value = BASE32.indexOf(char)
        if (value < 0) {
            return null
        }
        buffer = (buffer shl 5) or value
        bits += 5
        if (8 <= bits) {
            bits -= 8
            bytes.write((buffer shr bits) and 0xff)
        }
    }
    return bytes.toByteArray()
}

private fun burnerBase32Encode(bytes: ByteArray): String {
    val text = StringBuilder()
    var buffer = 0
    var bits = 0
    for (byte in bytes) {
        buffer = (buffer shl 8) or (byte.toInt() and 0xff)
        bits += 8
        while (5 <= bits) {
            bits -= 5
            text.append(BASE32[(buffer shr bits) and 0x1f])
        }
    }
    if (0 < bits) {
        text.append(BASE32[(buffer shl (5 - bits)) and 0x1f])
    }
    return text.toString()
}

// two hex digits of the SHA-256 of a path's last name (MailShard)
private fun burnerMailShard(name: String): String {
    val first = MessageDigest.getInstance("SHA-256").digest(name.toByteArray(Charsets.UTF_8))[0].toInt() and 0xff
    return "%02x".format(first)
}

// the dashed form ids print in
private fun burnerUuid(bytes: ByteArray): String {
    val hex = bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}"
}

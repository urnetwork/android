package com.bringyour.network.ui.bot.files

import android.os.Handler
import android.os.Looper
import com.bringyour.sdk.DeviceLocal
import com.bringyour.sdk.FileEditorGuard
import com.bringyour.sdk.FileEditorListener
import com.bringyour.sdk.Sidecar
import com.bringyour.sdk.Sub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private fun JSONObject.listOfStrings(key: String): List<String> {
    val items = optJSONArray(key) ?: return emptyList()
    return List(items.length()) { items.getString(it) }
}

/** Malformed replies fail as a whole. No partial editor state is published. */
internal fun botFileCards(reply: String): BotFileCards {
    val data = JSONObject(reply)
    val cards = data.getJSONArray("cards")
    return BotFileCards(
        items = List(cards.length()) { index ->
            val item = cards.getJSONObject(index)
            BotFileCard(
                path = item.getString("path"),
                name = item.getString("name"),
                location = item.getString("location"),
                size = item.getLong("size"),
                modifiedSeconds = item.optLong("changed_seconds"),
                writer = item.optString("writer"),
                preview = item.optString("preview"),
                why = item.optString("why"),
                readOnly = item.optString("read_only"),
                drafts = item.listOfStrings("draft_ids"),
                handOver = item.optBoolean("hand_over"),
                openIn = item.optString("open_in"),
                openOn = item.optString("open_on"),
            )
        },
        more = data.optInt("more"),
        coverage = data.listOfStrings("coverage"),
    )
}

/** Never accept a response for an unrelated editor. */
internal fun botFileRevision(reply: String, expected: String? = null): BotFileRevision {
    val data = JSONObject(reply)
    val id = data.getString("session_id")
    require(id.isNotEmpty() && (expected == null || expected == id))
    return BotFileRevision(
        session = id,
        path = data.getString("path"),
        version = data.getString("version"),
        text = data.getString("text"),
        state = data.getString("state"),
        readOnly = data.optString("read_only"),
        editByteCount = data.getInt("edit_byte_count"),
        intervalMillis = data.getLong("draft_interval_millis"),
        writer = data.optString("writer"),
        changedSeconds = data.optLong("changed_seconds"),
        waiter = data.optString("waiter"),
    )
}

/** Decode the versioned SDK snapshot as one unit. Keep Android resource choices local. */
internal fun botFileUi(version: Long, json: String): BotFileUi {
    val data = JSONObject(json)
    val selection = data.optJSONObject("selection") ?: return BotFileUi(version = version)
    val revision = data.optJSONObject("revision")?.let { botFileRevision(it.toString()) }
    return BotFileUi(
        version = version,
        selection = BotFileSelection(
            path = selection.optString("path"),
            query = selection.optString("query"),
            agent = selection.optString("agent_id"),
            host = selection.optString("host"),
            draft = selection.optString("draft_id"),
        ),
        busy = data.getBoolean("busy"),
        failed = data.getBoolean("failed"),
        cards = data.optJSONObject("cards")?.let { botFileCards(it.toString()) },
        list = selection.optBoolean("names_only"),
        revision = revision,
        text = data.getString("text"),
        cursor = data.getInt("cursor"),
        conflict = data.optJSONObject("conflict")?.let { botFileRevision(it.toString(), requireNotNull(revision).session) },
        dirty = data.getBoolean("dirty"),
        editable = data.getBoolean("editable"),
        undo = data.getBoolean("undo"),
        redo = data.getBoolean("redo"),
        waiter = data.getString("waiter"),
        query = data.getString("query"),
        matches = data.getInt("matches"),
        canSave = data.getBoolean("can_save"),
        canDiscard = data.getBoolean("can_discard"),
        canExport = data.getBoolean("can_export"),
        canList = data.getBoolean("can_list"),
        canAdvance = data.getBoolean("can_advance"),
    )
}

/** Own one native subscription and the picker belonging to this particular device. */
internal class BotFileSdk(
    private val device: DeviceLocal,
    private val sidecar: Sidecar,
    host: BotFileHost,
    private val observation: () -> Boolean,
    private val member: () -> Boolean,
) : BotFilePort {
    private val main = Handler(Looper.getMainLooper())
    private val controller = requireNotNull(device.openFileEditorViewController())
    private var sub: Sub? = null
    @Volatile private var revoked = false
    @Volatile private var closed = false

    init {
        val guard = object : FileEditorGuard {
            override fun verifyFileMember() = verified()
        }
        val picker = host.authorized(::current, ::verified)
        val attached = runCatching {
            sidecar.files().attachEditorWithHost(controller, guard, picker)
        }.getOrDefault(false)
        if (!attached) {
            device.closeFileEditorViewController(controller)
            error("Editor is unavailable")
        }
    }

    override fun current(): Boolean = !revoked && observation()

    /** Called by the SDK worker before reading or mutating the original enrollment. */
    private fun verified(): Boolean {
        if (current() && runCatching { member() }.getOrDefault(false) && current()) return true
        revoked = true
        return false
    }

    /** A finished message can request only an exact preview. This never
     * opens a session or selects a destination for a disclosure.
     */
    suspend fun preview(path: String, agent: String): BotFileCard? = withContext(Dispatchers.IO) {
        if (closed || !verified()) return@withContext null
        val request = JSONObject().put("path", path)
        if (!path.startsWith("ur://")) {
            if (agent.isEmpty()) return@withContext null
            request.put("agent_id", agent)
        }
        val result = runCatching {
            botFileCards(sidecar.files().card(request.toString())).items.singleOrNull()
        }.getOrNull()
        result?.takeIf { it.path == path && !closed && verified() }
    }

    /** Owner and originating device are both required. The card must name the draft
     * independently of any text or address supplied by the thread. */
    suspend fun previewDraft(path: String, agent: String, device: String, id: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!verified() || !Regex("[0-9a-f]{32}").matches(device)) return@withContext false
            val local = runCatching { sidecar.sidecarId?.idStr }.getOrNull() ?: return@withContext false
            if (local != device && local != device.substring(0, 8) + "-" + device.substring(8, 12) + "-" +
                device.substring(12, 16) + "-" + device.substring(16, 20) + "-" + device.substring(20)
            ) return@withContext false
            preview(path, agent)?.drafts?.count { it == id } == 1 && verified()
        }

    override fun observe(draw: (BotFileUi) -> Unit) {
        sub = controller.addListener(object : FileEditorListener {
            override fun onFileEditorChanged() {
                main.post {
                    if (closed) return@post
                    if (!current()) return@post draw(BotFileUi())
                    val snapshot = controller.getSnapshot()
                    val ui = runCatching { botFileUi(snapshot.version, snapshot.json) }.getOrElse {
                        revoked = true
                        BotFileUi()
                    }
                    draw(ui)
                }
            }
        })
        controller.start()
    }

    override fun close() {
        if (closed) return
        closed = true
        sub?.close()
        sub = null
        device.closeFileEditorViewController(controller)
    }

    override fun show(words: String, agent: String, exact: Boolean) = controller.show(words, agent, exact)
    override fun search(words: String, namesOnly: Boolean) = controller.search(words, namesOnly)
    override fun choose(path: String, draft: String) = controller.choose(path, draft)
    override fun edit(text: String, cursor: Int) = controller.edit(text, cursor.toLong())
    override fun history(forward: Boolean) = controller.history(forward)
    override fun find(query: String, advance: Boolean) = controller.find(query, advance)
    override fun save(choice: String) = controller.save(choice)
    override fun export(share: Boolean) = controller.export(share)
    override fun handOver(path: String, share: Boolean) = controller.handOver(path, share)
    override fun back(discard: Boolean) = controller.back(discard)
    override fun checkpoint() = controller.checkpoint()
}

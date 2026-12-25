package com.bringyour.network.ui.support

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import java.time.ZoneId

/** What the person attaches: nothing unless they checked it (S2). */
internal data class SupportAttachments(
    val images: List<SupportImage> = listOf(),
    // the images go with the message
    val imagesChecked: Boolean = false,
    // the support bundle goes with the message
    val bundleChecked: Boolean = false,
) {
    val sentImages: List<SupportImage> get() = if (imagesChecked) images else listOf()

    // what the sheet's button counts: the screenshots as one, the bundle as one
    val checkedCount: Int get() = (if (sentImages.isEmpty()) 0 else 1) + (if (bundleChecked) 1 else 0)
}

/** The support bundle's preview. */
internal sealed interface SupportBundlePreview {
    data object Loading : SupportBundlePreview

    data class Shown(val bundle: SupportBundle) : SupportBundlePreview

    data class Failed(val message: String) : SupportBundlePreview
}

/** The sheet over the conversation. */
internal sealed interface SupportSheet {
    /**
     * The notice's whole text (S3). [asks] shows I understand. [changed]: the
     * text is not the one that was showing, so it is to be read again.
     */
    data class Notice(
        val disclosure: SupportDisclosure,
        val asks: Boolean,
        val acknowledging: Boolean = false,
        val changed: Boolean = false,
        // why the acknowledgment was not taken, as the sdk wrote it
        val error: String? = null,
    ) : SupportSheet

    /** What to add to the message (S2), kept apart until Add. */
    data class Attach(
        val selection: SupportAttachments,
        // a follow-up, whose bundle the sdk cannot show before it goes (AN-42)
        val followUp: Boolean,
        val readingImages: Boolean = false,
        // the preview over the sheet
        val preview: SupportBundlePreview? = null,
        val notice: SupportNotice? = null,
    ) : SupportSheet

    /** What the person's agents may do here. */
    data class Agents(
        // null while they are read
        val settings: SupportAgentSettings?,
        // null until it is read, and on a device that keeps no such grant
        val automatic: SupportAutomatic? = null,
        val saving: Boolean = false,
        val error: String? = null,
    ) : SupportSheet
}

/** What a dialog asks before it happens. */
internal sealed interface SupportConfirm {
    // the scan found what looks like a secret in exactly this message
    data class Secret(val message: SupportOutgoing, val detail: String) : SupportConfirm

    data class Delete(val entry: String) : SupportConfirm

    // the person's own record of an item they deleted at support
    data class EraseRecord(val entry: String) : SupportConfirm
}

/** The Support tab's screens, as the person sees them. */
internal data class SupportUi(
    // a controller is open: calls can run
    val open: Boolean = false,
    val body: SupportBody = SupportBody.Loading,
    val banner: SupportBanner? = null,
    val composer: SupportComposer = SupportComposer.Hidden,
    // the item the message continues, "" for a new one
    val replyTo: String = "",
    val sending: Boolean = false,
    val attachments: SupportAttachments = SupportAttachments(),
    val notice: SupportNotice? = null,
    val sheet: SupportSheet? = null,
    val confirm: SupportConfirm? = null,
    // the items being deleted
    val deleting: Set<String> = setOf(),
    // the person's own records of the items they deleted
    val records: List<SupportRecordCard> = listOf(),
)

/** Reads chosen images into what is sent, off the main thread; answers once, on any thread. */
internal fun interface SupportImageReader {
    // null for an image that could not be read, or made small enough
    fun read(uris: List<String>, answer: (List<SupportImage?>) -> Unit)
}

/**
 * The Support tab's state machine (S1 to S3), over the sdk's Support() and
 * the support:urnetwork notice. Main-thread confined; [SupportViewModel]
 * binds it to the host, the open Sidecar, the screen and the photo picker.
 *
 * A controller is open while the sidecar runs ([supportRuns]) and belongs to
 * one person's sidecar: another one's id, a sign-out or a removal drops what
 * is held of the first, the draft among it. A background keeps it, the photo
 * picker's among them, which closes the Sidecar under the open sheet.
 *
 * Reading the conversation marks every reply read, so it is read only while
 * the screen shows: at each appearance, at each update and after each act,
 * one read at a time.
 *
 * Nothing is sent without the notice: its line above every message, its whole
 * text before the first, at the version shown. The sdk's acknowledgment takes
 * whichever text it last returned (AN-43), so the model reads the notice
 * neither while the sheet shows it nor while an act on it is under way: the
 * text acknowledged is the one on screen. A message the scan warned on is
 * sent again only as the very message it read, after the person said so.
 */
internal class SupportScreenModel<S : Any>(
    private val openController: (sidecar: S, listener: SupportControllerListener) -> SupportController,
    private val images: SupportImageReader,
    private val post: (() -> Unit) -> Unit,
    after: (millis: Long, block: () -> Unit) -> Unit,
    private val zone: () -> ZoneId,
    private val settings: SupportScreenSettings,
    // the conversation was read, so its replies are
    private val onRead: () -> Unit,
) {
    var ui by mutableStateOf(SupportUi())
        private set

    /** What the person is writing. */
    var draft by mutableStateOf("")
        private set

    /** Grows each time the composer should take the keyboard. */
    var composerFocus by mutableIntStateOf(0)
        private set

    private var host: SidecarHostState = SidecarHostState.Off
    private var sidecar: S? = null
    private var visible = false
    // the screen is gone: nothing opens again
    private var closed = false

    private var controller: SupportController? = null
    private var openSidecar: S? = null
    // counts up at each open and close: an answer of an earlier one is dropped
    private var generation = 0L
    // whose conversation is held: the sidecar's id
    private var owner = ""

    private var items: List<SupportItem>? = null
    private var itemsError: String? = null
    private var reading = false
    private var readAgain = false

    private var reach: SupportReach = SupportReach.Asking
    private var knownOpen = false
    private var waking = false

    private var disclosure: SupportDisclosure? = null
    private var disclosureError: String? = null
    private var readingDisclosure = false
    private var readDisclosureAgain = false
    // the person's acts on the notice under way
    private var noticeActs = 0
    // the notice is to show once it has been read
    private var noticeWanted = false
    // what the sdk said as it refused a message for want of the notice
    private var noticeRequired: String? = null
    // the composer takes the keyboard once the notice reads as acknowledged
    private var focusWanted = false

    private var replyTo = ""
    private var sending: SupportOutgoing? = null
    private var sendError: String? = null
    private val sentTexts = LinkedHashMap<String, SupportSentText>()
    private var attachments = SupportAttachments()
    private var notice: SupportNotice? = null
    private var sheet: SupportSheet? = null
    // counts each opening of the attach sheet: an image read for an earlier one is dropped
    private var attachOpenings = 0L
    private var confirm: SupportConfirm? = null
    private var deleting = setOf<String>()
    private val erasures = SupportRecordErasures(
        watching = { if (visible && !closed) controller else null },
        post = post,
        after = after,
        settings = settings,
        changed = ::render,
    )

    /** Where the sidecar host stands. */
    fun setHost(next: SidecarHostState) {
        host = next
        reconcile()
    }

    /** The open Sidecar, or null while none is. */
    fun setSidecar(next: S?) {
        sidecar = next
        reconcile()
    }

    /** Whether the screen shows. Hidden reads nothing; each appearance reads again. */
    fun setVisible(next: Boolean) {
        if (closed || visible == next) {
            return
        }
        visible = next
        if (next) {
            refresh()
        }
    }

    /** Try again: asks the service again, and reads what could not be read. */
    fun retry() {
        if (reach is SupportReach.Refused) {
            reach = SupportReach.Asking
        }
        refresh()
        render()
    }

    fun editDraft(text: String) {
        // the message on its way is the draft until its answer says otherwise
        if (sending != null) {
            return
        }
        draft = text
        if (notice != null) {
            notice = null
            render()
        }
    }

    /** The composer was touched before the notice was acknowledged: its whole text comes first. */
    fun openFirstNotice() {
        if (ui.composer is SupportComposer.AsksFirst) {
            showNotice()
        }
    }

    /** Read more, on the composer's line. */
    fun readNotice() {
        if (ui.composer is SupportComposer.AsksFirst || ui.composer is SupportComposer.Open) {
            showNotice()
        }
    }

    /** I understand: acknowledges the text on the sheet. */
    fun acknowledge() {
        val shown = sheet as? SupportSheet.Notice ?: return
        val opened = controller ?: return
        if (!shown.asks || shown.acknowledging) {
            return
        }
        sheet = shown.copy(acknowledging = true, error = null)
        render()
        noticeActs += 1
        val asked = generation
        opened.ackDisclosure { answer ->
            post {
                if (asked == generation) {
                    noticeActs -= 1
                    onAcknowledged(shown.disclosure, answer)
                }
            }
        }
    }

    /** The sheet was closed: Not now, a swipe down, Back. */
    fun dismissSheet() {
        sheet = null
        render()
        takeUpNotice()
    }

    /** The paperclip. */
    fun openAttach() {
        when (ui.composer) {
            is SupportComposer.AsksFirst -> showNotice()
            is SupportComposer.Open -> {
                if (sending == null) {
                    attachOpenings += 1
                    noticeWanted = false
                    sheet = SupportSheet.Attach(selection = attachments, followUp = replyTo.isNotEmpty())
                    render()
                }
            }
            else -> Unit
        }
    }

    /** The photo picker answered: the images the person chose, none where they backed out. */
    fun chooseImages(uris: List<String>) {
        val shown = sheet as? SupportSheet.Attach ?: return
        if (uris.isEmpty() || shown.readingImages) {
            return
        }
        val room = (settings.imageMaxCount - shown.selection.images.size).coerceAtLeast(0)
        val taken = uris.take(room)
        val limited = taken.size < uris.size
        if (taken.isEmpty()) {
            changeAttach { it.copy(notice = SupportNotice.ImageLimit(settings.imageMaxCount)) }
            return
        }
        changeAttach { it.copy(readingImages = true, notice = null) }
        val opening = attachOpenings
        images.read(taken) { read ->
            post {
                // the sheet these were chosen on, and no later one, takes them
                if (opening == attachOpenings) {
                    onImagesRead(read, limited)
                }
            }
        }
    }

    fun setImagesChecked(checked: Boolean) =
        changeAttach { it.copy(selection = it.selection.copy(imagesChecked = checked && it.selection.images.isNotEmpty())) }

    fun removeSelectedImage(index: Int) = changeAttach {
        val left = it.selection.images.filterIndexed { i, _ -> i != index }
        it.copy(
            selection = it.selection.copy(images = left, imagesChecked = it.selection.imagesChecked && left.isNotEmpty()),
            notice = null,
        )
    }

    fun setBundleChecked(checked: Boolean) = changeAttach {
        // a follow-up's bundle cannot be read before it goes, so it does not go
        it.copy(selection = it.selection.copy(bundleChecked = checked && !it.followUp))
    }

    /** Preview, on the support bundle's row: the bundle whole. */
    fun previewBundle() {
        val opened = controller ?: return
        val shown = sheet as? SupportSheet.Attach ?: return
        if (shown.followUp || shown.preview == SupportBundlePreview.Loading) {
            return
        }
        changeAttach { it.copy(preview = SupportBundlePreview.Loading) }
        val asked = generation
        opened.logs { answer ->
            post {
                if (asked == generation) {
                    changeAttach {
                        // the preview was closed meanwhile
                        if (it.preview == null) it else it.copy(
                            preview = when (answer) {
                                is SupportRead.Ok -> SupportBundlePreview.Shown(answer.value)
                                is SupportRead.Failed -> SupportBundlePreview.Failed(answer.message)
                            },
                        )
                    }
                }
            }
        }
    }

    fun closePreview() = changeAttach { it.copy(preview = null) }

    /** Add: what the sheet checked goes with the message. */
    fun addSelection() {
        val shown = sheet as? SupportSheet.Attach ?: return
        if (shown.readingImages) {
            return
        }
        attachments = shown.selection
        sheet = null
        render()
    }

    /** A chip's remove, above the composer. */
    fun removeImages() {
        if (sending == null) {
            attachments = attachments.copy(images = listOf(), imagesChecked = false)
            render()
        }
    }

    fun removeBundle() {
        if (sending == null) {
            attachments = attachments.copy(bundleChecked = false)
            render()
        }
    }

    /** Reply, on an item: the next message continues it. */
    fun replyTo(entry: String) {
        if (sending != null || !isHeld(entry)) {
            return
        }
        replyTo = entry
        // the bundle of a follow-up cannot be previewed (AN-42)
        attachments = attachments.copy(bundleChecked = false)
        composerFocus += 1
        render()
    }

    fun clearReply() {
        if (sending == null) {
            replyTo = ""
            render()
        }
    }

    /** Send. */
    fun send() {
        val composer = ui.composer as? SupportComposer.Open ?: return
        if (!composer.ready || draft.isBlank()) {
            return
        }
        submit(
            SupportOutgoing(
                text = draft,
                entry = replyTo,
                logs = attachments.bundleChecked && replyTo.isEmpty(),
                images = attachments.sentImages,
                secretConfirmed = false,
            ),
        )
    }

    /** Send anyway, on the scan's warning: the very message it read. */
    fun sendAnyway() {
        val asked = confirm as? SupportConfirm.Secret ?: return
        val composer = ui.composer as? SupportComposer.Open
        confirm = null
        render()
        if (composer?.ready == true) {
            submit(asked.message.copy(secretConfirmed = true))
        }
    }

    /** Delete, on an item: asks first. */
    fun requestDelete(entry: String) {
        if (controller == null || entry in deleting || !isHeld(entry)) {
            return
        }
        confirm = SupportConfirm.Delete(entry)
        render()
    }

    fun confirmDelete() {
        val asked = confirm as? SupportConfirm.Delete ?: return
        confirm = null
        val opened = controller
        if (opened == null || asked.entry in deleting) {
            render()
            return
        }
        deleting = deleting + asked.entry
        notice = null
        render()
        val deletedBy = owner
        opened.delete(asked.entry) { answer ->
            post { if (!closed && deletedBy == owner) onDeleted(asked.entry, answer) }
        }
    }

    /** Erase my record of it too, on a deleted item's card: asks first, apart from the delete. */
    fun requestRecordErase(entry: String) {
        if (controller == null || !erasures.offers(entry)) {
            return
        }
        confirm = SupportConfirm.EraseRecord(entry)
        render()
    }

    fun confirmRecordErase() {
        val asked = confirm as? SupportConfirm.EraseRecord ?: return
        confirm = null
        controller?.let { erasures.erase(asked.entry, it) }
        render()
    }

    /** Not now, or Close, on a deleted item's card. */
    fun dismissRecord(entry: String) {
        erasures.dismiss(entry)
        render()
    }

    /** Cancel, or a dialog dismissed: nothing is sent, deleted or erased, and the draft stays. */
    fun dismissConfirm() {
        confirm = null
        render()
    }

    /** The header's menu: what the person's agents may do here. */
    fun openAgents() {
        val opened = controller ?: return
        noticeWanted = false
        sheet = SupportSheet.Agents(settings = null)
        render()
        readAgents(opened)
    }

    /** A switch on the agents' sheet: only the one the person moved is written. */
    fun setAgents(moved: SupportAgentSwitch, on: Boolean) {
        val opened = controller ?: return
        val shown = sheet as? SupportSheet.Agents ?: return
        if (shown.saving || shown.settings == null) {
            return
        }
        sheet = shown.copy(saving = true, error = null)
        render()
        val asked = generation
        opened.setAgents(moved, on) { answer ->
            post { if (asked == generation) onAgentsSet(answer) { readAgents(opened) } }
        }
    }

    /** The automatic reports' switch on the agents' sheet, beside what one holds: the person's own act. */
    fun setAutomatic(on: Boolean) {
        val opened = controller ?: return
        val shown = sheet as? SupportSheet.Agents ?: return
        if (shown.saving || shown.automatic == null) {
            return
        }
        sheet = shown.copy(saving = true, error = null)
        render()
        val asked = generation
        opened.setAutomatic(on) { answer ->
            post { if (asked == generation) onAgentsSet(answer) { readAutomatic(opened, saved = true) } }
        }
    }

    /** The screen is gone: closes the controller, after which nothing updates. */
    fun close() {
        if (closed) {
            return
        }
        closed = true
        visible = false
        closeController()
    }

    // opens, closes or keeps the controller for where the host stands
    private fun reconcile() {
        if (closed) {
            return
        }
        val wanted = if (supportRuns(host)) sidecar else null
        if (wanted !== openSidecar) {
            closeController()
            if (wanted != null) {
                open(wanted)
            }
        }
        if (supportForgets(host)) {
            forget("")
        }
        render()
    }

    private fun open(next: S) {
        generation += 1
        val opened = generation
        val listener = object : SupportControllerListener {
            override fun onUpdate() = post { if (opened == generation) readConversation() }

            override fun onDisclosuresChanged() = post { if (opened == generation) readDisclosure() }
        }
        val nextController = openController(next, listener)
        controller = nextController
        openSidecar = next
        if (nextController.owner != owner) {
            forget(nextController.owner)
        }
        sendError = null
        if (visible) {
            refresh()
        }
    }

    private fun closeController() {
        val opened = controller ?: return
        controller = null
        openSidecar = null
        generation += 1
        // the calls under way answer an earlier generation
        reading = false
        readAgain = false
        readingDisclosure = false
        readDisclosureAgain = false
        noticeActs = 0
        noticeWanted = false
        noticeRequired = null
        focusWanted = false
        waking = false
        reach = SupportReach.Asking
        // what a sheet waits on went with the controller; what the person
        // chose to attach stays
        when (val shown = sheet) {
            is SupportSheet.Notice, is SupportSheet.Agents -> sheet = null
            is SupportSheet.Attach ->
                if (shown.preview == SupportBundlePreview.Loading) {
                    sheet = shown.copy(preview = null)
                }
            null -> Unit
        }
        opened.close()
    }

    // drops all that is held of the person, and holds [nextOwner]'s from now
    private fun forget(nextOwner: String) {
        owner = nextOwner
        items = null
        itemsError = null
        knownOpen = false
        disclosure = null
        disclosureError = null
        draft = ""
        replyTo = ""
        sending = null
        sendError = null
        sentTexts.clear()
        attachments = SupportAttachments()
        attachOpenings += 1
        notice = null
        sheet = null
        confirm = null
        deleting = setOf()
        erasures.forget()
    }

    private fun refresh() {
        erasures.resume()
        wake()
        readConversation()
        readDisclosure()
    }

    private fun wake() {
        val opened = controller ?: return
        if (waking) {
            return
        }
        waking = true
        val asked = generation
        opened.wake { answer ->
            post {
                if (asked == generation) {
                    waking = false
                    onWake(answer)
                }
            }
        }
    }

    private fun onWake(answer: SidecarAnswer) {
        if (answer is SidecarAnswer.Done) {
            reach = SupportReach.Reached
            knownOpen = true
            sendError = null
            // what the wake brought
            readConversation()
        } else {
            reach = SupportReach.Refused(messageOf(answer))
        }
        render()
    }

    private fun readConversation() {
        val opened = controller ?: return
        // a hidden screen reads nothing: its next appearance does
        if (!visible) {
            return
        }
        if (reading) {
            readAgain = true
            return
        }
        reading = true
        val asked = generation
        opened.conversation { answer ->
            post {
                if (asked == generation) {
                    reading = false
                    onConversation(answer)
                }
            }
        }
    }

    private fun onConversation(answer: SupportRead<List<SupportItem>>) {
        when (answer) {
            is SupportRead.Ok -> {
                items = answer.value
                itemsError = null
                if (replyTo.isNotEmpty() && sending == null && !isHeld(replyTo)) {
                    replyTo = ""
                }
                onRead()
            }
            // the last conversation read stays, with the line that it is stale
            is SupportRead.Failed -> itemsError = answer.message
        }
        render()
        if (readAgain) {
            readAgain = false
            readConversation()
        }
    }

    private fun readDisclosure() {
        val opened = controller ?: return
        if (!visible) {
            return
        }
        if (readingDisclosure || 0 < noticeActs || sheet is SupportSheet.Notice) {
            readDisclosureAgain = true
            return
        }
        readDisclosureAgain = false
        readingDisclosure = true
        val asked = generation
        opened.disclosure { answer ->
            post {
                if (asked == generation) {
                    readingDisclosure = false
                    onDisclosure(answer)
                }
            }
        }
    }

    private fun onDisclosure(answer: SupportRead<SupportDisclosure>) {
        takeDisclosure(answer)
        render()
        if (readDisclosureAgain) {
            // the newer text first, so the sheet shows the one last read
            readDisclosure()
            return
        }
        val required = noticeRequired
        noticeRequired = null
        if (required != null && disclosure?.acknowledgedNow == true) {
            // the notice says it is acknowledged, and the sdk says it is not:
            // there is nothing to ask, so its words show
            noticeWanted = false
            notice = SupportNotice.Refused(R.string.support_refused, required)
            render()
        }
        if (noticeWanted) {
            noticeWanted = false
            showNotice()
        }
        if (focusWanted) {
            focusWanted = false
            if (ui.composer is SupportComposer.Open) {
                composerFocus += 1
            }
        }
    }

    // a read of the notice, or the notice itself, that waited for an act or a sheet
    private fun takeUpNotice() {
        if (readDisclosureAgain) {
            readDisclosure()
        } else if (noticeWanted) {
            noticeWanted = false
            showNotice()
        }
    }

    private fun takeDisclosure(answer: SupportRead<SupportDisclosure>) {
        when (answer) {
            is SupportRead.Ok -> {
                disclosure = answer.value
                disclosureError = null
            }
            // without the text nothing may be sent
            is SupportRead.Failed -> {
                disclosure = null
                disclosureError = answer.message
            }
        }
    }

    // the whole text as it was last read: a read under way comes first
    private fun showNotice() {
        val opened = controller ?: return
        if (readingDisclosure || 0 < noticeActs) {
            noticeWanted = true
            return
        }
        val shown = disclosure ?: return
        sheet = SupportSheet.Notice(disclosure = shown, asks = !shown.acknowledgedNow)
        render()
        openNotice(opened)
    }

    // the person has the whole text before them, which ends its line's
    // "changed" mark; a failure changes nothing they see
    private fun openNotice(opened: SupportController) {
        noticeActs += 1
        val asked = generation
        opened.openDisclosure {
            post {
                if (asked == generation) {
                    noticeActs -= 1
                    takeUpNotice()
                }
            }
        }
    }

    private fun onAcknowledged(shown: SupportDisclosure, answer: SidecarAnswer) {
        val waiting = sheet as? SupportSheet.Notice
        if (answer is SidecarAnswer.Done) {
            if (waiting != null) {
                sheet = null
                focusWanted = true
            }
            render()
            readDisclosure()
            return
        }
        // the text may have moved on under the sheet: read it again, and show
        // what is current, with the sdk's own words where nothing changed
        val opened = controller ?: return
        val message = messageOf(answer)
        readingDisclosure = true
        val asked = generation
        opened.disclosure { read ->
            post {
                if (asked == generation) {
                    readingDisclosure = false
                    takeDisclosure(read)
                    if (sheet is SupportSheet.Notice) {
                        sheet = disclosure?.let { current ->
                            val changed = !current.isSameText(shown)
                            SupportSheet.Notice(
                                disclosure = current,
                                asks = !current.acknowledgedNow,
                                changed = changed,
                                error = if (changed) null else message,
                            )
                        }
                        render()
                        if (disclosure?.isSameText(shown) == false) {
                            openNotice(opened)
                        }
                    } else {
                        render()
                        takeUpNotice()
                    }
                }
            }
        }
    }

    private inline fun changeAttach(change: (SupportSheet.Attach) -> SupportSheet.Attach) {
        val shown = sheet as? SupportSheet.Attach ?: return
        sheet = change(shown)
        render()
    }

    private fun onImagesRead(read: List<SupportImage?>, limited: Boolean) = changeAttach {
        val added = read.filterNotNull()
        // A failed pick must not check screenshots the person unchecked.
        val selection = if (added.isEmpty()) {
            it.selection
        } else {
            it.selection.copy(images = it.selection.images + added, imagesChecked = true)
        }
        it.copy(
            selection = selection,
            readingImages = false,
            notice = when {
                read.any { image -> image == null } -> SupportNotice.ImageRefused
                limited -> SupportNotice.ImageLimit(settings.imageMaxCount)
                else -> null
            },
        )
    }

    private fun submit(message: SupportOutgoing) {
        val opened = controller ?: return
        if (sending != null) {
            return
        }
        sending = message
        notice = null
        render()
        opened.send(message) { answer ->
            // a background between closes the controller, and the answer still
            // says what became of the message
            post { if (!closed && sending === message) onSent(message, answer) }
        }
    }

    private fun onSent(message: SupportOutgoing, answer: SupportSendAnswer) {
        sending = null
        when (answer) {
            is SupportSendAnswer.Queued -> onTaken(message, answer.clientRef)
            is SupportSendAnswer.ApprovalPending -> onTaken(message, answer.clientRef)
            is SupportSendAnswer.Refused -> when (answer.code) {
                SupportSendAnswer.SECRET_WARNED -> confirm = SupportConfirm.Secret(message, answer.detail)
                SupportSendAnswer.DISCLOSURE_REQUIRED -> onNoticeRequired(answer.detail)
                else -> notice = supportRefusal(answer.code, answer.detail)
            }
            is SupportSendAnswer.Failed -> {
                // the sdk's words show until the service answers again
                sendError = answer.message
                wake()
            }
            SupportSendAnswer.Unreadable -> {
                notice = SupportNotice.Unreadable
                readConversation()
            }
        }
        render()
    }

    // the message is in the outbox: the next one starts with nothing attached
    private fun onTaken(message: SupportOutgoing, clientRef: String) {
        if (clientRef.isNotEmpty()) {
            sentTexts[clientRef] = SupportSentText(message.text)
            while (settings.sentTextMaxCount < sentTexts.size) {
                sentTexts.remove(sentTexts.keys.first())
            }
        }
        draft = ""
        replyTo = ""
        attachments = SupportAttachments()
        readConversation()
    }

    // the notice moved on since it was acknowledged: read it again and show
    // it, the draft kept
    private fun onNoticeRequired(detail: String) {
        if (controller == null) {
            return
        }
        noticeWanted = true
        noticeRequired = detail
        disclosure = null
        disclosureError = null
        readDisclosure()
    }

    private fun onDeleted(entry: String, answer: SidecarAnswer) {
        deleting = deleting - entry
        if (answer is SidecarAnswer.Done) {
            items = items?.filter { it.entry != entry }
            if (replyTo == entry) {
                replyTo = ""
            }
            erasures.offer(entry)
            readConversation()
        } else {
            notice = SupportNotice.DeleteFailed(entry, messageOf(answer))
        }
        render()
    }

    private fun readAgents(opened: SupportController) {
        val asked = generation
        opened.agents { answer ->
            post {
                val shown = sheet as? SupportSheet.Agents
                if (asked == generation && shown != null) {
                    sheet = when (answer) {
                        is SupportRead.Ok -> shown.copy(settings = answer.value, saving = false)
                        is SupportRead.Failed -> shown.copy(saving = false, error = answer.message)
                    }
                    render()
                    if (shown.automatic == null && answer is SupportRead.Ok) {
                        readAutomatic(opened, saved = false)
                    }
                }
            }
        }
    }

    // saved: this reads back what the person set, which the sheet waits for
    private fun readAutomatic(opened: SupportController, saved: Boolean) {
        val asked = generation
        opened.automatic { answer ->
            post {
                val shown = sheet as? SupportSheet.Agents
                if (asked == generation && shown != null) {
                    val saving = shown.saving && !saved
                    sheet = when (answer) {
                        is SupportRead.Ok -> shown.copy(automatic = answer.value, saving = saving)
                        is SupportRead.Failed -> shown.copy(saving = saving, error = if (saved) answer.message else shown.error)
                    }
                    render()
                }
            }
        }
    }

    private fun onAgentsSet(answer: SidecarAnswer, readBack: () -> Unit) {
        val shown = sheet as? SupportSheet.Agents ?: return
        if (answer is SidecarAnswer.Done) {
            // what the sdk holds now, read back rather than assumed
            readBack()
            return
        }
        sheet = shown.copy(saving = false, error = messageOf(answer))
        render()
    }

    // an item support holds, which can be continued and deleted
    private fun isHeld(entry: String): Boolean =
        entry.isNotEmpty() && items.orEmpty().any { it.entry == entry && !it.inOutbox }

    private fun messageOf(answer: SidecarAnswer): String =
        (answer as? SidecarAnswer.Refused)?.message.orEmpty()

    private fun render() {
        if (closed) {
            return
        }
        val facts = SupportFacts(
            host = host,
            open = controller != null,
            items = items,
            itemsError = itemsError,
            reach = reach,
            knownOpen = knownOpen,
            disclosure = disclosure,
            disclosureError = disclosureError,
            sendError = sendError,
        )
        val rows = items?.let { supportRows(it, sentTexts, zone(), settings) }.orEmpty()
        val body = supportBody(facts, rows)
        ui = SupportUi(
            open = facts.open,
            body = body,
            banner = supportBanner(facts, body),
            composer = supportComposer(facts, body),
            replyTo = replyTo,
            sending = sending != null,
            attachments = attachments,
            notice = notice,
            sheet = sheet,
            confirm = confirm,
            deleting = deleting,
            records = erasures.cards,
        )
    }
}

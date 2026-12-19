package com.bringyour.network.ui.bot.programs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Captures a single verified enrollment while running on the Programs worker. */
internal interface SkillController {
    fun openSkillSession(): SkillSession
    fun onSkillWorker(block: () -> Unit)
}

/** Navigation retires the current request. A delayed response never reopens a prior page. */
internal class SkillPageModel(private val post: (() -> Unit) -> Unit) {
    var page by mutableStateOf<SkillPage?>(null)
        private set
    var imports by mutableStateOf<List<SkillPage.Detail>>(emptyList())
        private set
    var reach by mutableStateOf("")
        private set
    private var refresh: Request? = null
    private var controller: SkillController? = null
    private var session: SkillSession? = null
    private class Request {
        @Volatile var cancelled = false
    }
    private var request: Request? = null

    fun bind(owner: SkillController?) {
        if (controller !== owner) {
            close()
            refresh?.cancelled = true
            refresh = null
            imports = emptyList()
            controller = owner
        }
    }

    /** Keep warnings on transient read errors, never across enrollment changes. */
    fun refreshImports() {
        val owner = controller ?: return
        refresh?.cancelled = true
        val token = Request()
        refresh = token
        owner.onSkillWorker {
            if (token.cancelled) return@onSkillWorker
            val rows = runCatching { owner.openSkillSession().use { it.installed() } }.getOrNull()
            post {
                if (refresh === token && controller === owner) {
                    refresh = null
                    if (rows != null) imports = rows
                }
            }
        }
    }

    fun open(link: String? = null, installed: SkillPage.Detail? = null, archive: SkillArchive? = null) {
        if (installed != null && imports.none { it === installed }) return
        val owner = controller ?: return
        if (page != null) return
        val token = Request()
        request = token
        page = SkillPage.Busy
        owner.onSkillWorker {
            var opened: SkillSession? = null
            val shown = try {
                check(!token.cancelled)
                val live = owner.openSkillSession()
                opened = live
                check(!token.cancelled)
                when {
                    archive != null -> live.receive(archive.preview, archive.digest)
                    installed != null -> live.detail(checkNotNull(installed.state.reference))
                    else -> {
                        val gallery = live.gallery()
                        if (link == null) gallery else live.link(gallery, link)
                    }
                }
            } catch (_: Exception) {
                opened?.close()
                opened = null
                SkillPage.Failed
            }
            post {
                if (token.cancelled || request !== token || controller !== owner) {
                    opened?.close()
                } else {
                    session = opened
                    reach = opened?.reach.orEmpty()
                    request = null
                    page = shown
                }
            }
        }
    }

    fun act(shown: SkillPage, action: SkillSession.() -> SkillPage) {
        val owner = controller ?: return
        val current = session ?: return
        if (page !== shown || request != null || shown === SkillPage.Busy) return
        val token = Request()
        request = token
        page = SkillPage.Busy
        owner.onSkillWorker {
            val result = try {
                check(!token.cancelled)
                action(current)
            } catch (_: Exception) {
                current.close()
                SkillPage.Failed
            }
            post {
                if (!token.cancelled && request === token && session === current && controller === owner) {
                    request = null
                    reach = current.reach
                    page = result
                    if (result is SkillPage.Done || result is SkillPage.Result) refreshImports()
                }
            }
        }
    }

    fun back() {
        when (val current = page) {
            is SkillPage.Compare -> act(current) { backToChanges(current) }
            is SkillPage.Raise, is SkillPage.Edit, is SkillPage.Control, is SkillPage.Review, is SkillPage.Link, is SkillPage.Detail, is SkillPage.Notices,
            is SkillPage.Removal, is SkillPage.Keep, is SkillPage.Changes -> {
                close()
                open()
            }
            else -> close()
        }
    }

    fun close() {
        request?.cancelled = true
        session?.close()
        session = null
        reach = ""
        request = null
        page = null
    }
}

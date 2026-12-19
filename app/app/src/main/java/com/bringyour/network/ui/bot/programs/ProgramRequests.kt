package com.bringyour.network.ui.bot.programs

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.bringyour.network.sidecar.SidecarJson
import com.bringyour.network.ui.bot.BotDeadlineAction
import com.bringyour.network.ui.bot.BotDeadlineJson
import com.bringyour.network.ui.bot.BotRunJson
import com.bringyour.network.ui.bot.agents.BotHarnessHolder
import com.bringyour.sdk.Sidecar
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.serialization.json.JsonObject

/** Run on the Programs worker, never on the caller's main thread. */
internal class ProgramRequests(
    private val context: Context,
    private val sidecar: Sidecar,
    private val harnesses: BotHarnessHolder,
    private val verified: () -> Boolean,
) {
    fun execute(request: ProgramRequest): ProgramAnswer {
        check(verified())
        val programs = sidecar.programs()
        val action = request.action
        val step = request.step
        if (step != null) {
            val id = requireNotNull(request.programId)
            val result = when (step) {
                EditorStep.REVIEW -> programs.reviewEditor(id, request.options.toString())
                EditorStep.PROPOSE -> programs.proposeExport(id, request.options.toString())
                EditorStep.EDIT, EditorStep.ACCEPT, EditorStep.DISCARD -> {
                    val token = requireNotNull(request.editor).token
                    if (step == EditorStep.ACCEPT && request.options.isNotEmpty()) {
                        programs.decideExportWithPlans(token, request.options.toString())
                    } else programs.decideExport(token, step.name.lowercase(), request.options.toString())
                }
            }
            if (step == EditorStep.DISCARD) {
                val discarded = SidecarJson.parseToJsonElement(result) as JsonObject
                require(discarded.flag("discarded") == true && discarded.flag("accepted") != true)
                return ProgramAnswer.Completed(id)
            }
            return ProgramAnswer.Edited(ProgramEditor.read(request, result, System.currentTimeMillis()))
        }
        val review = request.review
        if (review != null) {
            require(review.matches(action, request.programId, System.currentTimeMillis()))
            return when (action) {
                ProgramAction.TRUST -> {
                    val id = requireNotNull(request.programId)
                    programs.trustVersion(id, review.token)
                    ProgramAnswer.Completed(id)
                }
                ProgramAction.EXPORT -> file(request, writing = true) { path ->
                    review.outcome(programs.export(review.token, path))
                }
                ProgramAction.SHARE -> review.outcome(programs.share(review.token))
                ProgramAction.IMPORT -> review.outcome(programs.import_(review.token, request.options.toString()))
                ProgramAction.SCHEDULE -> review.outcome(programs.schedule(review.token))
                else -> error("Unexpected review")
            }
        }
        fun reviewed(json: String) = ProgramAnswer.Reviewed(ProgramReview.read(request, json, System.currentTimeMillis()))
        if (action == ProgramAction.IMPORT) {
            return file(request, writing = false) { path ->
                val reply = programs.reviewImport(path)
                SkillReplies.archive(reply)?.let { ProgramAnswer.Pack(it) } ?: reviewed(reply)
            }
        }
        val id = requireNotNull(request.programId)
        when (action) {
            ProgramAction.TRUST -> return reviewed(programs.reviewTrust(id))
            ProgramAction.SHOW, ProgramAction.ATTEMPTS -> {
                fun read(target: String) = ProgramDetail.read(target, programs.show(target))
                val page = if (action == ProgramAction.ATTEMPTS) {
                    requireNotNull(request.attempts).confirm(
                        id, verified, read = ::read,
                        setting = { it.attempts },
                        write = programs::setSingleAttempt,
                    )
                } else read(id)
                if ("schedule" in page.actions && verified()) {
                    val devices = sidecar.getApprovals()?.getDevices()
                    if (devices != null) {
                        page.runners = (0L until devices.len()).mapNotNull { index ->
                            val device = devices.get(index) ?: return@mapNotNull null
                            if (device.state != "live" || device.readOnly || device.ephemeral || device.getThis()) return@mapNotNull null
                            val runner = device.sidecarId?.string()?.takeIf(ProgramsJson::validId) ?: return@mapNotNull null
                            ProgramRunner(runner, device.name.orEmpty())
                        }
                    }
                }
                val runId = (page.status as? ProgramStatusRead.Known)?.report?.run
                val run = page.runs.singleOrNull { it.runId == runId }
                val harness = harnesses.harnessOf(sidecar)
                if (run != null && harness != null && verified()) {
                    page.deadline = runCatching {
                        val entry = BotRunJson.harnessAgents(harness.agents()).single {
                            it.running && it.run == run.runId && it.name == run.entry
                        }
                        check(verified() && harnesses.harnessOf(sidecar) === harness)
                        BotDeadlineJson.decode(entry.agent, harness.runCard(entry.agent)).takeIf { it.pair.run == run.runId }
                    }.getOrNull()
                }
                return ProgramAnswer.Detail(page)
            }
            ProgramAction.DEADLINE -> {
                val current = requireNotNull(request.deadline)
                val harness = requireNotNull(harnesses.harnessOf(sidecar))
                check(verified())
                val pair = current.pair
                if (current.choice == BotDeadlineAction.Choice.REVIEW) {
                    harness.reviewFirstPass(pair.agent, pair.run, current.revision)
                } else {
                    harness.changeDeadline(pair.agent, pair.run, current.json())
                }
            }
            ProgramAction.FAVORITE -> programs.favorite(id, requireNotNull(request.favorite))
            ProgramAction.STOP -> programs.stop(id)
            ProgramAction.RUN -> {
                val response = request.start(System.currentTimeMillis(), programs::run, programs::runBy)
                val result = SidecarJson.parseToJsonElement(response) as JsonObject
                require(result.id("program") == id && result.id("run") != null)
            }
            ProgramAction.REVOKE -> programs.unshare(requireNotNull(request.shareId))
            ProgramAction.UNSCHEDULE -> programs.unschedule(id)
            ProgramAction.EXPORT -> return reviewed(programs.reviewExport(id, request.options.toString()))
            ProgramAction.SHARE -> return reviewed(programs.reviewShare(id, request.options.toString()))
            ProgramAction.SCHEDULE -> return reviewed(programs.reviewSchedule(id, request.options.toString()))
            ProgramAction.IMPORT -> error("Missing file")
        }
        return ProgramAnswer.Completed(id)
    }

    // The SDK reads a regular file or creates a new one. Never pass a provider path across
    // that boundary. A review consumes the contents before returning. Retain no local copy.
    private fun file(request: ProgramRequest, writing: Boolean, withPath: (String) -> ProgramAnswer): ProgramAnswer {
        val uri = Uri.parse(requireNotNull(request.file))
        require(uri.scheme == ContentResolver.SCHEME_CONTENT)
        val resolver = context.contentResolver
        val directory = File(context.cacheDir, "program-" + UUID.randomUUID())
        check(directory.mkdir())
        val archive = File(directory, "program.agentx")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            if (!writing) {
                requireNotNull(resolver.openInputStream(uri)).use { input ->
                    archive.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var size = 0L
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            size += count
                            require(size <= 64L * 1024 * 1024) // ProgramSettings.CompressedMaxByteCount
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                        }
                    }
                }
            }
            check(verified())
            val result = withPath(archive.absolutePath)
            if (result is ProgramAnswer.Pack) {
                check(!writing && verified())
                require(result.archive.digest == digest.digest().joinToString("") { "%02x".format(it) })
            }
            if (writing) {
                check(verified() && archive.isFile)
                requireNotNull(resolver.openOutputStream(uri, "wt")).use { output ->
                    archive.inputStream().use { input -> input.copyTo(output) }
                }
            }
            return result
        } finally {
            archive.delete()
            directory.delete()
        }
    }
}

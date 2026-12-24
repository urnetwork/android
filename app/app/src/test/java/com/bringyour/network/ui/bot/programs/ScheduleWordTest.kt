package com.bringyour.network.ui.bot.programs

import com.bringyour.network.R
import com.bringyour.sdk.Sdk
import org.junit.Assert.assertEquals
import org.junit.Test

/** T14 and its notifications: what a program's schedule says of its last time, and of what paused it. */
class ScheduleWordTest {
    private val times = ProgramTimes("t1", nextRunAtMillis = 1_000, paused = false, monthSavingNanoUsd = 0)

    @Test
    fun `a schedule whose last run ended well says nothing`() {
        assertEquals(null, scheduleWordOf(times))
        assertEquals(null, scheduleWordOf(times.copy(skippedId = "a later word", skippedAtMillis = 5)))
    }

    @Test
    fun `a failure and a time without a run name their time`() {
        for ((failedId, word) in listOf(
            Sdk.SidecarScheduleFailedProvider to R.string.programs_schedule_failed_provider,
            Sdk.SidecarScheduleFailedPlanLimit to R.string.programs_schedule_failed_plan_limit,
            Sdk.SidecarScheduleFailedSpendLimit to R.string.programs_schedule_failed_spend_limit,
            Sdk.SidecarScheduleFailedUnanswered to R.string.programs_schedule_failed_unanswered,
            Sdk.SidecarScheduleFailedUnfinished to R.string.programs_schedule_failed_unfinished,
        )) {
            assertEquals(ScheduleWord(word, 5), scheduleWordOf(times.copy(failedId = failedId, failedAtMillis = 5)))
        }
        for ((skippedId, word) in listOf(
            Sdk.SidecarScheduleSkippedLate to R.string.programs_schedule_skipped_late,
            Sdk.SidecarScheduleSkippedBusy to R.string.programs_schedule_skipped_busy,
            Sdk.SidecarScheduleSkippedLimit to R.string.programs_schedule_skipped_limit,
        )) {
            assertEquals(ScheduleWord(word, 5), scheduleWordOf(times.copy(skippedId = skippedId, skippedAtMillis = 5)))
        }
        assertEquals(ScheduleWord(R.string.programs_schedule_interrupted), scheduleWordOf(times.copy(interrupted = true)))
    }

    @Test
    fun `a pause says what to do, and only that it paused where this version has no word`() {
        val paused = times.copy(nextRunAtMillis = 0, paused = true)
        for ((pausedForId, word) in listOf(
            Sdk.SidecarSchedulePausedApproval to R.string.programs_schedule_paused_approval,
            Sdk.SidecarSchedulePausedModel to R.string.programs_schedule_paused_model,
            Sdk.SidecarSchedulePausedBudget to R.string.programs_schedule_paused_budget,
            Sdk.SidecarSchedulePausedBalance to R.string.programs_schedule_paused_balance,
            Sdk.SidecarSchedulePausedProgram to R.string.programs_schedule_paused_program,
        )) {
            assertEquals(ScheduleWord(word), scheduleWordOf(paused.copy(pausedForId = pausedForId)))
        }
        assertEquals(null, scheduleWordOf(paused))
    }

    @Test
    fun `a notification of a schedule has words of its own`() {
        assertEquals(R.string.programs_schedule_notice_failed, programNoticeWord(Sdk.SidecarProgramNoticeScheduleFailed))
        assertEquals(R.string.programs_schedule_notice_paused, programNoticeWord(Sdk.SidecarProgramNoticeSchedulePaused))
        assertEquals(R.string.program_status_failed, programNoticeWord(Sdk.SidecarProgramNoticeFailed))
    }
}

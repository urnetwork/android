package com.bringyour.network.ui.burner

import com.bringyour.network.R
import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarAnswers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The form that makes an address (B2, B9): what may be typed, when a name is
 * checked and whose answer counts, when Create works, and what each answer of
 * CreateAddress leaves. Every answer is held until the test gives it, and
 * time is the test's own.
 */
class BurnerAddressFormTest {

    private val settings = BurnerHomeSettings.default()

    private val timers = mutableListOf<Timer>()
    private val checks = ArrayDeque<Pair<String, (BurnerRead<BurnerAddressCheck>) -> Unit>>()
    private val creates = ArrayDeque<Pair<String, (SidecarAnswer) -> Unit>>()
    private val answered = mutableListOf<Boolean>()
    // what an approval that finishes the address is told through, null for a plain create
    private var approval: ((BurnerPendingApproval) -> Unit)? = null
    private var changes = 0

    // nothing can be asked while false: the app is in the background
    private var open = true

    private class Timer(val delayMillis: Long, val block: () -> Unit) {
        var done = false
    }

    private val model = BurnerAddressFormModel(
        settings = settings,
        schedule = { delayMillis, block ->
            val timer = Timer(delayMillis, block)
            timers.add(timer)
            BurnerTimer { timer.done = true }
        },
        check = { name, answer ->
            if (open) checks.addLast(name to answer)
            open
        },
        create = { name, pending, answer ->
            approval = pending
            if (open) creates.addLast(name to answer)
            open
        },
        onAnswered = { answered.add(it) },
        onChanged = { changes += 1 },
    )

    private val form get() = model.form

    private fun runTimers() {
        timers.filter { !it.done }.forEach {
            it.done = true
            it.block()
        }
    }

    private fun answerCheck(available: Boolean = true, reason: String = "", name: String = form.text) {
        val (asked, answer) = checks.removeFirst()
        assertEquals(name, asked)
        answer(BurnerRead.Ok(BurnerAddressCheck("$asked@net.example", available, reason)))
    }

    private fun answerCreate(answer: SidecarAnswer) = creates.removeFirst().second(answer)

    private fun typed(text: String = "sam") {
        model.edit(text)
        runTimers()
        answerCheck()
    }

    // ---- the name

    @Test
    fun aNameIsCheckedOnceTypingRestsAndOnlyTheLastOne() {
        for (text in listOf("s", "sa", "sam")) {
            model.edit(text)
        }
        assertEquals(BurnerCheck.Checking, form.check)
        assertEquals(settings.checkDelayMillis, timers.last().delayMillis)
        assertEquals(listOf(true, true, false), timers.map { it.done })
        assertEquals(0, checks.size)
        runTimers()
        answerCheck()
        assertEquals(BurnerCheck.Available, form.check)
        // the domain as the sdk spells it
        assertEquals("@net.example", form.suffix)
    }

    @Test
    fun anAnswerForAnEarlierNameIsDropped() {
        model.edit("sam")
        runTimers()
        model.edit("samantha")
        answerCheck(name = "sam")
        assertEquals(BurnerCheck.Checking, form.check)
        assertFalse(form.canCreate)
        runTimers()
        answerCheck(available = false, reason = "taken")
        assertEquals(BurnerCheck.Refused(R.string.burner_check_taken), form.check)
    }

    @Test
    fun eachOfTheSdksReasonsHasItsWordsAndOneItAddsIsStillANo() {
        for ((reason, lineId) in listOf(
            "taken" to R.string.burner_check_taken,
            "reserved" to R.string.burner_check_reserved,
            "invalid" to R.string.burner_check_invalid,
            "a newer reason" to R.string.burner_check_not_available,
            "" to R.string.burner_check_not_available,
        )) {
            assertEquals(reason, BurnerCheck.Refused(lineId), burnerCheckOf(BurnerAddressCheck("", available = false, reason)))
        }
        assertEquals(BurnerCheck.Available, burnerCheckOf(BurnerAddressCheck("", available = true, "")))
    }

    @Test
    fun aNameThatCouldNotBeCheckedSaysWhyAndIsCheckedAgainWhenAsked() {
        model.edit("sam")
        runTimers()
        checks.removeFirst().second(BurnerRead.Failed(BurnerFailure("MAIL_UNAVAILABLE", "the sdk's words")))
        assertEquals(BurnerCheck.Failed("the sdk's words"), form.check)
        assertFalse(form.canCreate)
        // at once: the person asked
        model.checkAgain()
        assertEquals(BurnerCheck.Checking, form.check)
        answerCheck()
        assertTrue(form.canCreate)
        // a name already checked is not checked again
        model.checkAgain()
        assertEquals(0, checks.size)
    }

    @Test
    fun whatIsTypedHasNoCapitalsAndNoSpacesAndAnEmptyNameIsNotChecked() {
        model.edit(" Sam Lee\n")
        assertEquals("samlee", form.text)
        // letters the sdk refuses are left for it to refuse
        model.edit("Sám!")
        assertEquals("sám!", form.text)
        model.edit("")
        assertEquals(BurnerCheck.None, form.check)
        runTimers()
        assertEquals(0, checks.size)
        model.edit("a".repeat(100))
        assertEquals(settings.localPartMaxCharCount, form.text.length)
    }

    @Test
    fun theSameTextAgainIsNoNewName() {
        typed()
        model.edit("SAM")
        assertEquals(BurnerCheck.Available, form.check)
        assertEquals(0, checks.size)
    }

    @Test
    fun nothingIsAskedWhileTheAppCannotAskAndTheNextOpenAsks() {
        open = false
        model.edit("sam")
        runTimers()
        assertEquals(BurnerCheck.None, form.check)
        open = true
        model.checkAgain()
        answerCheck()
        assertEquals(BurnerCheck.Available, form.check)
        // an empty form has nothing to ask
        model.reset()
        model.checkAgain()
        assertEquals(0, checks.size)
    }

    // ---- the name filled in

    @Test
    fun aNameIsFilledInOnceUntilThePersonTypes() {
        model.suggest("")
        assertEquals("", form.text)
        model.suggest("sam")
        assertEquals("sam", form.text)
        runTimers()
        answerCheck()
        // a later name does not take its place
        model.suggest("other")
        assertEquals("sam", form.text)
        // nor come back once the person emptied the field
        model.edit("")
        model.suggest("sam")
        assertEquals("", form.text)
    }

    @Test
    fun theNameFilledInComesFromTheProfilesName() {
        for ((name, suggested) in listOf(
            "Sam" to "sam",
            "  Sam Lee " to "sam.lee",
            "Zoë Ångström" to "zoe.angstrom",
            "O’Brien" to "obrien",
            "sam@example.com" to "sam",
            "_-.Sam.-_" to "sam",
            "Sam & Dana" to "sam.dana",
            "sam...lee" to "sam.lee",
            "Олег" to "",
            "田中" to "",
            "..." to "",
            "" to "",
        )) {
            assertEquals(name, suggested, burnerSuggestedName(name, settings))
        }
        assertEquals(settings.localPartMaxCharCount, burnerSuggestedName("a".repeat(200), settings).length)
        // cut at the bound, it still ends as a name may
        val cut = burnerSuggestedName("a".repeat(settings.localPartMaxCharCount - 1) + " b", settings)
        assertEquals("a".repeat(settings.localPartMaxCharCount - 1), cut)
    }

    @Test
    fun anAddressGivesItsDomainAndTextThatIsNoneGivesNothing() {
        assertEquals("@net.example", burnerSuffixOf("sam@net.example"))
        for (text in listOf("", "sam", "@net.example", "sam@", "@")) {
            assertEquals(text, "", burnerSuffixOf(text))
        }
    }

    // ---- create

    @Test
    fun createWorksOnlyForANameTheSdkSaidIsFree() {
        model.create()
        model.edit("sam")
        model.create()
        runTimers()
        model.create()
        answerCheck(available = false, reason = "taken")
        model.create()
        assertEquals(0, creates.size)
        model.edit("samuel")
        runTimers()
        answerCheck()
        model.create()
        assertEquals("samuel", creates.single().first)
        assertTrue(form.creating)
        // once
        model.create()
        assertEquals(1, creates.size)
    }

    @Test
    fun whileItIsOnItsWayTheNameIsHeldAsItIs() {
        typed()
        model.create()
        model.edit("other")
        assertEquals("sam", form.text)
        model.checkAgain()
        assertEquals(0, checks.size)
    }

    @Test
    fun anAddressMadeKeepsTheFormUntilTheBookWasRead() {
        typed()
        model.create()
        answerCreate(SidecarAnswer.Done("""{"ok":true,"address":"sam@net.example"}"""))
        assertEquals(listOf(true), answered)
        // so the card never shows empty between
        assertTrue(form.creating)
        assertEquals("sam", form.text)
        model.settle()
        assertEquals(BurnerAddressForm(suffix = "@net.example"), form)
        // a book read without one made changes nothing
        typed("receipts")
        model.settle()
        assertEquals("receipts", form.text)
    }

    @Test
    fun aCreateThatWaitsMadeNothingAndIsAskedAgainOnlyByThePerson() {
        typed()
        model.create()
        answerCreate(SidecarAnswer.ApprovalPending("01"))
        assertEquals(BurnerCreateResult.Waiting, form.result)
        assertFalse(form.creating)
        assertEquals(listOf(false), answered)
        model.settle()
        assertEquals("sam", form.text)
        runTimers()
        assertEquals(0, creates.size)
        // Try again: the same name, which goes through once approved
        assertTrue(form.canCreate)
        model.create()
        assertNull(form.result)
        assertEquals("sam", creates.single().first)
        answerCreate(SidecarAnswer.Done(""))
        assertEquals(listOf(false, true), answered)
        // another name is another address: the wait is no longer this form's
        model.settle()
        typed()
        model.create()
        answerCreate(SidecarAnswer.CosignsPending("02"))
        assertEquals(BurnerCreateResult.Waiting, form.result)
        model.edit("samuel")
        assertNull(form.result)
    }

    @Test
    fun anApprovalNeverMakesTheAddressUnlessThePersonAskedForThat() {
        typed()
        model.create()
        // the plain create: its approval leaves the address to another press
        assertNull(approval)
        answerCreate(SidecarAnswer.ApprovalPending("01"))
        assertEquals(BurnerCreateResult.Waiting, form.result)
        assertTrue(creates.isEmpty())
        model.create()
        assertNull(approval)
        answerCreate(SidecarAnswer.Done("sam@net.example"))
        assertEquals(listOf(true), answered.filter { it })
        // the choice is one press's, not the form's
        model.settle()
        typed()
        model.create(finishOnApproval = true)
        assertNotNull(approval)
        answerCreate(SidecarAnswer.Refused(code = "MAIL_REFUSED", message = "synthetic"))
        model.create()
        assertNull(approval)
    }

    @Test
    fun aLocalAddressFinishesOnceWithoutAnotherPress() {
        typed()
        model.create(finishOnApproval = true)
        approval!!(BurnerPendingApproval { false })
        assertEquals(BurnerCreateResult.AwaitingApproval, form.result)
        assertFalse(form.canCreate)
        model.create(finishOnApproval = true)
        model.edit("changed")
        assertEquals("sam", form.text)
        assertEquals(1, creates.size)
        val finish = creates.removeFirst().second
        finish(SidecarAnswer.Done("sam@net.example"))
        finish(SidecarAnswer.Done("sam@net.example"))
        assertEquals(listOf(true), answered)
        assertTrue(form.creating)
        model.settle()
        assertEquals("", form.text)
    }

    @Test
    fun editsWithdrawTheNameAndAStaleAnswerCannotReplaceIt() {
        typed()
        model.create(finishOnApproval = true)
        var withdrawals = 0
        approval!!(BurnerPendingApproval {
            withdrawals += 1
            true
         })
        model.edit("samantha")
        assertEquals(1, withdrawals)
        answerCreate(SidecarAnswer.Done("sam@net.example"))
        assertTrue(answered.isEmpty())
        assertEquals("samantha", form.text)
        runTimers()
        answerCheck()
        model.create(finishOnApproval = true)
        approval!!(BurnerPendingApproval {
            withdrawals += 1
            true
         })
        model.forget()
        answerCreate(SidecarAnswer.Done("samantha@net.example"))
        assertEquals(2, withdrawals)
        assertTrue(answered.isEmpty())
        assertEquals("", form.text)
    }

    @Test
    fun aRefusedLiveAddressKeepsItsNameAndCanBeTriedManually() {
        typed()
        model.create(finishOnApproval = true)
        approval!!(BurnerPendingApproval { false })
        answerCreate(SidecarAnswer.Refused(code = "MAIL_REFUSED", message = "synthetic"))
        assertTrue(form.canCreate)
        assertEquals("sam", form.text)
        assertEquals(listOf(false), answered)
        assertTrue(creates.isEmpty())
    }

    @Test
    fun everyRefusalSaysWhatItIsAndKeepsTheName() {
        for ((answer, result) in listOf(
            SidecarAnswer.Refused("MAIL_INVALID", "m") to BurnerCreateResult.Refused(R.string.burner_check_invalid, ""),
            SidecarAnswer.Refused("MAIL_NO_MAILBOX", "m") to BurnerCreateResult.Refused(R.string.burner_create_no_mailbox, ""),
            SidecarAnswer.Refused("MAIL_UNAVAILABLE", "m") to BurnerCreateResult.Refused(R.string.burner_unavailable, "m"),
            SidecarAnswer.Refused("MAIL_REFUSED", "m") to BurnerCreateResult.Refused(R.string.burner_create_refused, "m"),
            SidecarAnswer.Refused("a newer code", "m") to BurnerCreateResult.Refused(R.string.burner_create_refused, "m"),
            SidecarAnswer.Refused(SidecarAnswers.CODE_ERROR, "m") to BurnerCreateResult.Refused(R.string.burner_create_refused, "m"),
            SidecarAnswer.Refused(SidecarAnswers.CODE_MALFORMED_ANSWER, "") to BurnerCreateResult.Unreadable,
        )) {
            model.reset()
            typed()
            model.create()
            answerCreate(answer)
            assertEquals("$answer", result, form.result)
            assertEquals("$answer", "sam", form.text)
            assertTrue("$answer", form.canCreate)
            // whatever it was, the book is read again: it may have been made
            assertEquals("$answer", false, answered.last())
        }
    }

    @Test
    fun anAddressSomeoneTookMeanwhileIsTakenAndCannotBeAskedAgain() {
        typed()
        model.create()
        answerCreate(SidecarAnswer.Refused("MAIL_TAKEN", "mail config: the address is taken"))
        assertEquals(BurnerCheck.Refused(R.string.burner_check_taken), form.check)
        assertEquals(BurnerCreateResult.Refused(R.string.burner_create_refused, ""), form.result)
        assertFalse(form.canCreate)
    }

    @Test
    fun aCreateThatCouldNotBeAskedLeavesTheForm() {
        typed()
        open = false
        model.create()
        assertFalse(form.creating)
        assertEquals("sam", form.text)
        assertEquals(listOf<Boolean>(), answered)
    }

    @Test
    fun aResetDropsWhatIsOnItsWayAndForgetDropsTheDomainToo() {
        typed()
        model.create()
        model.reset()
        assertEquals(BurnerAddressForm(suffix = "@net.example"), form)
        answerCreate(SidecarAnswer.ApprovalPending("01"))
        assertNull(form.result)
        assertEquals(listOf<Boolean>(), answered)
        // and what is yet to be checked
        model.edit("receipts")
        model.reset()
        runTimers()
        assertEquals(0, checks.size)
        // after a reset a name may be filled in again
        model.suggest("sam")
        assertEquals("sam", form.text)
        model.forget()
        assertEquals(BurnerAddressForm(), form)
    }

    @Test
    fun everyChangeIsTold() {
        var told = changes
        for (act in listOf<() -> Unit>(
            { model.setSuffix("@net.example") },
            { model.edit("sam") },
            { runTimers().also { answerCheck() } },
            { model.create() },
            { answerCreate(SidecarAnswer.ApprovalPending("01")) },
            { model.reset() },
        )) {
            act()
            assertTrue(told < changes)
            told = changes
        }
        // the same domain again, or none, is no change
        model.setSuffix("@net.example")
        model.setSuffix("")
        assertEquals(told, changes)
        assertEquals("@net.example", form.suffix)
    }
}

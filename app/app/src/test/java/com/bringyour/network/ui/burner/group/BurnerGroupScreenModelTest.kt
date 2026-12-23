package com.bringyour.network.ui.burner.group

import com.bringyour.network.sidecar.SidecarAnswer
import com.bringyour.network.sidecar.SidecarHostState
import com.bringyour.network.ui.burner.BurnerAddressCheck
import com.bringyour.network.ui.burner.BurnerBook
import com.bringyour.network.ui.burner.BurnerBookPart
import com.bringyour.network.ui.burner.BurnerCount
import com.bringyour.network.ui.burner.BurnerCoverage
import com.bringyour.network.ui.burner.BurnerFailure
import com.bringyour.network.ui.burner.BurnerGroup
import com.bringyour.network.ui.burner.BurnerMember
import com.bringyour.network.ui.burner.BurnerPerson
import com.bringyour.network.ui.burner.BurnerRead
import com.bringyour.network.ui.burner.BurnerTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BurnerGroupScreenModelTest {
    @Test
    fun onlyTheCurrentCheckedAddressCanCreateTheGroup() {
        val fixture = Fixture(GroupPlace.New)
        val model = fixture.model
        model.editLocalPart(" Ca Bin ")
        fixture.timers.removeFirst().run()
        val stale = fixture.controller.checks.removeFirst()
        assertEquals("cabin", stale.localPart)
        model.editLocalPart("trip")
        stale.answer(BurnerRead.Ok(BurnerAddressCheck("cabin@net.test", true, "")))
        fixture.posted()
        assertFalse(model.ui.canCreate)
        fixture.timers.removeFirst().run()
        fixture.controller.checks.removeFirst().answer(BurnerRead.Ok(BurnerAddressCheck("trip@net.test", true, "")))
        fixture.posted()
        model.editDisplayName("Cabin trip")
        model.editPrivate(true)
        model.togglePerson(peer)
        model.togglePerson("outside the book")
        model.create()
        model.create()
        val call = fixture.controller.changes.single()
        assertEquals(GroupAction.Create("trip", "Cabin trip", true, listOf(me, peer), me), call.action)
        call.answer(GroupResult(SidecarAnswer.ApprovalPending("approval")))
        fixture.posted()
        assertFalse(model.ui.created)
        assertEquals("", model.ui.createdAddress)
        assertEquals(1, fixture.controller.changes.size)
        model.create()
        fixture.controller.changes.removeLast().answer(GroupResult(SidecarAnswer.Done(""), added = listOf(me, peer)))
        fixture.posted()
        assertTrue(model.ui.created)
        assertEquals("", model.ui.createdAddress)
        fixture.answerBook(snapshot(listOf(group.copy(address = "trip@net.test", localPart = "trip"))))
        assertEquals("trip@net.test", model.ui.createdAddress)
    }

    @Test
    fun anIncompletePeopleReadPreservesTheSelectionAndBlocksCreateUntilRecovery() {
        val fixture = Fixture(GroupPlace.New)
        val model = fixture.model
        model.editLocalPart("trip")
        fixture.timers.removeFirst().run()
        fixture.controller.checks.removeFirst().answer(BurnerRead.Ok(BurnerAddressCheck("trip@net.test", true, "")))
        fixture.posted()
        model.togglePerson(peer)
        assertTrue(model.ui.canCreate)

        fixture.controller.bookChanged()
        fixture.posted()
        fixture.answerBook(
            snapshot().copy(
                people = emptyList(),
                unavailable = mapOf(BurnerBookPart.PEOPLE to BurnerFailure(BurnerFailure.CODE_UNAVAILABLE, "")),
            ),
        )
        assertEquals(setOf(me, peer), model.ui.selected)
        assertFalse(model.ui.canCreate)
        model.create()
        assertTrue(fixture.controller.changes.isEmpty())

        fixture.controller.bookChanged()
        fixture.posted()
        fixture.answerBook(snapshot())
        model.create()
        assertEquals(GroupAction.Create("trip", "", false, listOf(me, peer), me), fixture.controller.changes.single().action)
    }

    @Test
    fun alreadyAddedAndUnknownPeopleCannotBeSentBackToTheSdk() {
        val fixture = Fixture(GroupPlace.AddPeople(address))
        assertEquals(listOf(peer, third), fixture.model.ui.candidates.map { it.id })
        fixture.model.togglePerson(me)
        fixture.model.togglePerson("unknown")
        assertFalse(fixture.model.ui.canAdd)
        fixture.model.togglePerson(peer)
        fixture.model.togglePerson(third)
        fixture.model.addSelected()
        val request = fixture.controller.changes.removeFirst()
        assertEquals(GroupAction.Add(group.target(), listOf(peer, third), me), request.action)
        val refused = SidecarAnswer.Refused("MAIL_REFUSED", "group full")
        request.answer(GroupResult(refused, added = listOf(peer), failed = listOf(GroupMemberResult(third, refused))))
        fixture.posted()
        assertEquals(setOf(third), fixture.model.ui.selected)
        assertEquals(third, fixture.model.ui.result?.failed?.single()?.memberId)
    }

    @Test
    fun replacingAGroupsRepoCancelsConfirmationAndTheOldRemoveAction() {
        val fixture = Fixture(GroupPlace.Detail(address), snapshot(listOf(group.copy(members = group.members + peerRow))))
        fixture.model.askDelete()
        assertTrue(fixture.model.ui.confirmingDelete)
        val replaced = group.copy(repoId = "new repo", members = group.members + peerRow)
        fixture.controller.bookChanged()
        fixture.posted()
        fixture.answerBook(snapshot(listOf(replaced)))
        fixture.model.delete()
        fixture.model.askRemove(peer, group.repoId)
        assertNull(fixture.model.ui.confirmingRemove)
        fixture.model.remove()
        assertTrue(fixture.controller.changes.isEmpty())
        fixture.model.askDelete()
        fixture.model.delete()
        assertEquals(GroupAction.Delete(replaced.target()), fixture.controller.changes.single().action)
    }

    @Test
    fun theManagersRemoveUsesTheExactBookMemberAndLocalPart() {
        val managed = group.copy(members = group.members + peerRow)
        val fixture = Fixture(GroupPlace.Detail(address), snapshot(listOf(managed)))
        for (nobody in listOf("unknown", me)) {
            fixture.model.askRemove(nobody, group.repoId)
            assertNull(fixture.model.ui.confirmingRemove)
            fixture.model.remove()
        }
        assertTrue(fixture.controller.changes.isEmpty())
        fixture.removePeer()
        assertEquals(GroupAction.Remove(group.target(), peer), fixture.controller.changes.single().action)
    }

    @Test
    fun nobodyIsRemovedBeforeTheManagerConfirmsThatVeryPerson() {
        val managed = group.copy(members = group.members + peerRow)
        val fixture = Fixture(GroupPlace.Detail(address), snapshot(listOf(managed)))
        val model = fixture.model
        model.askRemove(peer, group.repoId)
        assertEquals(peer, model.ui.confirmingRemove?.id)
        assertTrue(fixture.controller.changes.isEmpty())
        model.cancelRemove()
        assertNull(model.ui.confirmingRemove)
        model.remove()
        assertTrue(fixture.controller.changes.isEmpty())

        // one confirmation removes once
        model.askRemove(peer, group.repoId)
        model.remove()
        assertNull(model.ui.confirmingRemove)
        model.remove()
        assertEquals(1, fixture.controller.changes.size)
    }

    @Test
    fun aRemovalConfirmationEndsWhenWhatItNamedIsNoLongerSo() {
        val managed = group.copy(members = group.members + peerRow)
        for (after in listOf(
            snapshot(listOf(managed.copy(repoId = "new repo"))),
            snapshot(listOf(group)),
            snapshot(listOf(managed.copy(manages = false))),
            snapshot(emptyList()),
            snapshot(listOf(managed)).copy(
                unavailable = mapOf(BurnerBookPart.GROUPS to BurnerFailure(BurnerFailure.CODE_UNAVAILABLE, "")),
            ),
        )) {
            val fixture = Fixture(GroupPlace.Detail(address), snapshot(listOf(managed)))
            fixture.model.askRemove(peer, group.repoId)
            fixture.controller.bookChanged()
            fixture.posted()
            fixture.answerBook(after)
            assertNull(fixture.model.ui.confirmingRemove)
            fixture.model.remove()
            assertTrue(fixture.controller.changes.isEmpty())
        }
    }

    @Test
    fun leavingTheScreenDropsARemovalConfirmation() {
        val managed = group.copy(members = group.members + peerRow)
        val fixture = Fixture(GroupPlace.Detail(address), snapshot(listOf(managed)))
        fixture.model.askRemove(peer, group.repoId)
        fixture.model.hide()
        fixture.model.show(GroupPlace.Detail(address))
        fixture.answerBook(snapshot(listOf(managed)))
        assertNull(fixture.model.ui.confirmingRemove)
        fixture.model.remove()
        assertTrue(fixture.controller.changes.isEmpty())
    }

    @Test
    fun readOnlyGroupsKeepTheirScopedPreviewAndCannotBeChanged() {
        val fixture = Fixture(GroupPlace.Detail(address), snapshot(listOf(group.copy(manages = false))))
        fixture.model.askDelete()
        fixture.model.delete()
        fixture.model.askRemove(me, group.repoId)
        fixture.model.remove()
        assertTrue(fixture.controller.changes.isEmpty())
        val read = fixture.controller.previews.removeFirst()
        assertEquals(group.target(), read.target)
        val preview = GroupPreview(BurnerCount(2, false), listOf(GroupPreviewMessage("message", "Guest", "Hello", true)))
        read.answer(BurnerRead.Ok(preview))
        fixture.posted()
        assertEquals(preview, fixture.model.ui.preview)
        fixture.controller.inboxChanged()
        fixture.posted()
        val late = fixture.controller.previews.removeFirst()
        fixture.model.hide()
        late.answer(BurnerRead.Ok(preview))
        fixture.posted()
        assertNull(fixture.model.ui.preview)
    }

    @Test
    fun previewFailureAndRetryStayWithTheSelectedRepository() {
        val fixture = Fixture(GroupPlace.Detail(address))
        val model = fixture.model
        val failure = BurnerFailure(BurnerFailure.CODE_UNAVAILABLE, "")

        assertTrue(model.ui.previewLoading)
        fixture.controller.previews.removeFirst().answer(BurnerRead.Failed(failure))
        fixture.posted()
        assertFalse(model.ui.previewLoading)
        assertEquals(failure, model.ui.previewFailure)
        assertNull(model.ui.preview)

        model.retry()
        fixture.answerBook(snapshot())
        assertTrue(model.ui.previewLoading)
        assertNull(model.ui.previewFailure)

        fixture.controller.inboxChanged()
        fixture.posted()
        fixture.controller.previews.removeFirst().answer(BurnerRead.Failed(failure))
        fixture.posted()
        assertTrue(model.ui.previewLoading)
        assertNull(model.ui.previewFailure)

        val unknown = GroupPreview(null, emptyList())
        fixture.controller.previews.removeFirst().answer(BurnerRead.Ok(unknown))
        fixture.posted()
        assertFalse(model.ui.previewLoading)
        assertEquals(unknown, model.ui.preview)

        fixture.controller.inboxChanged()
        fixture.posted()
        assertTrue(model.ui.previewLoading)
        assertEquals(unknown, model.ui.preview)
        val former = fixture.controller.previews.removeFirst()
        fixture.controller.bookChanged()
        fixture.posted()
        val replacement = group.copy(repoId = "replacement")
        fixture.answerBook(snapshot(listOf(replacement)))
        former.answer(BurnerRead.Failed(failure))
        fixture.posted()
        assertTrue(model.ui.previewLoading)
        assertNull(model.ui.previewFailure)
        assertNull(model.ui.preview)

        val current = fixture.controller.previews.removeFirst()
        assertEquals(replacement.target(), current.target)
        val empty = GroupPreview(BurnerCount(0, false), emptyList())
        current.answer(BurnerRead.Ok(empty))
        fixture.posted()
        assertFalse(model.ui.previewLoading)
        assertNull(model.ui.previewFailure)
        assertEquals(empty, model.ui.preview)
    }

    @Test
    fun bookFailurePreservesTheScrollAnchorUntilTheAuthorizedTargetChanges() {
        val failure = BurnerFailure(BurnerFailure.CODE_UNAVAILABLE, "")
        val replies = listOf<BurnerRead<BurnerBook>>(
            BurnerRead.Failed(failure),
            BurnerRead.Ok(snapshot(emptyList()).copy(unavailable = mapOf(BurnerBookPart.GROUPS to failure))),
        )
        for (reply in replies) {
            val fixture = Fixture(GroupPlace.Detail(address))
            val model = fixture.model
            val version = model.ui.bodyScrollVersion
            model.askDelete()
            assertTrue(model.ui.confirmingDelete)

            fixture.controller.bookChanged()
            fixture.posted()
            fixture.controller.books.removeFirst()(reply)
            fixture.posted()
            assertEquals(failure, model.ui.failure)
            assertEquals(version, model.ui.bodyScrollVersion)
            assertNull(model.ui.group)
            assertFalse(model.ui.canManage)
            assertFalse(model.ui.confirmingDelete)

            model.retry()
            fixture.answerBook(snapshot())
            assertEquals(group, model.ui.group)
            assertEquals(version, model.ui.bodyScrollVersion)
            assertFalse(model.ui.confirmingDelete)
            model.delete()
            assertTrue(fixture.controller.changes.isEmpty())
            model.askDelete()
            assertTrue(model.ui.confirmingDelete)
            model.cancelDelete()

            val replacement = group.copy(repoId = "replacement")
            fixture.controller.bookChanged()
            fixture.posted()
            fixture.answerBook(snapshot(listOf(replacement)))
            assertEquals(replacement, model.ui.group)
            val replacementVersion = model.ui.bodyScrollVersion
            assertNotEquals(version, replacementVersion)

            model.setSidecar("another-owner")
            assertNull(model.ui.group)
            assertNotEquals(replacementVersion, model.ui.bodyScrollVersion)
        }
    }

    @Test
    fun inviteCodeIsShownOnlyForAnExplicitAuthorizedActionAndClearsOnHide() {
        val fixture = Fixture(GroupPlace.AddPeople(address))
        fixture.answerDirectory(GroupDirectory(false, true, "owner", emptyMap()))
        fixture.model.askInvite()
        assertFalse(fixture.model.ui.inviting)
        fixture.controller.teamChanged()
        fixture.posted()
        fixture.answerDirectory(GroupDirectory(true, true, "owner", emptyMap(), memberId = me))
        fixture.model.askInvite()
        fixture.model.editInviteEmail("guest@example.test")
        fixture.model.sendInvite()
        val first = fixture.controller.changes.removeFirst()
        val action = first.action as GroupAction.Invite
        assertEquals(me, action.memberId)
        assertEquals("guest@example.test", action.email)
        val invite = GroupInvitation("test-invitation", 3000)
        first.answer(GroupResult(SidecarAnswer.Done(""), invitation = invite))
        fixture.posted()
        assertEquals(invite, fixture.model.ui.invitation)
        assertTrue(fixture.model.mayCopy(invite))
        fixture.model.hide()
        assertNull(fixture.model.ui.invitation)
        assertFalse(fixture.model.mayCopy(invite))
        fixture.model.show(GroupPlace.AddPeople(address))
        fixture.answerBook(snapshot())
        fixture.answerDirectory(GroupDirectory(true, true, "owner", emptyMap(), memberId = me))
        fixture.model.askInvite()
        fixture.model.editInviteEmail("another@example.test")
        fixture.model.sendInvite()
        val late = fixture.controller.changes.removeFirst()
        fixture.model.hide()
        late.answer(GroupResult(SidecarAnswer.Done(""), invitation = invite))
        fixture.posted()
        assertNull(fixture.model.ui.invitation)
    }

    @Test
    fun aReplacementGroupDropsItsFormerPreviewImmediatelyAndIgnoresLateMail() {
        val fixture = Fixture(GroupPlace.Detail(address))
        val oldPreview = GroupPreview(BurnerCount(3, false), listOf(GroupPreviewMessage("old", "Guest", "Former group", true)))
        fixture.controller.previews.removeFirst().answer(BurnerRead.Ok(oldPreview))
        fixture.posted()
        assertEquals(oldPreview, fixture.model.ui.preview)
        fixture.controller.inboxChanged()
        fixture.posted()
        val late = fixture.controller.previews.removeFirst()

        fixture.controller.bookChanged()
        fixture.posted()
        fixture.answerBook(snapshot(listOf(group.copy(repoId = "replacement"))))
        assertNull(fixture.model.ui.preview)
        late.answer(BurnerRead.Ok(oldPreview))
        fixture.posted()
        assertNull(fixture.model.ui.preview)
    }

    @Test
    fun reopeningAGroupDetailIgnoresOldBookAndPreviewUntilTheFreshGroupIsKnown() {
        val fixture = Fixture(GroupPlace.Detail(address))
        val old = fixture.controller.previews.removeFirst()
        fixture.controller.bookChanged()
        fixture.posted()
        val formerBook = fixture.controller.books.removeFirst()

        fixture.model.hide()
        fixture.model.show(GroupPlace.Detail(address))
        fixture.controller.inboxChanged()
        fixture.posted()
        assertTrue(fixture.controller.previews.isEmpty())
        assertTrue(fixture.model.ui.loading)

        formerBook(BurnerRead.Ok(snapshot()))
        old.answer(BurnerRead.Ok(GroupPreview(null, listOf(GroupPreviewMessage("old", "Guest", "Former group", true)))))
        fixture.posted()
        assertNull(fixture.model.ui.group)
        assertNull(fixture.model.ui.preview)
        assertTrue(fixture.controller.previews.isEmpty())

        val replacement = group.copy(repoId = "replacement")
        fixture.answerBook(snapshot(listOf(replacement)))
        assertEquals(replacement, fixture.model.ui.group)
        assertNull(fixture.model.ui.preview)
        val current = fixture.controller.previews.single()
        assertEquals(replacement.target(), current.target)
        val latest = GroupPreview(null, listOf(GroupPreviewMessage("new", "Guest", "Current group", true)))
        current.answer(BurnerRead.Ok(latest))
        fixture.posted()
        assertEquals(latest, fixture.model.ui.preview)
    }

    @Test
    fun reopeningTheSameManagedGroupKeepsItsPendingRemoveAndOriginalReceipt() {
        val managed = group.copy(members = group.members + peerRow)
        val fixture = Fixture(GroupPlace.Detail(address), snapshot(listOf(managed)))
        fixture.removePeer()
        val pending = fixture.controller.changes.removeFirst()

        fixture.model.hide()
        fixture.model.show(GroupPlace.Detail(address))
        assertFalse(fixture.model.ui.canManage)
        fixture.answerBook(snapshot(listOf(managed)))
        assertTrue(fixture.model.ui.busy)
        fixture.removePeer()
        assertTrue(fixture.controller.changes.isEmpty())

        val refusal = SidecarAnswer.Refused("MAIL_REFUSED", "synthetic")
        pending.answer(GroupResult(refusal))
        fixture.posted()
        assertEquals(refusal, fixture.model.ui.result?.outcome)
        assertFalse(fixture.model.ui.busy)
    }

    @Test
    fun reopeningAReplacementCannotShowTheFormerGroupsDeleteReceipt() {
        for (replyBeforeBook in listOf(false, true)) {
            val fixture = Fixture(GroupPlace.Detail(address))
            fixture.model.askDelete()
            fixture.model.delete()
            val pending = fixture.controller.changes.removeFirst()

            fixture.model.hide()
            val deletion = GroupResult(SidecarAnswer.Done(""))
            if (replyBeforeBook) {
                pending.answer(deletion)
                fixture.posted()
                assertFalse(fixture.model.ui.deleted)
                assertNull(fixture.model.ui.result)
            }
            fixture.model.show(GroupPlace.Detail(address))
            assertFalse(fixture.model.ui.deleted)
            assertNull(fixture.model.ui.result)
            if (!replyBeforeBook) {
                fixture.answerBook(snapshot(emptyList()))
                assertTrue(fixture.model.ui.busy)
                fixture.controller.bookChanged()
                fixture.posted()
            }

            val replacement = group.copy(repoId = "replacement")
            fixture.answerBook(snapshot(listOf(replacement)))
            if (!replyBeforeBook) {
                pending.answer(deletion)
                fixture.posted()
            }
            assertEquals(replacement, fixture.model.ui.group)
            assertFalse(fixture.model.ui.deleted)
            assertNull(fixture.model.ui.result)
            assertTrue(fixture.model.ui.canManage)
            assertEquals(replacement.target(), fixture.controller.previews.last().target)
        }
    }

    @Test
    fun aDeleteThatCompletedWhileHiddenShowsSuccessAfterBookConfirmsItsGroupIsGone() {
        val fixture = Fixture(GroupPlace.Detail(address))
        fixture.model.askDelete()
        fixture.model.delete()
        val pending = fixture.controller.changes.removeFirst()

        fixture.model.hide()
        pending.answer(GroupResult(SidecarAnswer.Done("")))
        fixture.posted()
        fixture.model.show(GroupPlace.Detail(address))
        assertFalse(fixture.model.ui.deleted)

        fixture.answerBook(snapshot(emptyList()))
        assertTrue(fixture.model.ui.deleted)
        assertNull(fixture.model.ui.group)
        assertNull(fixture.model.ui.preview)
    }

    @Test
    fun aPendingDeleteStillShowsSuccessWhenBookConfirmsTheAbsenceBeforeItsReply() {
        val fixture = Fixture(GroupPlace.Detail(address))
        fixture.model.askDelete()
        fixture.model.delete()
        val pending = fixture.controller.changes.removeFirst()

        fixture.model.hide()
        fixture.model.show(GroupPlace.Detail(address))
        fixture.answerBook(snapshot(emptyList()))
        assertTrue(fixture.model.ui.busy)
        assertFalse(fixture.model.ui.deleted)
        assertNull(fixture.model.ui.preview)

        pending.answer(GroupResult(SidecarAnswer.Done("")))
        fixture.posted()
        assertFalse(fixture.model.ui.busy)
        assertTrue(fixture.model.ui.deleted)
        fixture.answerBook(snapshot(emptyList()))
        assertTrue(fixture.model.ui.deleted)
    }

    @Test
    fun reopeningTheSameGroupWithoutManagementDropsTheFormerCompletion() {
        val fixture = Fixture(GroupPlace.Detail(address))
        fixture.model.askDelete()
        fixture.model.delete()
        val pending = fixture.controller.changes.removeFirst()

        fixture.model.hide()
        pending.answer(GroupResult(SidecarAnswer.Done("")))
        fixture.posted()
        fixture.model.show(GroupPlace.Detail(address))
        val readOnly = group.copy(manages = false)
        fixture.answerBook(snapshot(listOf(readOnly)))

        assertEquals(readOnly, fixture.model.ui.group)
        assertFalse(fixture.model.ui.deleted)
        assertFalse(fixture.model.ui.canManage)
        assertEquals(readOnly.target(), fixture.controller.previews.last().target)
    }

    @Test
    fun aReplacementGroupRequiresNewSelectionsAndDropsAnOldAddReceipt() {
        val fixture = Fixture(GroupPlace.AddPeople(address))
        fixture.model.togglePerson(peer)
        fixture.model.addSelected()
        val stale = fixture.controller.changes.removeFirst()
        fixture.controller.bookChanged()
        fixture.posted()
        val replacement = group.copy(repoId = "replacement")
        fixture.answerBook(snapshot(listOf(replacement)))
        stale.answer(GroupResult(SidecarAnswer.Done(""), added = listOf(peer)))
        fixture.posted()
        assertNull(fixture.model.ui.result)
        assertTrue(fixture.model.ui.selected.isEmpty())
        fixture.model.addSelected()
        assertTrue(fixture.controller.changes.isEmpty())
        fixture.model.togglePerson(peer)
        fixture.model.addSelected()
        assertEquals(GroupAction.Add(replacement.target(), listOf(peer), me), fixture.controller.changes.single().action)
    }

    @Test
    fun teamDowngradeClearsAVisibleInviteAndSignOutDropsAPendingInvite() {
        val fixture = Fixture(GroupPlace.AddPeople(address))
        val owner = GroupDirectory(true, true, "owner", emptyMap(), memberId = me)
        fixture.answerDirectory(owner)
        fixture.model.askInvite()
        fixture.model.editInviteEmail("guest@example.test")
        fixture.model.sendInvite()
        val token = GroupInvitation("code", 3000)
        fixture.controller.changes.removeFirst().answer(GroupResult(SidecarAnswer.Done(""), invitation = token))
        fixture.posted()
        assertTrue(fixture.model.mayCopy(token))
        fixture.controller.teamChanged()
        fixture.posted()
        fixture.answerDirectory(owner.copy(role = "member"))
        assertNull(fixture.model.ui.invitation)
        assertFalse(fixture.model.mayCopy(token))

        fixture.controller.teamChanged()
        fixture.posted()
        fixture.answerDirectory(owner)
        fixture.model.askInvite()
        fixture.model.editInviteEmail("another@example.test")
        fixture.model.sendInvite()
        val pending = fixture.controller.changes.removeFirst()
        fixture.controller.teamChanged()
        fixture.posted()
        fixture.answerDirectory(owner.copy(signedIn = false))
        assertFalse(fixture.model.ui.inviting)
        pending.answer(GroupResult(SidecarAnswer.Done(""), invitation = token))
        fixture.posted()
        assertNull(fixture.model.ui.invitation)
    }

    @Test
    fun teamStateMustMatchTheBookAndInvalidatedSignInCannotDeliverAReceipt() {
        val fixture = Fixture(GroupPlace.AddPeople(address))
        val other = GroupDirectory(true, true, "owner", emptyMap(), memberId = third)
        fixture.answerDirectory(other)
        fixture.model.askInvite()
        assertFalse(fixture.model.ui.canInvite)
        assertFalse(fixture.model.ui.inviting)

        fixture.controller.teamChanged()
        fixture.posted()
        fixture.answerDirectory(other.copy(memberId = me))
        fixture.model.askInvite()
        fixture.model.editInviteEmail("guest@example.test")
        fixture.model.sendInvite()
        val queued = fixture.controller.changes.removeFirst()
        fixture.controller.teamSignInCurrent = false
        fixture.model.teamSignInChanged()
        assertFalse(fixture.model.ui.inviting)
        assertFalse(fixture.model.ui.busy)
        queued.answer(GroupResult(SidecarAnswer.Done(""), invitation = GroupInvitation("late code", 3000)))
        fixture.posted()
        assertNull(fixture.model.ui.invitation)
        assertNull(fixture.model.ui.result)
    }

    @Test
    fun aLaterTeamPageRoleRefusalDropsEarlierNamesAndRevokesTheDisplayedInvite() {
        val fixture = Fixture(GroupPlace.AddPeople(address))
        val named = GroupTeamMember(peer, "A peer", "")
        val cached = GroupDirectory(true, true, "owner", mapOf(peer to named), memberId = me)
        fixture.answerDirectory(cached)
        assertEquals("A peer", fixture.model.ui.candidates.first { it.id == peer }.name)
        fixture.model.askInvite()
        fixture.model.editInviteEmail("guest@example.test")
        fixture.model.sendInvite()
        val invitation = GroupInvitation("one-time code", 3000)
        fixture.controller.changes.removeFirst().answer(GroupResult(SidecarAnswer.Done(""), invitation = invitation))
        fixture.posted()
        assertTrue(fixture.model.mayCopy(invitation))

        val cursors = mutableListOf<String>()
        val denied = BurnerRead.Failed(BurnerFailure("role", ""))
        val directory = readGroupDirectory(cached, me, setOf(peer, third), GroupSettings.default().teamPageLimit) { after ->
            cursors.add(after)
            if (after.isEmpty()) BurnerRead.Ok(GroupMemberPage(listOf(named), more = true)) else denied
        }
        assertEquals(listOf("", peer), cursors)
        assertEquals(denied, directory)
        fixture.controller.teamChanged()
        fixture.posted()
        fixture.answerDirectory(directory)
        assertNull(fixture.model.ui.directory)
        assertNull(fixture.model.ui.invitation)
        assertFalse(fixture.model.ui.canInvite)
        assertFalse(fixture.model.mayCopy(invitation))
        assertEquals("", fixture.model.ui.candidates.first { it.id == peer }.name)
    }

    @Test
    fun anExplicitInviteAuthorityRefusalClosesTheFormAndDropsCachedDirectory() {
        for (code in listOf("role", "wrong_member")) {
            val fixture = Fixture(GroupPlace.AddPeople(address))
            val names = mapOf(peer to GroupTeamMember(peer, "A peer", ""))
            fixture.answerDirectory(GroupDirectory(true, true, "owner", names, memberId = me))
            fixture.model.askInvite()
            fixture.model.editInviteEmail("guest@example.test")
            fixture.model.sendInvite()
            val refusal = SidecarAnswer.Refused(code, "")
            fixture.controller.changes.removeFirst().answer(GroupResult(refusal))
            fixture.posted()
            assertNull(fixture.model.ui.directory)
            assertFalse(fixture.model.ui.inviting)
            assertFalse(fixture.model.ui.canInvite)
            assertEquals(refusal, fixture.model.ui.result?.outcome)
            assertEquals("", fixture.model.ui.candidates.first { it.id == peer }.name)
        }
    }

    @Test
    fun pickerSearchCanFindAMemberByTheIdShownWhenTheyHaveNoAddress() {
        val initial = snapshot().let { book ->
            book.copy(people = book.people.map { if (it.memberId == third) it.copy(addresses = emptyList()) else it })
        }
        val fixture = Fixture(GroupPlace.AddPeople(address), initial)
        fixture.model.searchPeople(third)
        assertEquals(third, fixture.model.ui.candidates.single().id)
        assertEquals("", fixture.model.ui.candidates.single().address)
    }

    @Test
    fun personalNetworkGuidanceShowsOnlyTheVerifiedOwnerOnNewGroup() {
        val fixture = Fixture(GroupPlace.New, initialScope = GroupPeopleScope.Memberless)
        val model = fixture.model
        assertEquals(GroupPeopleScope.Memberless, model.ui.peopleScope)
        assertEquals(listOf(me), model.ui.candidates.map { it.id })
        assertEquals(setOf(me), model.ui.selected)
        model.togglePerson(peer)
        fixture.answerDirectory(GroupDirectory(true, true, "owner", emptyMap(), memberId = me))
        model.askInvite()
        assertFalse(model.ui.canInvite)
        assertFalse(model.ui.inviting)
        model.editLocalPart("trip")
        fixture.timers.removeFirst().run()
        fixture.controller.checks.removeFirst().answer(BurnerRead.Ok(BurnerAddressCheck("trip@net.test", true, "")))
        fixture.posted()
        model.create()
        assertEquals(GroupAction.Create("trip", "", false, listOf(me), me), fixture.controller.changes.single().action)
    }

    @Test
    fun personalAddPeopleShowsTheOwnerAndNeverReaddsAnExistingMember() {
        val fixture = Fixture(GroupPlace.AddPeople(address), initialScope = GroupPeopleScope.Memberless)
        val model = fixture.model
        assertEquals(GroupPeopleScope.Memberless, model.ui.peopleScope)
        assertEquals(me, model.ui.candidates.single().id)
        assertTrue(model.ui.candidates.single().alreadyMember)
        model.togglePerson(me)
        model.togglePerson(peer)
        model.askInvite()
        model.addSelected()
        assertFalse(model.ui.canAdd)
        assertFalse(model.ui.inviting)
        assertTrue(fixture.controller.changes.isEmpty())

        val eligible = group.copy(members = emptyList())
        fixture.controller.bookChanged()
        fixture.posted()
        fixture.answerBook(snapshot(listOf(eligible)))
        assertFalse(model.ui.candidates.single().alreadyMember)
        model.togglePerson(me)
        model.addSelected()
        assertEquals(GroupAction.Add(eligible.target(), listOf(me), me), fixture.controller.changes.single().action)
    }

    @Test
    fun standingTeamWithoutAMatchingMemberKeepsItsTeamStateAndWithholdsPeerWrites() {
        val fixture = Fixture(GroupPlace.AddPeople(address), initialScope = GroupPeopleScope.StandingTeam)
        fixture.answerDirectory(BurnerRead.Failed(BurnerFailure("role", "")))
        assertEquals(GroupPeopleScope.StandingTeam, fixture.model.ui.peopleScope)
        assertEquals(listOf(me), fixture.model.ui.candidates.map { it.id })
        fixture.model.togglePerson(third)
        fixture.model.askInvite()
        fixture.model.addSelected()
        assertFalse(fixture.model.ui.inviting)
        assertTrue(fixture.controller.changes.isEmpty())
    }

    @Test
    fun losingTeamProofDiscardsPeerSelectionSearchAndLateAddReceipt() {
        val fixture = Fixture(GroupPlace.AddPeople(address))
        fixture.model.togglePerson(peer)
        fixture.model.searchPeople(peer)
        fixture.model.addSelected()
        val action = fixture.controller.changes.removeFirst()
        fixture.controller.scope = GroupPeopleScope.Memberless
        fixture.controller.teamChanged()
        fixture.posted()
        assertFalse((action.action as GroupAction.People).dispatch.active)
        assertEquals("", fixture.model.ui.query)
        assertEquals(listOf(me), fixture.model.ui.candidates.map { it.id })
        assertTrue(fixture.model.ui.selected.isEmpty())
        action.answer(GroupResult(SidecarAnswer.Done(""), added = listOf(peer)))
        fixture.posted()
        assertNull(fixture.model.ui.result)
        assertFalse(fixture.model.ui.busy)
    }

    @Test
    fun unavailableAuthorityAndAmbiguousSelfCannotReleaseASelection() {
        val fixture = Fixture(GroupPlace.AddPeople(address), initialScope = GroupPeopleScope.Unavailable)
        assertTrue(fixture.model.ui.candidates.isEmpty())
        fixture.model.togglePerson(peer)
        fixture.model.addSelected()
        assertFalse(fixture.model.ui.canAdd)
        assertTrue(fixture.controller.changes.isEmpty())
        for (people in listOf(snapshot().people.map { it.copy(me = false) }, snapshot().people.map { it.copy(me = true) })) {
            fixture.controller.bookChanged()
            fixture.posted()
            fixture.answerBook(snapshot().copy(people = people))
            assertTrue(fixture.model.ui.candidates.isEmpty())
            assertFalse(fixture.model.ui.canAdd)
        }
    }

    @Test
    fun sameSidecarReauthenticationReopensThePickerWithoutOldPeopleOrWrites() {
        val fixture = Fixture(GroupPlace.AddPeople(address))
        val old = fixture.controller
        fixture.model.togglePerson(peer)
        fixture.model.addSelected()
        val queued = old.changes.single()
        old.teamSignInCurrent = false
        fixture.model.teamSignInChanged()
        assertFalse((queued.action as GroupAction.People).dispatch.active)
        assertTrue(fixture.model.ui.candidates.isEmpty())
        assertTrue(fixture.model.ui.selected.isEmpty())
        queued.answer(GroupResult(SidecarAnswer.Done(""), added = listOf(peer)))
        fixture.posted()
        assertNull(fixture.model.ui.result)
        assertTrue(old !== fixture.controller)

        fixture.controller.teamSignInCurrent = false
        fixture.model.teamSignInChanged()
        fixture.answerBook(snapshot())
        assertEquals(listOf(peer, third), fixture.model.ui.candidates.map { it.id })
        assertTrue(fixture.model.ui.selected.isEmpty())
    }

    @Test
    fun workerRequiresTheReviewedActorCurrentScopeAndEligibleBookMembers() {
        val current = snapshot()
        val peerAdd = GroupAction.Add(group.target(), listOf(peer), me)
        assertTrue(current.allowsGroupPeople(peerAdd, GroupPeopleScope.MemberTeam))
        assertFalse(current.allowsGroupPeople(peerAdd, GroupPeopleScope.Memberless))
        assertFalse(current.allowsGroupPeople(peerAdd, GroupPeopleScope.Unavailable))
        assertFalse(current.allowsGroupPeople(peerAdd.copy(actorId = third), GroupPeopleScope.MemberTeam))
        assertFalse(current.allowsGroupPeople(peerAdd.copy(memberIds = listOf(me)), GroupPeopleScope.MemberTeam))
        assertFalse(current.allowsGroupPeople(peerAdd.copy(memberIds = listOf("absent")), GroupPeopleScope.MemberTeam))
        val create = GroupAction.Create("trip", "", false, listOf(me), me)
        assertTrue(current.allowsGroupPeople(create, GroupPeopleScope.Memberless))
        assertFalse(current.allowsGroupPeople(create.copy(memberIds = listOf(peer)), GroupPeopleScope.Memberless))
    }

    private class Fixture(
        place: GroupPlace,
        initial: BurnerBook = snapshot(),
        initialScope: GroupPeopleScope = GroupPeopleScope.MemberTeam,
    ) {
        private val posts = ArrayDeque<() -> Unit>()
        val timers = ArrayDeque<Later>()
        lateinit var controller: Fake
            private set
        val model = BurnerGroupScreenModel<String>(
            openController = { owner, book, inbox, team -> Fake(owner, book, inbox, team, initialScope).also { controller = it } },
            post = { posts.addLast(it) },
            schedule = { _, block ->
                val timer = Later(block)
                timers.addLast(timer)
                BurnerTimer { timer.cancelled = true }
            },
            nowMillis = { 1000 },
        )

        init {
            model.setHost(SidecarHostState.Online)
            model.setSidecar("owner")
            model.show(place)
            answerBook(initial)
        }

        fun answerBook(book: BurnerBook) {
            controller.books.removeFirst()(BurnerRead.Ok(book))
            posted()
        }

        fun answerDirectory(directory: GroupDirectory) = answerDirectory(BurnerRead.Ok(directory))

        fun answerDirectory(directory: BurnerRead<GroupDirectory>) {
            controller.directories.removeFirst()(directory)
            posted()
        }

        fun removePeer() {
            model.askRemove(peer, group.repoId)
            model.remove()
        }

        fun posted() {
            while (posts.isNotEmpty()) posts.removeFirst()()
        }
    }

    private class Later(private val block: () -> Unit) {
        var cancelled = false
        fun run() { if (!cancelled) block() }
    }

    private class Check(val localPart: String, val answer: (BurnerRead<BurnerAddressCheck>) -> Unit)
    private class Change(val action: GroupAction, val answer: (GroupResult) -> Unit)
    private class Preview(val target: GroupTarget, val answer: (BurnerRead<GroupPreview>) -> Unit)

    private class Fake(
        override val owner: String,
        val bookChanged: () -> Unit,
        val inboxChanged: () -> Unit,
        val teamChanged: () -> Unit,
        var scope: GroupPeopleScope,
    ) : BurnerGroupController {
        val books = ArrayDeque<(BurnerRead<BurnerBook>) -> Unit>()
        val checks = ArrayDeque<Check>()
        val changes = ArrayDeque<Change>()
        val directories = ArrayDeque<(BurnerRead<GroupDirectory>) -> Unit>()
        val previews = ArrayDeque<Preview>()

        override fun book(answer: (BurnerRead<BurnerBook>) -> Unit) = books.addLast(answer)

        override fun check(localPart: String, answer: (BurnerRead<BurnerAddressCheck>) -> Unit) =
            checks.addLast(Check(localPart, answer))

        override fun change(action: GroupAction, answer: (GroupResult) -> Unit) = changes.addLast(Change(action, answer))

        override var teamSignInCurrent = true

        override fun peopleScope(expectedMemberId: String, answer: (GroupPeopleScope) -> Unit) =
            answer(if (expectedMemberId.isNotEmpty() && teamSignInCurrent) scope else GroupPeopleScope.Unavailable)

        override fun directory(
            expectedMemberId: String,
            memberIds: Set<String>,
            answer: (BurnerRead<GroupDirectory>) -> Unit,
        ) = directories.addLast(answer)

        override fun preview(target: GroupTarget, answer: (BurnerRead<GroupPreview>) -> Unit) = previews.addLast(Preview(target, answer))

        override fun close() = Unit
    }

    private companion object {
        const val address = "cabin@net.test"
        const val me = "me"
        const val peer = "peer"
        const val third = "third"
        val peerRow = BurnerMember(peer, false, listOf("peer@net.test"))
        val group = BurnerGroup(address, "cabin", true, true, listOf(BurnerMember(me, true, emptyList())), "repo")

        fun snapshot(groups: List<BurnerGroup> = listOf(group)) = BurnerBook(
            BurnerCoverage.INDEXER, "", emptyList(), groups, emptyList(),
            listOf(
                BurnerPerson(me, "owner", true, listOf("me@net.test")),
                BurnerPerson(peer, "member", false, peerRow.addresses),
                BurnerPerson(third, "member", false, listOf("third@net.test")),
            ),
            emptyMap(),
        )
    }
}

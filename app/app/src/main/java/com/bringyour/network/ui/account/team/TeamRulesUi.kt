package com.bringyour.network.ui.account.team

import androidx.compose.runtime.Immutable
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.KitNewest
import com.bringyour.network.ui.kit.KitWindow
import com.bringyour.network.ui.kit.PageRead
import com.bringyour.network.ui.kit.rows
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.network.ui.kit.toWindow
import com.bringyour.network.ui.settings.devices.InboxKeysLoss
import com.bringyour.network.ui.settings.devices.toUi
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarTeamAccessChange
import com.bringyour.sdk.SidecarTeamAccessCheck
import com.bringyour.sdk.SidecarTeamAccessChoice
import com.bringyour.sdk.SidecarTeamAccessChoiceList
import com.bringyour.sdk.SidecarTeamAccessSubject
import com.bringyour.sdk.SidecarTeamRulesSnapshot
import com.bringyour.sdk.SidecarTeamRulesViewController

/**
 * The Team's access rules (TM7, sidecar_team_rules_view_controller.go): the
 * rules, the admins' changes that wait for another admin, the check, and the
 * switch for people's own Bot sessions with its change.
 */
@Immutable
internal data class TeamRulesUi(
    val read: PageRead,
    // somebody wrote the policy, else the rules are the ones every Team has
    val hasPolicy: Boolean,
    // Sdk.SidecarTeamOwnSessions*, "" where the core doesn't say, and why the person can't turn it
    val ownSessions: String,
    val ownSessionsReasonId: String,
    // the same of a computer's own unlock for approving (Sdk.SidecarTeamUnlock*), and how many rules say otherwise
    val computerUnlock: String = "",
    val computerUnlockReasonId: String = "",
    val computerUnlockRuleCount: Long = 0,
    val change: TeamRulesChangeUi?,
    val check: TeamCheckUi,
    val query: String,
    val showSearch: Boolean,
    // the role, group or tag whose rules alone are listed
    val of: TeamAccessChoice?,
    val rules: KitWindow<TeamRuleRow>,
    val waiting: List<TeamWaitingChange>,
    val sign: TeamSignUi? = null,
    // why the person can't change the rules, "" where they can. Being offline is no reason
    val editReasonId: String = Sdk.SidecarViewNotBuilt,
    val draft: TeamDraftUi = TeamDraftUi(),
    val editor: TeamRuleEditorUi? = null,
    // who saved the policy in force and when; null for not known
    val savedBy: TeamSubject? = null,
    val savedAtMillis: Long = 0,
    // the policy's own keys of what no page shows, and how many tests it has
    val keptKeys: List<String> = emptyList(),
    val testCount: Long = 0,
    // of how many admins a change like these takes how many
    val neededCount: Long,
    val adminCount: Long,
    // rules that this device took as it found them, null where nobody has to look at any
    val taken: TeamRulesTaken? = null,
)

/** The rules as a device that was offline for long took them (SidecarTeamRulesTaken). */
@Immutable
internal data class TeamRulesTaken(
    val key: String,
    val moreCount: Long = 0,
    // up to when every change was checked, 0 where that isn't known
    val beforeMillis: Long = 0,
    val takenMillis: Long = 0,
    val signedBy: TeamSubject? = null,
    // false: whether they allow more can't be told
    val compared: Boolean = false,
    val gains: List<TeamEffect> = emptyList(),
    val moreGainCount: Long = 0,
    // Sdk.SidecarTeamRulesTaken*, "" before anything
    val stepId: String = "",
)

/** A change of the rules that the person is asked about, or what became of it. */
@Immutable
internal data class TeamRulesChangeUi(
    val id: Long,
    // Sdk.SidecarTeamRulesOwnSessions* or SidecarTeamRulesUnlock*, or one of a draft ([isReview])
    val changeId: String,
    // Sdk.SidecarTeamRulesStep*
    val stateId: String,
    // the rules that the save adds and takes out, as the policy writes them
    val added: List<String> = emptyList(),
    val removed: List<String> = emptyList(),
    // what others changed: the save puts the first in force, which isn't yet, and drops the second
    val pending: List<TeamLeftOut> = emptyList(),
    val leftOut: List<TeamLeftOut> = emptyList(),
    val errorId: String = "",
    // why the person's check didn't pass
    val presenceId: String = "",
    // of the person's own draft: what it does to each rule, and to whom
    val items: List<TeamChangeItem> = emptyList(),
    val gains: List<TeamEffect> = emptyList(),
    val loses: List<TeamEffect> = emptyList(),
    // how many more there are than the two hold
    val moreEffectCount: Long = 0,
    val warnings: List<TeamWarning> = emptyList(),
    // one of them takes a yes of its own
    val needsUnderstood: Boolean = false,
    val understood: Boolean = false,
    val canConfirm: Boolean = false,
    // whom the policy names for the first time
    val people: List<TeamNamedPerson> = emptyList(),
    val repoCount: Long = 0,
    // the first of those whose readers it moves
    val repos: List<TeamRulesRepo> = emptyList(),
    // enclaves that an SSH rule names and lets nobody into
    val closedEnclaves: List<TeamRulePart> = emptyList(),
    // why it can't be saved as it is
    val problems: List<TeamRuleProblem> = emptyList(),
    val failed: List<TeamFailedCheck> = emptyList(),
    val departed: List<String> = emptyList(),
    // what it does to the addresses of the devices, null where it changes no role
    val addresses: TeamAddressMoves? = null,
) {
    /** It is shown as a page: a person's own draft, or the first policy of a Team. */
    val isReview: Boolean get() = changeId in REVIEWS
    val asks: Boolean get() = stateId == Sdk.SidecarTeamRulesStepConfirm || saving
    val saving: Boolean get() = stateId == Sdk.SidecarTeamRulesStepSaving
    val working: Boolean get() = stateId == Sdk.SidecarTeamRulesStepReading
}

internal const val CHANGE_EDITS = "rules_edit"
internal const val CHANGE_PEOPLE = "group_people"
internal const val CHANGE_START = "rules_start"
internal val REVIEWS = setOf(CHANGE_EDITS, CHANGE_PEOPLE, CHANGE_START)

internal const val STEP_BLOCKED = "blocked"
internal const val STEP_SAME = "same"

/** Which devices take another address as a role changes, or which are to be updated before any does. */
@Immutable
internal data class TeamAddressMoves(
    // an Sdk.SidecarTeamAddresses*
    val stateId: String,
    val updates: List<TeamSubject> = emptyList(),
    val moreUpdates: Boolean = false,
    // the first of them, and how many there are
    val moves: List<TeamAddressMove> = emptyList(),
    val moveCount: Long = moves.size.toLong(),
)

/** A device whose [address] lies outside of [range], which is its role's: a built-in one by its id, an own one by its name, neither for one without a role. */
@Immutable
internal data class TeamAddressMove(
    val device: TeamSubject,
    val address: String,
    val range: String,
    val roleId: String = "",
    val roleName: String = "",
    // it stays where it is for now
    val waits: Boolean = false,
)

/** One rule or one of a group's people that a draft adds, changes, moves or takes out. */
@Immutable
internal data class TeamChangeItem(
    val markId: String,
    // as the policy writes it, "" where there is none
    val before: String = "",
    val after: String = "",
    // a group's name, a tag's, or an own role's
    val group: String = "",
    val email: String = "",
    // the sign-in provider's group that the role follows, "" for none
    val followsGroup: String = "",
)

/** People and devices that gain or lose the same: the first of them, and how many there are. */
@Immutable
internal data class TeamEffect(
    val kindId: String,
    val who: List<TeamSubject>,
    val whoCount: Long = who.size.toLong(),
    val to: List<TeamSubject> = emptyList(),
    val toCount: Long = to.size.toLong(),
    // what it is about where that is no device
    val what: TeamRulePart? = null,
    val ways: List<String> = emptyList(),
    val ports: List<String> = emptyList(),
)

/** What to think of twice before the save. */
@Immutable
internal data class TeamWarning(
    val id: String,
    val subjects: List<TeamSubject> = emptyList(),
    val subjectCount: Long = subjects.size.toLong(),
    val parts: List<TeamRulePart> = emptyList(),
)

/** A test of the policy that it would fail, or that this device can't run. */
@Immutable
internal data class TeamFailedCheck(
    val key: String,
    val asker: TeamRulePart? = null,
    val check: String = "",
    val wantsAllowed: Boolean = true,
    val unknown: Boolean = false,
)

@Immutable
internal data class TeamNamedPerson(val email: String, val roleId: String = "", val deviceCount: Long = 0)

/** Settings that the save puts in force with its own, or leaves out, and who changed them. */
@Immutable
internal data class TeamLeftOut(val recordId: String, val signer: TeamSubject)

/** A person or a device that a change names. */
@Immutable
internal data class TeamSubject(
    // "" for a device alone
    val memberId: String = "",
    val email: String = "",
    val me: Boolean = false,
    // "" for a person alone
    val deviceId: String = "",
    val deviceName: String = "",
    // signed with a recovery key, which is no device's
    val recovery: Boolean = false,
)

/** An admins' change that waits for more signatures. */
@Immutable
internal data class TeamWaitingChange(
    val key: String,
    // Sdk.SidecarTeamChange*
    val changeId: String,
    // null for a change of the admins' roles
    val subject: TeamSubject? = null,
    // a new person's role, and a new device's tags
    val roleId: String = "",
    val tags: List<String> = emptyList(),
    val compromised: Boolean = false,
    // of a recovery code: the person has one that counts, which this one ends
    val replaces: Boolean = false,
    val roles: List<TeamRoleMove> = emptyList(),
    // how many admins sign a change of theirs, before and after; 0 where that stays
    val neededBefore: Long = 0,
    val neededAfter: Long = 0,
    val signers: List<TeamSubject> = emptyList(),
    val signedCount: Long = 0,
    val neededCount: Long = 0,
    // no Owner has signed yet, with this person's own signature counted, and one has to
    val needsOwner: Boolean = false,
    val endsMillis: Long = 0,
    // it waits its full time however many sign
    val recoveryWait: Boolean = false,
    // that recovery is an Owner's, which no admin can stop
    val recoveryOwner: Boolean = false,
    // of a role's rights: which role, "" where the rules have no such one, and who gets and who loses what
    val roleName: String = "",
    val rightsBefore: List<String> = emptyList(),
    val rightsAfter: List<String> = emptyList(),
    val rights: List<TeamRightsMove> = emptyList(),
    // of a role that follows a group at the provider from then on, or stops following one: the role is roleName or roleId
    val follows: Boolean = false,
    val followGroup: String = "",
    // of an enclave: until when it is let in, and its key's hash in hex
    val enclaveEndsMillis: Long = 0,
    val enclaveKeySha256: String = "",
    // what may be lost for everyone with a removal or a change of a role, as this device sees it
    val losses: List<InboxKeysLoss> = emptyList(),
    // why the person can't sign it here
    val reasonId: String = "",
) {
    /** Whether this app has words for all that a signature would do: no words, no button. Everything else that keeps it unsigned is the [reasonId]'s. */
    val sayable: Boolean
        get() = changeId in CHANGES && (rightsBefore + rightsAfter + rights.flatMap { it.gains + it.loses }).all { teamRight(it) != null }
}

/** The rights that a role of the Team's own gives (plan/TEAM-ROLE-PAGES.md, section 3). */
internal const val CHANGE_ROLE_RIGHTS = "role_rights"

// those that the page has words for
private val CHANGES = setOf(
    Sdk.SidecarTeamChangeRoles, CHANGE_ROLE_RIGHTS, Sdk.SidecarTeamChangeMemberAdmit, Sdk.SidecarTeamChangeMemberRemove, Sdk.SidecarTeamChangeDeviceAdmit,
    Sdk.SidecarTeamChangeDeviceRevoke, Sdk.SidecarTeamChangeSuspend, Sdk.SidecarTeamChangeUnsuspend, Sdk.SidecarTeamChangeRecoveryCode,
    Sdk.SidecarTeamChangeEnclaveAdmit, Sdk.SidecarTeamChangeRoleFollow,
)

/** This person's signature of the waiting change whose page is open. */
@Immutable
internal data class TeamSignUi(
    val id: Long,
    // the change's
    val key: String,
    // Sdk.SidecarTeamStep*
    val stateId: String,
    // it takes effect with this signature
    val completes: Boolean = false,
    // how many signatures it still takes after this one
    val missingAfter: Long = 0,
    // Sdk.SidecarTeamSignature*
    val signatureId: String = "",
    val errorId: String = "",
    val presenceId: String = "",
    // of a role that is to follow a group: who loses it as soon as it does, as the page that asks for it says
    val losing: List<TeamGroupRolePerson> = emptyList(),
    val bySignIn: Boolean = false,
) {
    val sending: Boolean get() = stateId == Sdk.SidecarTeamStepSending

    // the provider's groups are being read: nobody can sign before the page names who loses the role
    val checking: Boolean get() = stateId == Sdk.SidecarTeamStepChecking
}

/** One person's role before and after. */
@Immutable
internal data class TeamRoleMove(
    val person: TeamSubject,
    val beforeRoleId: String,
    val afterRoleId: String,
    // who that is, beside an address that could be somebody else's: their devices' names, and ADDRESS_UNCONFIRMED
    val devices: List<String> = emptyList(),
    val addressId: String = "",
)

/** A role, a group, a tag or a device to choose. */
@Immutable
internal data class TeamAccessChoice(
    val key: String,
    // Sdk.SidecarTeamAccessBuiltIn, …Group, …Tag or …Device
    val kindId: String,
    val roleId: String = "",
    val name: String = "",
    val email: String = "",
    val address: String = "",
) {
    val isDevice: Boolean get() = kindId == Sdk.SidecarTeamAccessDevice
}

/** The check: whether [asker] reaches a port of [host], and what it answered. */
@Immutable
internal data class TeamCheckUi(
    val asker: TeamAccessChoice? = null,
    val host: TeamAccessChoice? = null,
    // Sdk.SidecarTeamAccessTcp or …Udp
    val protocolId: String,
    // 0 until chosen
    val port: Long = 0,
    val canCheck: Boolean = false,
    // Sdk.SidecarTeamAccessCheck*
    val stateId: String = "",
    val answer: TeamCheckAnswer? = null,
    // the first ones that have what was searched in them
    val askers: List<TeamAccessChoice> = emptyList(),
    val moreAskers: Boolean = false,
    val hosts: List<TeamAccessChoice> = emptyList(),
    val moreHosts: Boolean = false,
)

@Immutable
internal data class TeamCheckAnswer(
    // Sdk.SidecarTeamAccessAllowed, …Denied, or …Unknown, which is never said to be a no
    val id: String,
    // Sdk.SidecarTeamAccessReason*
    val reasonId: String,
    // which of the two devices it is about
    val ofHost: Boolean = false,
    // somebody approved it, and no rule
    val granted: Boolean = false,
    val rule: TeamRuleRow? = null,
    // when the policy that it stands on was signed
    val asOfMillis: Long = 0,
)

internal fun teamRulesController(controller: SidecarTeamRulesViewController) =
    object : KitController<SidecarTeamRulesSnapshot, TeamRulesUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTeamRulesSnapshot? = controller.getSnapshotSince(version)
        override fun version(snapshot: SidecarTeamRulesSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTeamRulesSnapshot, previous: TeamRulesUi?): TeamRulesUi {
            val rules = snapshot.list.rows(previous?.rules?.rows, snapshot.rows::get, ::teamRuleRow)
            return TeamRulesUi(
                read = snapshot.read.toPage(),
                hasPolicy = snapshot.hasPolicy,
                ownSessions = snapshot.ownSessions?.stateId.orEmpty(),
                ownSessionsReasonId = snapshot.ownSessions?.editReasonId.orEmpty(),
                computerUnlock = snapshot.computerUnlock?.stateId.orEmpty(),
                computerUnlockReasonId = snapshot.computerUnlock?.editReasonId.orEmpty(),
                computerUnlockRuleCount = snapshot.computerUnlock?.ruleCount ?: 0,
                change = snapshot.change?.let(::teamRulesChange),
                check = teamCheck(snapshot.check),
                query = snapshot.query,
                showSearch = snapshot.list.hasSearch(snapshot.query),
                of = snapshot.role?.let(::teamAccessChoice),
                rules = snapshot.list.toWindow(rules, KitNewest.First, snapshot.version),
                waiting = sdkValues(snapshot.waiting.len(), snapshot.waiting::get, ::teamWaitingChange),
                sign = snapshot.sign?.let {
                    TeamSignUi(
                        it.id, it.key, it.stateId, it.completes, it.missingAfter, it.signatureId, it.errorId, it.presenceId,
                        losing = it.losing?.let(::teamGroupRolePeople).orEmpty(),
                        bySignIn = it.bySignIn,
                    )
                },
                editReasonId = snapshot.editReasonId,
                draft = teamDraft(snapshot.draft),
                editor = snapshot.editor?.let(::teamRuleEditor),
                savedBy = snapshot.savedBy?.let(::teamSubject),
                savedAtMillis = snapshot.asOfMillis,
                keptKeys = snapshot.keptKeys.texts(),
                testCount = snapshot.testCount,
                neededCount = snapshot.neededCount,
                adminCount = snapshot.adminCount,
                taken = snapshot.taken?.let {
                    TeamRulesTaken(
                        it.key, it.moreCount, it.beforeMillis, it.takenMillis, it.signedBy?.let(::teamSubject), it.compared,
                        teamEffects(it.gains), it.moreGainCount, it.stepId,
                    )
                },
            )
        }
    }

private fun teamCheck(check: SidecarTeamAccessCheck) = TeamCheckUi(
    asker = check.asker?.let(::teamAccessChoice),
    host = check.host?.let(::teamAccessChoice),
    protocolId = check.protocolId,
    port = check.port,
    canCheck = check.canCheck,
    stateId = check.stateId,
    answer = if (check.stateId != Sdk.SidecarTeamAccessCheckDone) null else TeamCheckAnswer(
        id = check.answerId,
        reasonId = check.reasonId,
        ofHost = check.ofHost,
        granted = check.granted,
        rule = check.rule?.let(::teamRuleRow),
        asOfMillis = check.asOfMillis,
    ),
    askers = teamAccessChoices(check.askers),
    moreAskers = check.moreAskers,
    hosts = teamAccessChoices(check.hosts),
    moreHosts = check.moreHosts,
)

internal fun teamAccessChoices(choices: SidecarTeamAccessChoiceList) = sdkValues(choices.len(), choices::get, ::teamAccessChoice)

internal fun teamAccessChoice(choice: SidecarTeamAccessChoice) = TeamAccessChoice(
    key = choice.key,
    kindId = choice.kindId,
    roleId = choice.roleId,
    name = choice.name,
    email = choice.email,
    address = choice.address,
)

private fun teamWaitingChange(change: SidecarTeamAccessChange) = TeamWaitingChange(
    key = change.key,
    changeId = change.changeId,
    subject = change.subject?.let(::teamSubject),
    roleId = change.roleId,
    tags = change.tags.texts(),
    compromised = change.compromised,
    replaces = change.replaces,
    roles = sdkValues(change.roles.len(), change.roles::get) {
        TeamRoleMove(teamSubject(it.person), it.beforeRoleId, it.afterRoleId, teamDevices(it.devices), it.addressId)
    },
    neededBefore = change.neededBefore,
    neededAfter = change.neededAfter,
    signers = sdkValues(change.signers.len(), change.signers::get, ::teamSubject),
    signedCount = change.signedCount,
    neededCount = change.neededCount,
    endsMillis = change.endsMillis,
    recoveryWait = change.recoveryWait,
    recoveryOwner = change.recoveryOwner,
    roleName = change.roleName,
    needsOwner = change.needsOwner,
    rightsBefore = change.rightsBefore.texts(),
    rightsAfter = change.rightsAfter.texts(),
    rights = sdkValues(change.people.len(), change.people::get, ::teamRightsMove),
    follows = change.follows,
    followGroup = change.followGroup,
    enclaveEndsMillis = change.enclaveEndsMillis,
    enclaveKeySha256 = change.enclaveKeySha256,
    losses = change.inboxKeys.toUi(),
    reasonId = change.reasonId,
)

internal fun teamSubject(subject: SidecarTeamAccessSubject?) = if (subject == null) TeamSubject() else TeamSubject(
    memberId = subject.memberId,
    email = subject.email,
    me = subject.me,
    deviceId = subject.deviceId,
    deviceName = subject.deviceName,
    recovery = subject.recovery,
)

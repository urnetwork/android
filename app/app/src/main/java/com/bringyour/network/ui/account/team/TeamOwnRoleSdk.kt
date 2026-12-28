package com.bringyour.network.ui.account.team

import com.bringyour.network.ui.bot.programs.values
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.sdkValues
import com.bringyour.network.ui.kit.toPage
import com.bringyour.sdk.SidecarTeamRightsPerson
import com.bringyour.sdk.SidecarTeamRoleEditSnapshot
import com.bringyour.sdk.SidecarTeamRoleEditViewController

/** One of the Team's own roles, open to be changed (the sdk's sidecar_team_role_edit_view_controller.go). */
internal fun teamRoleEditController(controller: SidecarTeamRoleEditViewController) =
    object : KitController<SidecarTeamRoleEditSnapshot, TeamOwnRoleUi> {
        override val viewController = controller
        override fun listen(changed: () -> Unit) = controller.addListener { changed() }
        override fun snapshotSince(version: Long): SidecarTeamRoleEditSnapshot? = controller.snapshot?.takeIf { it.version != version }
        override fun version(snapshot: SidecarTeamRoleEditSnapshot) = snapshot.version
        override fun close() = controller.close()

        override fun read(snapshot: SidecarTeamRoleEditSnapshot, previous: TeamOwnRoleUi?): TeamOwnRoleUi {
            val role = snapshot.role
            return TeamOwnRoleUi(
                read = snapshot.read.toPage(),
                key = role?.key.orEmpty(),
                name = role?.name.orEmpty(),
                forPeople = role?.forPeople == true,
                forDevices = role?.forDevices == true,
                rangeSize = role?.rangeSize ?: 0,
                rangeSizes = role?.rangeSizes?.values().orEmpty(),
                isNew = role?.newMark == true,
                nameErrorId = role?.nameErrorId.orEmpty(),
                errorId = snapshot.errorId,
                editReasonId = snapshot.editReasonId,
                draft = teamDraft(snapshot.draft),
                change = snapshot.change?.let(::teamRulesChange),
                rights = sdkValues(snapshot.rights.len(), snapshot.rights::get) { TeamRightUi(it.rightId, it.on, it.chosen, it.reasonId) },
                holders = sdkValues(snapshot.rightHolders.len(), snapshot.rightHolders::get) {
                    TeamRightHolder(
                        memberId = it.memberId,
                        email = it.email,
                        me = it.me,
                        on = it.on,
                        chosen = it.chosen,
                        accessOnly = it.hasAccessOnly,
                        inRole = it.inRole,
                        addressId = it.addressId,
                        reasonId = it.reasonId,
                    )
                },
                rightsChange = snapshot.rightsChange?.let {
                    TeamRightsChangeUi(
                        id = it.id,
                        stateId = it.stateId,
                        before = it.rightsBefore.texts(),
                        after = it.rightsAfter.texts(),
                        people = sdkValues(it.people.len(), it.people::get, ::teamRightsMove),
                        signaturesNeeded = it.signaturesNeeded,
                        needsOwner = it.needsOwner,
                        replacesWaiting = it.replacesWaiting,
                        followsGroup = it.followsGroup,
                        endsMillis = it.endsMillis,
                        signatureId = it.signatureId,
                        errorId = it.errorId,
                        presenceId = it.presenceId,
                    )
                },
                turnOn = snapshot.turnOn?.let {
                    TeamTurnOnUi(
                        id = it.id,
                        stateId = it.stateId,
                        devices = sdkValues(it.devices.len(), it.devices::get, ::teamSubject),
                        deviceCount = it.deviceCount,
                        moreDevices = it.moreDevices,
                        errorId = it.errorId,
                        presenceId = it.presenceId,
                    )
                },
                rightsDiffer = snapshot.rightsMoved,
            )
        }
    }

internal fun teamRightsMove(person: SidecarTeamRightsPerson) = TeamRightsMove(
    memberId = person.memberId,
    email = person.email,
    me = person.me,
    roleId = person.roleId,
    devices = teamDevices(person.devices),
    addressId = person.addressId,
    gains = person.gains.texts(),
    loses = person.loses.texts(),
)

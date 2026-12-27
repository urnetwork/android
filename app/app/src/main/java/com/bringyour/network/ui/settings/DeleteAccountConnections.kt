package com.bringyour.network.ui.settings

import com.bringyour.network.sidecar.SidecarJson
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

/*
 * The sign-ins at other companies that go with the account (DESIGN.md 7.5's
 * "Delete my account", DESIGN-COMPUTE.md 25.7's Leave). Their credentials are
 * on the person's own devices alone, so no server can end one and nothing can
 * once the account is gone. The delete-account dialog lists them, and the app
 * ends them by the person's own Leave (the sdk's Connections().leavePlan and
 * leave) before it asks for the deletion. One that its company did not end is
 * named and the deletion waits until the person tries again or goes on
 * without it.
 */

/** One sign-in the deletion ends. */
internal data class DeletionSignIn(
    val repoId: String,
    // the connection's label, or the company of a plan's login
    val name: String,
    val account: String,
    // where the person removes URnetwork themselves: the company ends no single sign-in
    val page: String?,
)

/** What the dialog shows of them. */
internal sealed interface DeleteAccountConnections {
    /** There is none, or this device runs no sidecar that could hold one. */
    data object None : DeleteAccountConnections

    /** They are being read, and the delete button waits. */
    data object Checking : DeleteAccountConnections

    /** They could not be read, so the dialog cannot say what would be left standing. */
    data object CheckFailed : DeleteAccountConnections

    /** Deleting the account ends these first. */
    data class Listed(val signIns: List<DeletionSignIn>) : DeleteAccountConnections

    /** The person asked and these still stand. */
    data class NotEnded(val signIns: List<DeletionSignIn>) : DeleteAccountConnections
}

@Serializable
private data class DeletionLeavePlan(
    val plans: List<DeletionPlanLogin> = emptyList(),
    val connections: List<DeletionConnection>,
)

@Serializable
private data class DeletionPlanLogin(
    @SerialName("plan_id") val planId: String,
    @SerialName("repo_id") val repoId: String,
    val account: String = "",
)

@Serializable
private data class DeletionConnection(
    @SerialName("repo_id") val repoId: String,
    val label: String,
    val account: String = "",
    val pages: List<DeletionPage> = emptyList(),
)

@Serializable
private data class DeletionPage(val url: String)

/** What a plan's company calls it, the sdk's id for one this app doesn't know. */
private fun deletionPlanName(planId: String): String = when (planId) {
    "chatgpt" -> "ChatGPT"
    "grok" -> "Grok"
    else -> planId
}

/** The sign-ins of the sdk's leave plan, or null for text that is not one. */
internal fun decodeDeletionSignIns(planJson: String): List<DeletionSignIn>? {
    val plan = try {
        SidecarJson.decodeFromString(DeletionLeavePlan.serializer(), planJson)
    } catch (_: SerializationException) {
        return null
    } catch (_: IllegalArgumentException) {
        return null
    }
    return plan.connections.map { connection ->
        // a page of a policy the app opens: https alone
        val page = connection.pages.firstOrNull { it.url.startsWith("https://") }?.url
        DeletionSignIn(connection.repoId, connection.label, connection.account, page)
    } + plan.plans.map { DeletionSignIn(it.repoId, deletionPlanName(it.planId), it.account, null) }
}

/**
 * Reads the sign-ins and ends them for one opening of the dialog. Its calls
 * are made one at a time, and each [publish] is what the dialog shows then.
 *
 * @param readPlan the sdk's leave plan, null on a device that runs no sidecar;
 *   it throws where the plan cannot be read
 * @param leave the sdk's leave of a plan that was shown; it throws where
 *   nothing was done
 */
internal class AccountDeletionConnections(
    private val readPlan: suspend () -> String?,
    private val leave: suspend (planJson: String, anyway: Boolean) -> String,
    private val publish: (DeleteAccountConnections) -> Unit,
) {
    // the plan the dialog shows, and what it shows of it
    private var planJson: String? = null
    private var shown: DeleteAccountConnections = DeleteAccountConnections.Checking

    suspend fun check() {
        show(DeleteAccountConnections.Checking)
        show(standing()?.let { if (it.isEmpty()) DeleteAccountConnections.None else DeleteAccountConnections.Listed(it) }
            ?: DeleteAccountConnections.CheckFailed)
    }

    /**
     * Ends the sign-ins the dialog shows. Answers whether the account may be
     * deleted now: none stands, or the person goes on [anyway].
     */
    suspend fun end(anyway: Boolean): Boolean {
        val listed = when (val shown = shown) {
            DeleteAccountConnections.None -> return true
            DeleteAccountConnections.Checking -> return false
            DeleteAccountConnections.CheckFailed -> {
                if (anyway) return true
                // what is read now was never shown, so it is shown before it is ended
                check()
                return this.shown == DeleteAccountConnections.None
            }
            is DeleteAccountConnections.Listed -> shown.signIns
            is DeleteAccountConnections.NotEnded -> shown.signIns
        }
        val refused = try {
            leaveRefused(leave(planJson ?: return false, anyway))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            true
        }
        if (anyway) return true
        if (!refused) {
            show(DeleteAccountConnections.None)
            return true
        }
        val left = standing() ?: listed
        val shownIds = listed.map { it.repoId }.toSet()
        show(
            when {
                left.isEmpty() -> DeleteAccountConnections.None
                // one made since refuses the whole act: the person reads the list again
                left.any { it.repoId !in shownIds } -> DeleteAccountConnections.Listed(left)
                else -> DeleteAccountConnections.NotEnded(left)
            },
        )
        return left.isEmpty()
    }

    /** What stands now, or null where it cannot be read. */
    private suspend fun standing(): List<DeletionSignIn>? = try {
        val read = readPlan()
        if (read == null) emptyList() else decodeDeletionSignIns(read)?.also { planJson = read }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun show(state: DeleteAccountConnections) {
        shown = state
        publish(state)
    }
}

/** Whether the sdk's answer names a sign-in that was not ended; text that is no answer counts as one. */
private fun leaveRefused(answerJson: String): Boolean = try {
    val answer = SidecarJson.decodeFromString(DeletionLeaveAnswer.serializer(), answerJson)
    answer.refusal != null || answer.connections == null
} catch (_: SerializationException) {
    true
} catch (_: IllegalArgumentException) {
    true
}

@Serializable
private data class DeletionLeaveAnswer(
    val refusal: DeletionRefusal? = null,
    val connections: List<DeletionConnection>? = null,
)

@Serializable
private data class DeletionRefusal(val code: String)

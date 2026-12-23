package com.bringyour.network.ui.bot.models

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bringyour.network.sidecar.SidecarHost
import com.bringyour.network.sidecar.SidecarSdkAccess
import com.bringyour.network.ui.kit.KitController
import com.bringyour.network.ui.kit.SidecarPage
import com.bringyour.network.ui.kit.sidecarPage
import com.bringyour.sdk.Sdk
import com.bringyour.sdk.SidecarModelPickerSnapshot
import com.bringyour.sdk.SidecarModelPickerViewController
import com.bringyour.sdk.SidecarModelPickerViewListener
import com.bringyour.sdk.Sub
import com.bringyour.sdk.ViewController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** What T4, T47 and T48 let a person do: each is the controller's own action. */
internal interface PickerActions {
    fun refresh()
    fun setTask(task: String)
    fun setShowAll(showAll: Boolean)
    fun setQuery(query: String)
    fun loadOlder()

    /** Shows the one line of a row's tag, or hides it. */
    fun toggleDetail(key: String)
    fun openCombination(key: String)
    fun closeCombination()
    fun pick(row: ModelRowUi)
    fun confirmPick(revision: String)
    fun cancelPick()
    fun setTeeOnly(teeOnly: Boolean)
    fun setAnySeller(key: String, anySeller: Boolean)
    fun setAlternate(key: String, on: Boolean)
    fun download(key: String)
    fun remove(key: String)
    fun clearError()
}

/**
 * What a picker is opened for: the person's own runs, or a program's entry
 * agent, or with [choice] one model for the caller, which nothing is saved for.
 */
internal data class PickerTarget(
    val task: String = "",
    val programId: String = "",
    val programVersion: String = "",
    val pick: String = "",
    val choice: Boolean = false,
) {
    val use: String
        get() = when {
            choice -> Sdk.SidecarModelUseChoice
            programId.isNotEmpty() -> Sdk.SidecarModelUseProgram
            else -> Sdk.SidecarModelUsePersonal
        }
}

/** Holds the picker's controller for the [open]ed target, of the member signed in on the open Sidecar. */
@HiltViewModel
internal class PickerViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val access: SidecarSdkAccess,
    private val sidecarHost: SidecarHost,
) : ViewModel(), PickerActions {
    val host = sidecarHost.state
    private val history = ModelTaskHistory(context)
    private var target: PickerTarget? = null

    // the type that shows, for the next controller: a phone closes the Sidecar in the background
    private var task = ""
    private var page: SidecarPage<*, SidecarModelPickerViewController, PickerUi>? = null

    /**
     * The page of [target], the one before it closed. A personal picker opens
     * on the last type that was chosen. One that is done is opened anew: it
     * would close again at once, with the model it was closed with.
     */
    fun open(target: PickerTarget): SidecarPage<*, SidecarModelPickerViewController, PickerUi> {
        page?.takeIf { this.target == target && it.snapshot?.isDone != true }?.let { return it }
        page?.close()
        this.target = target
        task = target.task.ifEmpty { if (target.use == Sdk.SidecarModelUsePersonal) history.read() else "" }
        return sidecarPage(
            viewModelScope,
            sidecarHost,
            access,
            open = { sidecar, api ->
                sidecar.openModelPickerViewController(api, target.use, task, target.programId, target.programVersion, target.pick)
            },
            adapt = ::PickerController,
            isLoading = { it.read.isLoading },
        ).also { page = it }
    }

    override fun onCleared() {
        page?.close()
    }

    override fun setTask(task: String) {
        this.task = task
        if (target?.use == Sdk.SidecarModelUsePersonal) history.save(task)
        act { setTask(task) }
    }

    override fun refresh() = act { refresh() }
    override fun setShowAll(showAll: Boolean) = act { setShowAll(showAll) }
    override fun setQuery(query: String) = act { setQuery(query) }
    override fun loadOlder() = act { loadOlder() }
    override fun toggleDetail(key: String) = act { toggleDetail(key) }
    override fun openCombination(key: String) = act { openCombination(key) }
    override fun closeCombination() = act { closeCombination() }
    override fun pick(row: ModelRowUi) = act { pick(row.key, row.revision) }
    override fun confirmPick(revision: String) = act { confirmPick(revision) }
    override fun cancelPick() = act { cancelPick() }
    override fun setTeeOnly(teeOnly: Boolean) = act { setTeeOnly(teeOnly) }
    override fun setAnySeller(key: String, anySeller: Boolean) = act { setAnySeller(key, anySeller) }
    override fun setAlternate(key: String, on: Boolean) = act { setAlternate(key, on) }
    override fun download(key: String) = act { download(key) }
    override fun remove(key: String) = act { remove(key) }
    override fun clearError() = act { clearError() }

    private fun act(action: SidecarModelPickerViewController.() -> Unit) {
        page?.controller?.action()
    }
}

private class PickerController(private val controller: SidecarModelPickerViewController) : KitController<SidecarModelPickerSnapshot, PickerUi> {
    override val viewController: ViewController get() = controller
    override fun listen(changed: () -> Unit): Sub? = controller.addListener(SidecarModelPickerViewListener { changed() })
    override fun snapshotSince(version: Long): SidecarModelPickerSnapshot? = controller.getSnapshotSince(version)
    override fun version(snapshot: SidecarModelPickerSnapshot): Long = snapshot.version
    override fun read(snapshot: SidecarModelPickerSnapshot, previous: PickerUi?): PickerUi = pickerUi(snapshot, previous)
    override fun close() = controller.close()
}

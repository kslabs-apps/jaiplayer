package com.ks.jaiplayer

import com.ks.utility.appupdate.ui.AppUpdates
import com.ks.utility.appupdate.ui.UpdateNews
import com.ks.utility.appupdate.ui.UpdateStep
import com.ks.utility.appupdate.ui.UpdatesState
import kotlinx.coroutines.flow.MutableStateFlow

/** The shared updater's state without its requests; [answer] is what a press of the button finds. */
class FakeUpdates(first: UpdatesState = UpdatesState("1.17.1"), private val answer: UpdateStep = UpdateStep.UpToDate) : AppUpdates {
    override val state = MutableStateFlow(first)
    var installs = 0
        private set

    override fun setAutomatic(on: Boolean) { state.value = state.value.copy(automatic = on) }
    override fun checkNow() { state.value = state.value.copy(step = answer) }
    override fun showPopup() { state.value = state.value.copy(popup = true) }
    override fun notNow() { state.value = state.value.copy(popup = false) }
    override fun install() { installs++ }
    override fun openInstallSettings() {}
    override fun openReleaseNotes() {}
    override fun dismissRolledBack() {}

    companion object {
        val news = UpdatesState("1.17.1", news = UpdateNews("1.18.0", listOf("Sound")), popup = true)
    }
}

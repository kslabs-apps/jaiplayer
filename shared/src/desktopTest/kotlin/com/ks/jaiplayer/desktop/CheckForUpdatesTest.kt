package com.ks.jaiplayer.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.ks.jaiplayer.FakeEngine
import com.ks.jaiplayer.FakeUpdates
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerApp
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.utility.appupdate.ui.UpdateStep
import com.ks.utility.appupdate.ui.UpdateTags
import com.ks.utility.playbackengine.player.MediaRef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private object UpdateTestHost : PlatformHost {
    override val formFactor = FormFactor.Desktop
    override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
    override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
    override fun pickSubtitle(onPicked: (String) -> Unit) {}
    override fun exists(media: MediaRef) = true
    override fun location(media: MediaRef) = ""
}

@OptIn(ExperimentalTestApi::class)
class CheckForUpdatesTest {
    // issue: JP-018
    // issue: JP-020
    @Test
    fun aDevBuildHasTheCheckForUpdatesActionAndSaysItLooksForNoProductionVersion() {
        val updates = FakeUpdates(answer = UpdateStep.DevBuild)
        val state = JaiPlayerState(FakeEngine(), UpdateTestHost, MemorySettingsStore(), listOf("en"), emptyList(), updates, scope = CoroutineScope(Dispatchers.Unconfined))
        state.showSettings = true
        runDesktopComposeUiTest(width = 720, height = 800) {
            setContent { JaiPlayerApp(state) }
            onNodeWithText("Check for updates").performScrollTo().assertIsDisplayed().performClick()
            waitForIdle()
            onNodeWithText("Checked just now", substring = true).performScrollTo().assertIsDisplayed()
        }
    }

    // issue: JP-022
    @Test
    fun theCheckButtonStaysEnabledWhileItChecksSoTheRemoteKeepsItsFocus() {
        val updates = FakeUpdates(answer = UpdateStep.DevBuild)
        val state = JaiPlayerState(FakeEngine(), UpdateTestHost, MemorySettingsStore(), listOf("en"), emptyList(), updates, scope = CoroutineScope(Dispatchers.Unconfined))
        state.showSettings = true
        runDesktopComposeUiTest(width = 720, height = 800) {
            setContent { JaiPlayerApp(state) }
            onNodeWithText("Check for updates").performScrollTo().performClick()
            onNodeWithText("Check for updates").assertIsEnabled()
        }
    }

    // issue: JP-023
    @Test
    fun theAnswerSitsBelowTheCheckButtonAtFullWidthOnAPhone() {
        val updates = FakeUpdates(answer = UpdateStep.DevBuild)
        val state = JaiPlayerState(FakeEngine(), UpdateTestHost, MemorySettingsStore(), listOf("en"), emptyList(), updates, scope = CoroutineScope(Dispatchers.Unconfined))
        state.showSettings = true
        runDesktopComposeUiTest(width = 360, height = 800) {
            setContent { JaiPlayerApp(state) }
            onNodeWithText("Check for updates").performScrollTo().performClick()
            val button = onNodeWithText("Check for updates").performScrollTo().getBoundsInRoot()
            val answer = onNodeWithText("Checked just now", substring = true).performScrollTo().getBoundsInRoot()
            assertTrue(answer.top >= button.bottom, "the answer is below the button, not beside it")
            assertTrue(answer.right - answer.left >= 200.dp, "the answer has the width of the dialog, not a squeezed column")
        }
    }

    // issue: JP-024
    @Test
    fun theHelpMenuCheckLeavesTheWholeAnswerInViewInASmallWindowInEnglishAndHindi() {
        for ((language, answer) in listOf("en" to "Checked just now", "hi" to "अभी जांचा")) {
            val updates = FakeUpdates(answer = UpdateStep.DevBuild)
            val state = JaiPlayerState(FakeEngine(), UpdateTestHost, MemorySettingsStore(), listOf(language), emptyList(), updates, scope = CoroutineScope(Dispatchers.Unconfined))
            runDesktopComposeUiTest(width = 600, height = 450) {
                setContent { JaiPlayerApp(state) }
                // What the Help menu's "Check for updates" does.
                state.showSettings = true; state.showUpdatesInSettings = true; updates.checkNow()
                waitForIdle()
                onNodeWithText(answer, substring = true).assertIsDisplayed()
            }
        }
    }

    @Test
    fun thePopUpIsOverEveryScreenAndStartsOnNotNow() {
        val updates = FakeUpdates(FakeUpdates.news)
        val state = JaiPlayerState(FakeEngine(), UpdateTestHost, MemorySettingsStore(), listOf("en"), emptyList(), updates, scope = CoroutineScope(Dispatchers.Unconfined))
        runDesktopComposeUiTest(width = 600, height = 450) {
            setContent { JaiPlayerApp(state) }
            waitForIdle()
            onNodeWithTag(UpdateTags.NOT_NOW).assertIsDisplayed().assertIsFocused()
            onNodeWithTag(UpdateTags.INSTALL).assertIsDisplayed().performClick()
            assertEquals(1, updates.installs)
            onNodeWithTag(UpdateTags.NOT_NOW).performClick()
            waitForIdle()
            onNodeWithTag(UpdateTags.INSTALL).assertDoesNotExist()
        }
    }
}

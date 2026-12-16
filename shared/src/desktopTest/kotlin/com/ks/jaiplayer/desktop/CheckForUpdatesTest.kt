package com.ks.jaiplayer.desktop

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.ks.jaiplayer.FakeEngine
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerApp
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.jaiplayer.ui.ProvideLanguage
import com.ks.jaiplayer.ui.UpdateSection
import com.ks.jaiplayer.update.DevUpdateService
import com.ks.jaiplayer.update.OpenedOn
import com.ks.jaiplayer.update.UpdateService
import com.ks.jaiplayer.update.UpdateStatus
import com.ks.utility.playbackengine.player.MediaRef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.ui.unit.dp
import kotlin.test.Test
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
        val updates = DevUpdateService("1.16.1-dev+abc")
        val state = JaiPlayerState(FakeEngine(), UpdateTestHost, MemorySettingsStore(), listOf("en"), emptyList(), updates, scope = CoroutineScope(Dispatchers.Unconfined))
        state.showSettings = true
        runDesktopComposeUiTest(width = 720, height = 800) {
            setContent { JaiPlayerApp(state) }
            onNodeWithText("Check for updates").performScrollTo().assertIsDisplayed().performClick()
            waitForIdle()
            waitUntil(timeoutMillis = 3_000) { updates.status.value == UpdateStatus.DevBuild }
            onNodeWithText("Checked just now", substring = true).performScrollTo().assertIsDisplayed()
        }
    }

    // issue: JP-022
    @Test
    fun theCheckButtonStaysEnabledWhileItChecksSoTheRemoteKeepsItsFocus() {
        val updates = DevUpdateService("1.16.1-dev+abc")
        val state = JaiPlayerState(FakeEngine(), UpdateTestHost, MemorySettingsStore(), listOf("en"), emptyList(), updates, scope = CoroutineScope(Dispatchers.Unconfined))
        state.showSettings = true
        runDesktopComposeUiTest(width = 720, height = 800) {
            setContent { JaiPlayerApp(state) }
            onNodeWithText("Check for updates").performScrollTo().performClick()
            // While the status is "Checking…" the button is still enabled.
            onNodeWithText("Check for updates").assertIsEnabled()
            waitUntil(timeoutMillis = 3_000) { updates.status.value == UpdateStatus.DevBuild }
        }
    }

    // issue: JP-023
    @Test
    fun theAnswerSitsBelowTheCheckButtonAtFullWidthOnAPhone() {
        val updates = DevUpdateService("1.16.1-dev+abc")
        val state = JaiPlayerState(FakeEngine(), UpdateTestHost, MemorySettingsStore(), listOf("en"), emptyList(), updates, scope = CoroutineScope(Dispatchers.Unconfined))
        state.showSettings = true
        runDesktopComposeUiTest(width = 360, height = 800) {
            setContent { JaiPlayerApp(state) }
            onNodeWithText("Check for updates").performScrollTo().performClick()
            waitUntil(timeoutMillis = 3_000) { updates.status.value == UpdateStatus.DevBuild }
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
            val updates = DevUpdateService("1.16.1-dev+abc")
            val state = JaiPlayerState(FakeEngine(), UpdateTestHost, MemorySettingsStore(), listOf(language), emptyList(), updates, scope = CoroutineScope(Dispatchers.Unconfined))
            runDesktopComposeUiTest(width = 600, height = 450) {
                setContent { JaiPlayerApp(state) }
                // What the Help menu's "Check for updates" does.
                state.showSettings = true; state.showUpdatesInSettings = true; updates.checkNow()
                waitUntil(timeoutMillis = 3_000) { updates.status.value == UpdateStatus.DevBuild }
                waitForIdle()
                onNodeWithText(answer, substring = true).assertIsDisplayed()
            }
        }
    }

    @Test
    fun quarantineRemainsShowsMacHandOffExplanationInEnglishAndHindi() {
        val service = object : UpdateService {
            override val currentVersion = "1.16.1"
            override val isDevBuild = false
            override val status: StateFlow<UpdateStatus> = MutableStateFlow(UpdateStatus.Opened(OpenedOn.MacQuarantined))
            override val autoCheck: StateFlow<Boolean> = MutableStateFlow(true)
            override fun setAutoCheck(enabled: Boolean) {}
            override fun checkNow() {}
            override fun install() {}
        }
        val cases = listOf(
            "en" to "could not be installed in place",
            "hi" to "अपने आप इंस्टॉल नहीं हो सका",
        )
        for ((lang, snippet) in cases) {
            runDesktopComposeUiTest(width = 600, height = 450) {
                setContent { ProvideLanguage(lang) { UpdateSection(service) } }
                onNodeWithText(snippet, substring = true).assertIsDisplayed()
            }
        }
    }
}

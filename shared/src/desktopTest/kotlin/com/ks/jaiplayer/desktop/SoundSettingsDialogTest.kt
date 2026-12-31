package com.ks.jaiplayer.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.ks.jaiplayer.plugins.recent.RecentFilesPlugin
import com.ks.jaiplayer.plugins.resume.ResumePlugin
import com.ks.jaiplayer.settings.LanguageChoice
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.settings.SoundSettingsStore
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerApp
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.utility.playbackengine.audio.AudioChain
import com.ks.utility.playbackengine.audio.AudioSupport
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackState
import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.utility.playbackengine.player.PlayerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private class AudioRecordingEngine(
    override val audioSupport: AudioSupport = AudioSupport.Full,
    initial: PlaybackState = PlaybackState(),
) : PlayerEngine {
    override val state = MutableStateFlow(initial)
    var lastVideoChain: AudioChain? = null
    var lastMusicChain: AudioChain? = null
    var effectsCalls = 0

    override fun open(media: MediaRef, startPositionMs: Long) {
        state.value = state.value.copy(media = media, status = PlaybackStatus.Playing, positionMs = startPositionMs)
    }
    override fun play() { state.value = state.value.copy(status = PlaybackStatus.Playing) }
    override fun pause() { state.value = state.value.copy(status = PlaybackStatus.Paused) }
    override fun seekTo(positionMs: Long) { state.value = state.value.copy(positionMs = positionMs) }
    override fun setVolume(volume: Int) { state.value = state.value.copy(volume = volume) }
    override fun setMuted(muted: Boolean) { state.value = state.value.copy(muted = muted) }
    override fun setSpeed(speed: Float) { state.value = state.value.copy(speed = speed) }
    override fun selectAudioTrack(id: Int) { state.value = state.value.copy(audioTrackId = id) }
    override fun selectSubtitleTrack(id: Int?) { state.value = state.value.copy(subtitleTrackId = id) }
    override fun addSubtitle(uri: String) {}
    override fun stop() { state.value = PlaybackState() }
    override fun release() {}

    override fun setAudioEffects(video: AudioChain?, music: AudioChain?) {
        effectsCalls++
        lastVideoChain = video
        lastMusicChain = music
    }
}

private class SoundTestHost(
    override val formFactor: FormFactor,
    override val canEnterPictureInPicture: Boolean = false,
    override val inPictureInPicture: Boolean = false,
) : PlatformHost {
    val tvOutputCallbacks = mutableListOf<Boolean>()
    var pipEntered = 0
    override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
    override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
    override fun pickSubtitle(onPicked: (String) -> Unit) {}
    override fun exists(media: MediaRef) = true
    override fun location(media: MediaRef) = "~/Movies"
    override fun onTvAudioOutputChanged(preferEffects: Boolean) { tvOutputCallbacks += preferEffects }
    override fun enterPictureInPicture() { pipEntered++ }
}

@OptIn(ExperimentalTestApi::class)
class SoundSettingsDialogTest {

    @Test
    fun moviesAndMusicDefaultsPersistAndUpdateLivePlayerAndEngine() = runDesktopComposeUiTest(width = 900, height = 1600) {
        val store = MemorySettingsStore()
        val engine = AudioRecordingEngine(AudioSupport.Full)
        val app = JaiPlayerState(
            engine,
            SoundTestHost(FormFactor.Phone),
            store,
            listOf("en"),
            emptyList(),
            scope = CoroutineScope(Dispatchers.Unconfined),
        )
        app.showSettings = true
        setContent { JaiPlayerApp(app) }
        waitForIdle()

        onNodeWithTag("dropdown:sound.video").performScrollTo().assertTextContains("Auto (Cinema)", substring = true)
        onNodeWithTag("dropdown:sound.video").performClick(); waitForIdle()
        // index 3 = Night mode (Auto, Cinema, ClearDialogue, Night, LoudClear, Original, Custom)
        onNodeWithTag("dropdown:sound.video:item:3").performClick(); waitForIdle()

        assertEquals(com.ks.utility.playbackui.SoundMode.Night, app.soundSettings.video)
        assertEquals(com.ks.utility.playbackui.SoundMode.Night, SoundSettingsStore(store).load().video)
        assertEquals(com.ks.utility.playbackui.SoundMode.Night, app.player.state.value.sound?.mode)
        assertNotNull(engine.lastVideoChain)

        onNodeWithTag("dropdown:sound.music").performScrollTo().assertTextContains("Auto (Music)", substring = true)
        onNodeWithTag("dropdown:sound.music").performClick(); waitForIdle()
        // index 2 = Bass boost (Auto, Music, BassBoost, Vocals, Original, Custom)
        onNodeWithTag("dropdown:sound.music:item:2").performClick(); waitForIdle()

        assertEquals(com.ks.utility.playbackui.SoundMode.BassBoost, app.soundSettings.music)
        assertEquals(com.ks.utility.playbackui.SoundMode.BassBoost, SoundSettingsStore(store).load().music)
        assertNotNull(engine.lastMusicChain)

        // TV audio output dropdown is hidden on Phone.
        assertEquals(0, onAllNodesWithTag("dropdown:sound.tv_output").fetchSemanticsNodes().size)
    }

    @Test
    fun dialogueAndBassSteppersPersistAndClampAndUpdateEngine() = runDesktopComposeUiTest(width = 900, height = 1600) {
        val store = MemorySettingsStore()
        val engine = AudioRecordingEngine(AudioSupport.Full)
        val app = JaiPlayerState(
            engine,
            SoundTestHost(FormFactor.Desktop),
            store,
            listOf("en"),
            emptyList(),
            scope = CoroutineScope(Dispatchers.Unconfined),
        )
        app.showSettings = true
        setContent { JaiPlayerApp(app) }
        waitForIdle()

        onNodeWithTag("sound-level:dialogue:value").performScrollTo().assertTextContains("0 / 10")
        repeat(3) { onNodeWithTag("sound-level:dialogue:inc").performClick() }
        waitForIdle()
        assertEquals(3, app.soundSettings.dialogue)
        assertEquals(3, SoundSettingsStore(store).load().dialogue)
        assertEquals(3, app.player.state.value.sound?.dialogue)
        onNodeWithTag("sound-level:dialogue:value").assertTextContains("3 / 10")

        onNodeWithTag("sound-level:dialogue:dec").performClick(); waitForIdle()
        assertEquals(2, app.soundSettings.dialogue)
        assertEquals(2, SoundSettingsStore(store).load().dialogue)

        // Keyboard / TV D-pad stepping on bass row.
        onNodeWithTag("sound-level:bass").performScrollTo().requestFocus()
        onNodeWithTag("sound-level:bass").performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionLeft)
        }
        waitForIdle()
        assertEquals(1, app.soundSettings.bass)
        assertEquals(1, SoundSettingsStore(store).load().bass)
        assertEquals(1, app.player.state.value.sound?.bass)
        onNodeWithTag("sound-level:bass:value").assertTextContains("1 / 10")
    }

    @Test
    fun tvAudioOutputDropdownDefaultsTrueAndPersistsPassthroughToggle() = runDesktopComposeUiTest(width = 960, height = 1200) {
        val store = MemorySettingsStore()
        val host = SoundTestHost(FormFactor.Tv)
        val app = JaiPlayerState(
            AudioRecordingEngine(AudioSupport.Full),
            host,
            store,
            listOf("en"),
            emptyList(),
            scope = CoroutineScope(Dispatchers.Unconfined),
        )
        assertTrue(app.tvPreferEffectsOverPassthrough)
        app.showSettings = true
        setContent { JaiPlayerApp(app) }
        waitForIdle()

        onNodeWithTag("dropdown:sound.tv_output").performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("Decode to PCM for Night & Dialogue", substring = true)

        onNodeWithTag("dropdown:sound.tv_output").performClick(); waitForIdle()
        onNodeWithTag("dropdown:sound.tv_output:item:1").performClick(); waitForIdle()

        assertFalse(app.tvPreferEffectsOverPassthrough)
        assertEquals("false", store.getString(SoundSettingsStore.TV_PREFER_EFFECTS_KEY))
        assertEquals(false, SoundSettingsStore(store).tvPreferEffectsOverPassthrough())
        assertEquals(listOf(false), host.tvOutputCallbacks)
        onNodeWithTag("dropdown:sound.tv_output").assertTextContains("Pass through Dolby / DTS to soundbar", substring = true)
    }

    @Test
    fun soundSectionRendersInHindiWithLatinDigits() = runDesktopComposeUiTest(width = 900, height = 1800) {
        val app = JaiPlayerState(
            AudioRecordingEngine(AudioSupport.Full),
            SoundTestHost(FormFactor.Tv),
            MemorySettingsStore(),
            listOf("hi"),
            emptyList(),
            scope = CoroutineScope(Dispatchers.Unconfined),
        )
        app.chooseLanguage(LanguageChoice.Hindi)
        app.showSettings = true
        setContent { JaiPlayerApp(app) }
        waitForIdle()

        onNodeWithText("साउंड और ऑडियो एन्हांसर").performScrollTo().assertIsDisplayed()
        onNodeWithTag("sound-level:dialogue:value").performScrollTo().assertTextContains("0 / 10")
        onNodeWithTag("dropdown:sound.tv_output").performScrollTo()
            .assertIsDisplayed()
            .assertTextContains("PCM", substring = true)
    }

    @Test
    fun homeRecentRowShowsCompactResumeProgressBarWhenSavedPositionExists() = runDesktopComposeUiTest(width = 800, height = 600) {
        val movie = "file:///movies/lagan.mkv"
        val clip = "file:///movies/clip.mkv"
        val store = MemorySettingsStore().apply {
            putString("plugin.recent-files.recent.count", "2")
            putString("plugin.recent-files.recent.0.uri", movie)
            putString("plugin.recent-files.recent.0.title", "lagan.mkv")
            putString("plugin.recent-files.recent.1.uri", clip)
            putString("plugin.recent-files.recent.1.title", "clip.mkv")
            putString("plugin.resume.pos.count", "1")
            putString("plugin.resume.pos.0.uri", movie)
            putString("plugin.resume.pos.0.title", "lagan.mkv")
            putString("plugin.resume.pos.0.at", "300000,600000,1000")
        }
        val app = JaiPlayerState(
            AudioRecordingEngine(AudioSupport.Full),
            SoundTestHost(FormFactor.Desktop),
            store,
            listOf("en"),
            listOf(RecentFilesPlugin(), ResumePlugin()),
            scope = CoroutineScope(Dispatchers.Unconfined),
        )
        setContent { JaiPlayerApp(app) }
        waitUntil(timeoutMillis = 3_000) {
            runCatching { onNodeWithTag("recent:progress:$movie", useUnmergedTree = true).assertIsDisplayed() }.isSuccess
        }
        onNodeWithText("5:00 / 10:00").assertIsDisplayed()
        assertEquals(0, onAllNodesWithTag("recent:progress:$clip", useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun phonePipButtonShowsOnlyWhenSupportedAndOutsidePip() = runDesktopComposeUiTest(width = 800, height = 480) {
        val host = SoundTestHost(FormFactor.Phone, canEnterPictureInPicture = true, inPictureInPicture = false)
        val app = JaiPlayerState(
            AudioRecordingEngine(AudioSupport.Full, PlaybackState(hasVideo = true)),
            host,
            MemorySettingsStore(),
            listOf("en"),
            emptyList(),
            scope = CoroutineScope(Dispatchers.Unconfined),
        )
        app.open(MediaRef("file:///movies/sample.mkv", "sample.mkv"))
        setContent { JaiPlayerApp(app) }
        waitForIdle()
        onNodeWithContentDescription("Picture in picture").assertIsDisplayed().performClick()
        assertEquals(1, host.pipEntered)

        val pipHost = SoundTestHost(FormFactor.Phone, canEnterPictureInPicture = true, inPictureInPicture = true)
        val pipApp = JaiPlayerState(
            AudioRecordingEngine(AudioSupport.Full, PlaybackState(hasVideo = true)),
            pipHost,
            MemorySettingsStore(),
            listOf("en"),
            emptyList(),
            scope = CoroutineScope(Dispatchers.Unconfined),
        )
        pipApp.open(MediaRef("file:///movies/sample.mkv", "sample.mkv"))
        runDesktopComposeUiTest(width = 400, height = 225) {
            setContent { JaiPlayerApp(pipApp) }
            waitForIdle()
            assertEquals(0, onAllNodesWithContentDescription("Picture in picture").fetchSemanticsNodes().size)
        }
    }
}

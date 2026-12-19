package com.ks.jaiplayer.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.ks.jaiplayer.plugin.PrefixedSettings
import com.ks.jaiplayer.plugins.recent.RecentFiles
import com.ks.jaiplayer.plugins.resume.ResumePositions
import com.ks.jaiplayer.player.PlayerAction
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.common_settings
import com.ks.jaiplayer.settings.LanguageChoice
import com.ks.jaiplayer.settings.SettingsStore
import com.ks.jaiplayer.settings.SoundSettingsStore
import com.ks.jaiplayer.ui.MIN_WINDOW_HEIGHT_DP
import com.ks.jaiplayer.ui.MIN_WINDOW_WIDTH_DP
import com.ks.jaiplayer.ui.Screen
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.utility.playbackui.PlayerEvent
import com.ks.utility.playbackui.SoundMode
import com.ks.utility.selftest.LayoutAudit
import java.awt.GraphicsEnvironment
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.getString
import kotlin.math.abs

/**
 * The flows of the desktop self-test, in order. Each drives the real app (its state, its libVLC engine, its window's
 * semantics) and throws with a reason when something is wrong. Step ids: specs/self-test.md; the list that must all
 * pass is `selftest-required.json`.
 */
internal class SelfTestFlows(
    private val scene: SelfTestScene,
    private val files: SelfTestFiles,
    private val settings: SettingsStore,
) {
    private val app = scene.app
    private val engine = scene.engine
    private val ui = UiTree(scene.window)
    // The plugins keep their lists under plugin.<id>. (what the earlier release's file holds too).
    private val resumeSettings = PrefixedSettings(settings, "plugin.resume.")
    private val recentSettings = PrefixedSettings(settings, "plugin.recent-files.")

    val steps: List<Pair<String, suspend () -> Unit>> = listOf(
        "u4.upgrade" to this::upgrade,
        "u1.language" to this::language,
        "u2.theme" to this::theme,
        "play.open" to this::playOpen,
        "play.clock" to this::playClock,
        "play.seek" to this::playSeek,
        "tracks.audio" to this::audioTracks,
        "tracks.subtitle" to this::subtitleTracks,
        "playlist.next" to this::playlist,
        "resume" to this::resume,
        "u3.size" to this::size,
    )

    /** The window has content: its first frame is composed. */
    suspend fun untilShown() {
        until("the first screen") { ui.texts().takeIf { it.isNotEmpty() } }
    }

    // ---- U4: the settings an earlier release left, migrated by the real start ------------------------------------

    private suspend fun upgrade() {
        expect(app.languageChoice == LanguageChoice.Hindi && app.language == "hi") { "the earlier release's language (Hindi) was not kept: ${app.languageChoice}" }
        expect(app.host.theme.selected == "dark") { "the earlier release's theme (dark) was not kept: ${app.host.theme.selected}" }
        // A private stream link is dropped on the first load (AST-034); a local file stays.
        val resume = ResumePositions(resumeSettings).load()
        expect(resume.map { it.uri } == listOf(files.earlierMovieUri)) { "resume positions after the upgrade: ${resume.map { it.uri }}" }
        expect(resume.single().positionMs == 65_000L) { "the kept resume position changed: ${resume.single().positionMs}" }
        expect(settings.getString("plugin.resume.pos.count") == "1") { "the dropped link is still saved: pos.count=${settings.getString("plugin.resume.pos.count")}" }
        val recent = RecentFiles(recentSettings).load()
        expect(recent.map { it.uri } == listOf(files.earlierMovieUri)) { "recent files after the upgrade: ${recent.map { it.uri }}" }
        // The first effects plugin's sound names are read under their new ones.
        val sound = SoundSettingsStore(settings).load()
        expect(sound.video == SoundMode.Cinema && sound.music == SoundMode.Night) { "the earlier sound modes read as ${sound.video} and ${sound.music}" }
        // The home screen shows it, in Hindi.
        until("the home screen in Hindi") { ui.texts().takeIf { texts -> texts.any { hasDevanagari(it) } } }
    }

    // ---- U1: English and Hindi ------------------------------------------------------------------------------------

    private suspend fun language() {
        expect(app.language == "hi") { "the run should start in Hindi, it is ${app.language}" }
        app.showSettings = true
        val hindi = until("the settings dialog in Hindi") { ui.tagged("dropdown:language")?.let { ui.texts() } }
        val english = LayoutAudit.englishInHindi(hindi, LATIN_IN_HINDI)
        expect(english.isEmpty()) { "English text while Hindi is on: ${english.take(10)}" }
        // Through the real drop-down: English, then Hindi again, then English for the rest of the run.
        choose("language", LanguageChoice.entries.indexOf(LanguageChoice.English))
        until("English") { (app.language == "en").takeIf { it } }
        until("the dialog in English") {
            val label = getString(Res.string.common_settings)
            ui.texts().takeIf { !hasDevanagari(label) && label in it }
        }
        choose("language", LanguageChoice.entries.indexOf(LanguageChoice.Hindi))
        until("Hindi again") { (app.language == "hi" && settings.getString("language") == "hi").takeIf { it } }
        choose("language", LanguageChoice.entries.indexOf(LanguageChoice.English))
        until("English again") { (app.language == "en" && settings.getString("language") == "en").takeIf { it } }
        app.showSettings = false
        until("the dialog gone") { (ui.tagged("dropdown:language") == null).takeIf { it } }
    }

    // ---- U2: light and dark ---------------------------------------------------------------------------------------

    private suspend fun theme() {
        val choices = app.host.theme.choices
        expect("light" in choices && "dark" in choices) { "the theme choices are $choices" }
        for ((id, bright) in listOf("light" to true, "dark" to false)) {
            app.showSettings = true
            until("the settings dialog") { ui.tagged("dropdown:theme") }
            choose("theme", choices.indexOf(id))
            until("the $id theme") { (app.host.theme.selected == id && settings.getString("theme") == id).takeIf { it } }
            app.showSettings = false
            until("the dialog gone") { (ui.tagged("dropdown:theme") == null).takeIf { it } }
            // The theme shows in the home screen's background (read from a picture of the window, so no screen capture).
            val seen = until("a $id background", 15_000, pollMs = 250) {
                ui.backgroundBrightness()?.takeIf { if (bright) it > 0.6 else it < 0.3 }
            }
            expect(bright == (seen > 0.5)) { "the $id theme shows a background of brightness $seen" }
        }
    }

    // ---- The core: open, play, seek, tracks, subtitles, playlist, resume -----------------------------------------

    private suspend fun playOpen() {
        mute()
        app.open(files.clipA)
        until("the player screen") { (app.screen == Screen.Player).takeIf { it } }
        val state = until("the clip playing") {
            mute()
            engine.state.value.takeIf { it.status == PlaybackStatus.Playing && it.durationMs > 0 && it.hasVideo }
        }
        expect(state.media?.uri == files.clipA.uri) { "playing ${state.media?.uri}" }
        expect(state.durationMs in 195_000..205_000) { "the clip is ${state.durationMs} ms long" }
        expect(state.muted) { "the sound is not muted" }
        until("the clip confirmed as played") { (app.confirmedUri == files.clipA.uri).takeIf { it } }
    }

    private suspend fun playClock() {
        val before = engine.state.value.positionMs
        delay(2_000)
        val after = engine.state.value.positionMs
        expect(after - before in 1_200..3_500) { "the clock moved ${after - before} ms in 2 seconds of playing" }
    }

    private suspend fun playSeek() {
        app.controller.seekTo(100_000)
        until("the position near 100 s") { engine.state.value.positionMs.takeIf { abs(it - 100_000) < 4_000 } }
        app.perform(PlayerAction.TogglePlay)
        until("paused") { engine.state.value.takeIf { it.status == PlaybackStatus.Paused } }
        val held = engine.state.value.positionMs
        delay(1_000)
        expect(abs(engine.state.value.positionMs - held) < 300) { "the position moved while paused: $held to ${engine.state.value.positionMs}" }
        app.perform(PlayerAction.TogglePlay)
        until("playing again") { mute(); engine.state.value.takeIf { it.status == PlaybackStatus.Playing && it.positionMs > held + 400 } }
        engine.setSpeed(2f)
        until("speed 2x") { engine.state.value.takeIf { abs(it.speed - 2f) < 0.01f } }
        engine.setSpeed(1f)
        until("speed 1x") { engine.state.value.takeIf { abs(it.speed - 1f) < 0.01f } }
    }

    private suspend fun audioTracks() {
        val state = until("the audio tracks") { engine.state.value.takeIf { it.audioTracks.size >= 2 } }
        val other = state.audioTracks.first { it.id != state.audioTrackId }
        app.player.onEvent(PlayerEvent.SelectAudioTrack(other.id))
        until("audio track ${other.id}") { engine.state.value.takeIf { it.audioTrackId == other.id } }
        app.player.onEvent(PlayerEvent.SelectAudioTrack(state.audioTrackId ?: state.audioTracks.first().id))
        until("the first audio track again") { engine.state.value.takeIf { it.audioTrackId != other.id } }
    }

    private suspend fun subtitleTracks() {
        val state = until("the subtitle track") { engine.state.value.takeIf { it.subtitleTracks.isNotEmpty() } }
        val track = state.subtitleTracks.first()
        if (state.subtitleTrackId == track.id) {
            app.player.onEvent(PlayerEvent.SelectSubtitleTrack(null))
            until("no subtitles") { engine.state.value.takeIf { it.subtitleTrackId == null } }
        }
        app.player.onEvent(PlayerEvent.SelectSubtitleTrack(track.id))
        until("subtitle track ${track.id} shown") { mute(); engine.state.value.takeIf { it.subtitleTrackId == track.id } }
        app.player.onEvent(PlayerEvent.SelectSubtitleTrack(null))
        until("no subtitles again") { engine.state.value.takeIf { it.subtitleTrackId == null } }
    }

    private suspend fun playlist() {
        startPlaying(listOf(files.clipA, files.clipB))
        expect(app.playlist?.index == 0 && app.playlist?.hasNext == true && app.playlist?.hasPrevious == false) { "playlist at ${app.playlist?.index}" }
        app.next()
        until("the second clip playing") { mute(); engine.state.value.takeIf { it.media?.uri == files.clipB.uri && it.status == PlaybackStatus.Playing } }
        expect(app.playlist?.index == 1 && app.playlist?.hasNext == false) { "playlist at ${app.playlist?.index} after next" }
        app.previous()
        until("the first clip playing again") { mute(); engine.state.value.takeIf { it.media?.uri == files.clipA.uri && it.status == PlaybackStatus.Playing } }
        expect(app.playlist?.index == 0) { "playlist at ${app.playlist?.index} after previous" }
    }

    private suspend fun resume() {
        app.closePlayer()
        until("the home screen") { (app.screen == Screen.Home).takeIf { it } }
        // Opened before, so the app asks first (the position of the earlier steps); start over, then leave at 50 s.
        startPlaying(listOf(files.clipA))
        app.controller.seekTo(LEFT_AT_MS)
        until("the position near 50 s") { engine.state.value.positionMs.takeIf { abs(it - LEFT_AT_MS) < 4_000 } }
        delay(1_000)
        val left = engine.state.value
        app.closePlayer()
        val after = ResumePositions(resumeSettings).get(files.clipA.uri)
        val saved = until("the saved position (left ${left.status} at ${left.positionMs} of ${left.durationMs}, then saved: ${after?.positionMs})") { ResumePositions(resumeSettings).get(files.clipA.uri)?.takeIf { abs(it.positionMs - LEFT_AT_MS) < 8_000 } }
        // The viewer picks it again: the question comes, then Resume continues where it was left.
        mute()
        app.open(files.clipA)
        val question = until("the resume question") { app.player.state.value.resume }
        expect(abs(question.positionMs - saved.positionMs) < 1_000) { "the question names ${question.positionMs}, saved was ${saved.positionMs}" }
        until("paused for the question") { engine.state.value.takeIf { it.status == PlaybackStatus.Paused } }
        app.player.onEvent(PlayerEvent.Resume)
        until("playing from the saved place") {
            mute()
            engine.state.value.takeIf { it.status == PlaybackStatus.Playing && abs(it.positionMs - saved.positionMs) < 6_000 }
        }
        app.closePlayer()
        until("the home screen") { (app.screen == Screen.Home).takeIf { it } }
    }

    // ---- U3: small and large windows -----------------------------------------------------------------------------

    private suspend fun size() {
        // The smallest window the app allows: 480x360 dp, which are the window's own units on every system (JP-041, JP-043).
        val least = scene.window.minimumSize
        val small = DpSize(maxOf(MIN_WINDOW_WIDTH_DP, least.width).dp, maxOf(MIN_WINDOW_HEIGHT_DP, least.height).dp)
        // The usual size, or what the screen has room for: Windows makes no window larger than a small screen.
        val room = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        val large = DpSize(maxOf(minOf(1120, room.width), least.width).dp, maxOf(minOf(720, room.height), least.height).dp)
        // Hindi has the longest labels; wait for ProvideLanguage to update the JVM locale and recompose the screen.
        app.chooseLanguage(LanguageChoice.Hindi)
        val settingsLabel = until("the home screen in Hindi") {
            if (app.language != "hi") return@until null
            val label = getString(Res.string.common_settings)
            label.takeIf { hasDevanagari(it) && ui.has(it) }
        }
        for ((name, target) in listOf("small" to small, "large" to large)) {
            resize(target)
            until("the $name home screen") { ui.takeIf { it.has(settingsLabel) } }
            audit("$name home")
            app.showSettings = true
            until("the $name settings dialog") { ui.tagged("dropdown:language") }
            audit("$name settings")
            app.showSettings = false
            until("the dialog gone") { (ui.tagged("dropdown:language") == null).takeIf { it } }
        }
        // The player follows the window: it stays on screen and playing at both sizes.
        startPlaying(listOf(files.clipA))
        for ((name, target) in listOf("small" to small, "large" to large)) {
            resize(target)
            until("the clip playing in the $name window") { mute(); engine.state.value.takeIf { it.status == PlaybackStatus.Playing } }
            expect(app.screen == Screen.Player) { "the player left the screen in the $name window" }
        }
        app.closePlayer()
        until("the home screen") { (app.screen == Screen.Home).takeIf { it } }
        app.chooseLanguage(LanguageChoice.English)
        until("English") { (app.language == "en").takeIf { it } }
    }

    private suspend fun resize(target: DpSize) {
        scene.windowState.size = target
        try {
            until("a ${target.width} window", 10_000) {
                (abs(scene.window.width - target.width.value) <= 2 && abs(scene.window.height - target.height.value) <= 2).takeIf { it }
            }
        } catch (e: IllegalStateException) {
            error("${e.message}; the window is ${scene.window.width}x${scene.window.height}, its state ${scene.windowState.size}, minimum ${scene.window.minimumSize}")
        }
        scene.window.toBack()
        // Two quiet frames for the layout.
        delay(500)
    }

    private fun audit(what: String) {
        val (window, root) = ui.layout() ?: error("$what: the window has no layout")
        val issues = LayoutAudit.audit(window, root, tolerance = 2f, minSize = 8f)
        expect(issues.isEmpty()) { "$what: ${issues.take(6).joinToString("; ")}" }
    }

    // ---- Helpers ---------------------------------------------------------------------------------------------------

    /** Opens [items] and plays them from the start: when the app asks whether to resume, the answer is Start over. */
    private suspend fun startPlaying(items: List<MediaRef>) {
        // Nothing of an earlier item may be mistaken for this one.
        if (app.screen == Screen.Player) {
            app.closePlayer()
            until("the home screen") { (app.screen == Screen.Home).takeIf { it } }
        }
        mute()
        app.openAll(items)
        until("the player screen") { (app.screen == Screen.Player).takeIf { it } }
        until("playing, or the resume question") {
            mute()
            app.player.state.value.resume?.let { return@until true }
            engine.state.value.takeIf { it.status == PlaybackStatus.Playing && it.durationMs > 0 && it.media?.uri == items.first().uri }?.let { true }
        }
        if (app.player.state.value.resume != null) {
            app.player.onEvent(PlayerEvent.StartOver)
            until("playing from the start") { mute(); engine.state.value.takeIf { it.status == PlaybackStatus.Playing && it.positionMs < 5_000 } }
        }
    }

    /** Chooses entry [index] of the drop-down [id] in Settings, by clicking through its semantics. */
    private suspend fun choose(id: String, index: Int) {
        val field = until("the $id drop-down") { ui.tagged("dropdown:$id") }
        expect(ui.click(field)) { "the $id drop-down has no click action" }
        val item = until("the $id list") { ui.tagged("dropdown:$id:item:$index") }
        expect(ui.click(item)) { "the $id entry $index has no click action" }
        until("the $id list closed") { (ui.tagged("dropdown:$id:item:$index") == null).takeIf { it } }
    }

    private fun mute() {
        if (!engine.state.value.muted) engine.setMuted(true)
    }

    private fun hasDevanagari(text: String) = text.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.DEVANAGARI }

    private fun expect(ok: Boolean, reason: () -> String) {
        if (!ok) error(reason())
    }

    /** Polls [check] until it gives a value; the state of the engine and the screen go into the message when it never does. */
    private suspend fun <T : Any> until(what: String, timeoutMs: Long = 30_000, pollMs: Long = 50, check: suspend () -> T?): T {
        val end = System.nanoTime() + timeoutMs * 1_000_000
        while (true) {
            check()?.let { return it }
            if (System.nanoTime() > end) {
                val s = engine.state.value
                error("timed out waiting for $what (engine ${s.status} at ${s.positionMs} of ${s.durationMs}, error ${s.error}, screen ${app.screen}, language ${app.language})")
            }
            delay(pollMs)
        }
    }

    private companion object {
        /** Where the resume step leaves the clip: past the first 30 s and with more than 2 minutes of the 200 s left, so the screen asks (Resume.kt). */
        const val LEFT_AT_MS = 50_000L

        /** Words that stay in Latin letters in the Hindi interface: the name, units, and the file name of the earlier release's list (the viewer's own). */
        val LATIN_IN_HINDI = listOf("JaiPlayer", "DEV", "English", "Hz", "kHz", "dB", "Old movie.mkv")
    }
}

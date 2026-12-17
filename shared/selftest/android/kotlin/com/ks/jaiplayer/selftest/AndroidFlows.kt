package com.ks.jaiplayer.selftest

import android.app.Activity
import android.app.Instrumentation
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.view.KeyEvent
import androidx.test.uiautomator.UiDevice
import com.ks.jaiplayer.android.formFactorOf
import com.ks.jaiplayer.player.PlayerAction
import com.ks.jaiplayer.settings.LanguageChoice
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.Screen
import com.ks.utility.playbackengine.android.ExoPlayerEngine
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.utility.playbackui.PlayerEvent
import com.ks.utility.selftest.LayoutAudit
import com.ks.utility.selftest.SelfTestResult
import com.ks.utility.selftest.SelfTestSandbox
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Properties
import kotlin.math.abs

internal class Failure(val step: String, val reason: String)

/**
 * The flows of the Android self-test (phone and Google TV), the same step ids as the desktop's (`selftest-required.json`).
 * They run in the app's own process: the settings of an earlier release are written before the activity starts, the app's
 * state is read from its activity, and the screen is read and driven through UiAutomator (touch on the phone, the D-pad on
 * the TV). Every call into the app's player goes through the main thread.
 */
internal class AndroidFlows(private val instrumentation: Instrumentation, private val result: SelfTestResult) : AutoCloseable {
    private val target: Context = instrumentation.targetContext
    private val device: UiDevice = UiDevice.getInstance(instrumentation)
    private val form: FormFactor = formFactorOf(target)
    private val tv = form == FormFactor.Tv
    private val box = SelfTestSandbox.create("ks-selftest-jaiplayer-", target.cacheDir.toPath())
    private val prefs get() = target.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private lateinit var clipA: MediaRef
    private lateinit var clipB: MediaRef
    private lateinit var clipDolby: MediaRef
    private lateinit var earlierMovieUri: String
    private lateinit var app: JaiPlayerState
    private lateinit var engine: ExoPlayerEngine
    private var activity: Activity? = null

    private val steps: List<Pair<String, () -> Unit>> = listOf(
        "u4.upgrade" to ::upgrade,
        "u1.language" to ::language,
        "u2.theme" to ::theme,
        "play.open" to ::playOpen,
        "play.clock" to ::playClock,
        "play.seek" to ::playSeek,
        "tracks.audio" to ::audioTracks,
        "tracks.subtitle" to ::subtitleTracks,
        "playlist.next" to ::playlist,
        "resume" to ::resume,
        "tracks.dolby" to ::dolby,
        "u3.size" to ::size,
    )

    fun runAll(timeoutMillis: Long): Failure? {
        val end = System.nanoTime() + (timeoutMillis - 20_000).coerceAtLeast(30_000) * 1_000_000
        var current = "start"
        try {
            seed()
            launch()
            for ((id, flow) in steps) {
                current = id
                result.progress(id)
                flow()
                result.step(id)
                if (System.nanoTime() > end) error("the run took longer than its limit")
            }
            return null
        } catch (e: Throwable) {
            picture(current)
            runCatching {
                val dump = nodes().take(40).joinToString(" | ")
                android.util.Log.e("KS_SELFTEST", "FAIL $current UI: $dump")
            }
            return Failure(current, e.message ?: e.toString())
        }
    }

    override fun close() {
        runCatching { onMain { activity?.finish() } }
        // The earlier release's settings and the run's files go; the .dev app is the emulator's own test copy.
        prefs.edit().clear().commit()
        box.close()
    }

    // ---- Setup -----------------------------------------------------------------------------------------------------

    private fun seed() {
        val assets = instrumentation.context.assets
        fun clip(name: String, asset: String = "selftest-clip.mkv"): MediaRef {
            val file = box.resolve("media/$name").toFile().also { it.parentFile?.mkdirs() }
            assets.open("selftest/$asset").use { input -> file.outputStream().use { input.copyTo(it) } }
            return MediaRef("file://${file.absolutePath}", name)
        }
        clipA = clip("Self test A.mkv")
        clipB = clip("Self test B.mkv")
        clipDolby = clip("Self test Dolby.mkv", "selftest-dolby.mkv")
        val seeded = Properties().also { p -> assets.open("selftest/previous-release.properties").use { p.load(it.reader(Charsets.UTF_8)) } }
        earlierMovieUri = seeded.getProperty("plugin.resume.pos.0.uri") ?: error("the earlier release's settings hold no resume position")
        val edit = prefs.edit().clear()
        seeded.stringPropertyNames().forEach { edit.putString(it, seeded.getProperty(it)) }
        check(edit.commit()) { "the earlier release's settings were not written" }
    }

    private fun launch() {
        device.wakeUp()
        device.executeShellCommand("wm dismiss-keyguard")
        device.executeShellCommand("settings put secure immersive_mode_confirmations confirmed")
        val intent = Intent(Intent.ACTION_MAIN).setComponent(ComponentName(target.packageName, "com.ks.jaiplayer.android.MainActivity"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val started = instrumentation.startActivitySync(intent)
        activity = started
        fun field(name: String) = started.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(started)
        app = field("app") as JaiPlayerState
        engine = field("engine") as ExoPlayerEngine
        until("the home screen") { (app.screen == Screen.Home).takeIf { it } }
    }

    // ---- U4, U1, U2 ------------------------------------------------------------------------------------------------

    private fun upgrade() {
        expect(app.languageChoice == LanguageChoice.Hindi && app.language == "hi") { "the earlier release's language (Hindi) was not kept: ${app.languageChoice}" }
        expect(app.host.theme.selected == "dark") { "the earlier release's theme (dark) was not kept: ${app.host.theme.selected}" }
        // A private stream link is dropped on the first load (AST-034); a local file stays.
        until("the resume list loaded") { (prefs.getString("plugin.resume.pos.count", null) == "1").takeIf { it } }
        expect(prefs.getString("plugin.resume.pos.0.uri", null) == earlierMovieUri) { "the resume list holds ${prefs.getString("plugin.resume.pos.0.uri", null)}" }
        expect(prefs.all.values.none { it.toString().contains("token=") }) { "a private link's token is still saved" }
        expect(prefs.getString("plugin.audio-effects.video", null) == "cinema") { "the earlier sound names were lost" }
        until("Hindi on the home screen") { texts().takeIf { all -> all.any(::hasDevanagari) } }
    }

    private fun language() {
        expect(app.language == "hi") { "the run should start in Hindi, it is ${app.language}" }
        openSettings()
        val english = LayoutAudit.englishInHindi(texts(), LATIN_IN_HINDI)
        expect(english.isEmpty()) { "English text while Hindi is on: ${english.take(10)}" }
        // Through the real drop-down: English, then Hindi again, then English for the rest of the run.
        choose(current = "हिंदी", wanted = "English")
        until("English") { (app.language == "en" && prefs.getString("language", null) == "en").takeIf { it } }
        choose(current = "English", wanted = "हिंदी")
        until("Hindi again") { (app.language == "hi" && prefs.getString("language", null) == "hi").takeIf { it } }
        choose(current = "हिंदी", wanted = "English")
        until("English again") { (app.language == "en" && prefs.getString("language", null) == "en").takeIf { it } }
        closeSettings()
    }

    private fun theme() {
        for ((id, current, wanted, bright) in listOf(Quad("light", "Dark", "Light", true), Quad("dark", "Light", "Dark", false))) {
            openSettings()
            choose(current = current, wanted = wanted)
            until("the $id theme") { (app.host.theme.selected == id && prefs.getString("theme", null) == id).takeIf { it } }
            closeSettings()
            // The theme shows in the picture of the home screen (read from a screenshot).
            val seen = until("a $id background", 15_000) { backgroundBrightness()?.takeIf { if (bright) it > 0.6 else it < 0.3 } }
            expect(bright == (seen > 0.5)) { "the $id theme shows a background of brightness $seen" }
        }
    }

    private class Quad(val id: String, val current: String, val wanted: String, val bright: Boolean) {
        operator fun component1() = id
        operator fun component2() = current
        operator fun component3() = wanted
        operator fun component4() = bright
    }

    // ---- The core --------------------------------------------------------------------------------------------------

    private fun playOpen() {
        mute()
        onMain { app.open(clipA) }
        until("the player screen") { (app.screen == Screen.Player).takeIf { it } }
        val state = until("the clip playing") {
            mute()
            engine.state.value.takeIf { it.status == PlaybackStatus.Playing && it.durationMs > 0 && it.hasVideo }
        }
        expect(state.media?.uri == clipA.uri) { "playing ${state.media?.uri}" }
        expect(state.durationMs in 195_000..205_000) { "the clip is ${state.durationMs} ms long" }
        expect(state.muted) { "the sound is not muted" }
        until("the clip confirmed as played") { (app.confirmedUri == clipA.uri).takeIf { it } }
    }

    private fun playClock() {
        val before = engine.state.value.positionMs
        Thread.sleep(2_000)
        val after = engine.state.value.positionMs
        expect(after - before in 1_200..3_500) { "the clock moved ${after - before} ms in 2 seconds of playing" }
    }

    private fun playSeek() {
        onMain { app.controller.seekTo(100_000) }
        until("the position near 100 s") { engine.state.value.positionMs.takeIf { abs(it - 100_000) < 4_000 } }
        onMain { app.perform(PlayerAction.TogglePlay) }
        until("paused") { engine.state.value.takeIf { it.status == PlaybackStatus.Paused } }
        val held = engine.state.value.positionMs
        Thread.sleep(1_000)
        expect(abs(engine.state.value.positionMs - held) < 300) { "the position moved while paused: $held to ${engine.state.value.positionMs}" }
        onMain { app.perform(PlayerAction.TogglePlay) }
        until("playing again") { mute(); engine.state.value.takeIf { it.status == PlaybackStatus.Playing && it.positionMs > held + 400 } }
        onMain { engine.setSpeed(2f) }
        until("speed 2x") { engine.state.value.takeIf { abs(it.speed - 2f) < 0.01f } }
        onMain { engine.setSpeed(1f) }
        until("speed 1x") { engine.state.value.takeIf { abs(it.speed - 1f) < 0.01f } }
    }

    private fun audioTracks() {
        val state = until("the audio tracks") { engine.state.value.takeIf { it.audioTracks.size >= 2 } }
        val other = state.audioTracks.first { it.id != state.audioTrackId }
        onMain { app.player.onEvent(PlayerEvent.SelectAudioTrack(other.id)) }
        until("audio track ${other.id}") { engine.state.value.takeIf { it.audioTrackId == other.id } }
        onMain { app.player.onEvent(PlayerEvent.SelectAudioTrack(state.audioTrackId ?: state.audioTracks.first().id)) }
        until("the first audio track again") { engine.state.value.takeIf { it.audioTrackId != other.id } }
    }

    private fun subtitleTracks() {
        val state = until("the subtitle track") { engine.state.value.takeIf { it.subtitleTracks.isNotEmpty() } }
        val track = state.subtitleTracks.first()
        if (state.subtitleTrackId == track.id) {
            onMain { app.player.onEvent(PlayerEvent.SelectSubtitleTrack(null)) }
            until("no subtitles") { engine.state.value.takeIf { it.subtitleTrackId == null } }
        }
        onMain { app.player.onEvent(PlayerEvent.SelectSubtitleTrack(track.id)) }
        until("subtitle track ${track.id} shown") { mute(); engine.state.value.takeIf { it.subtitleTrackId == track.id } }
        onMain { app.player.onEvent(PlayerEvent.SelectSubtitleTrack(null)) }
        until("no subtitles again") { engine.state.value.takeIf { it.subtitleTrackId == null } }
    }

    /**
     * Only here, not on the desktops: AC-3 and E-AC-3 sound is what the app's own native library is for. It must load on this
     * device (a phone with 16 KB memory pages refuses a wrongly built one, KU-080), and both tracks must really be decoded:
     * a player that gives up on the sound still shows the picture and moves on.
     */
    private fun dolby() {
        val library = Class.forName("com.ks.utility.playbackengine.ffmpeg.FfmpegLibrary")
        val loaded = library.getMethod("isAvailable").invoke(library.getField("INSTANCE").get(null))
        expect(loaded == true) { "the app's AC-3 decoder library did not load" }
        startPlaying(listOf(clipDolby))
        val tracks = until("the two Dolby tracks") { engine.state.value.audioTracks.takeIf { it.size == 2 } }
        for (track in tracks) {
            onMain { app.player.onEvent(PlayerEvent.SelectAudioTrack(track.id)) }
            until("audio track ${track.name}") { engine.state.value.takeIf { it.audioTrackId == track.id } }
            val before = soundBuffers()
            until("sound from track ${track.name}") { mute(); soundBuffers().takeIf { it != before && it > 5 } }
        }
        onMain { app.closePlayer() }
        until("the home screen") { (app.screen == Screen.Home).takeIf { it } }
    }

    /** How many pieces of decoded (or passed on) sound the player has handed to the speaker since the track was chosen. */
    private fun soundBuffers(): Int {
        var count = 0
        onMain { count = engine.player.audioDecoderCounters?.let { it.ensureUpdated(); it.renderedOutputBufferCount } ?: 0 }
        return count
    }

    private fun playlist() {
        startPlaying(listOf(clipA, clipB))
        expect(app.playlist?.index == 0 && app.playlist?.hasNext == true && app.playlist?.hasPrevious == false) { "playlist at ${app.playlist?.index}" }
        onMain { app.next() }
        until("the second clip playing") { mute(); engine.state.value.takeIf { it.media?.uri == clipB.uri && it.status == PlaybackStatus.Playing } }
        expect(app.playlist?.index == 1 && app.playlist?.hasNext == false) { "playlist at ${app.playlist?.index} after next" }
        onMain { app.previous() }
        until("the first clip playing again") { mute(); engine.state.value.takeIf { it.media?.uri == clipA.uri && it.status == PlaybackStatus.Playing } }
        expect(app.playlist?.index == 0) { "playlist at ${app.playlist?.index} after previous" }
    }

    private fun resume() {
        onMain { app.closePlayer() }
        until("the home screen") { (app.screen == Screen.Home).takeIf { it } }
        // Opened before, so the app asks first; start over, then leave at 50 s (past 30 s, with more than 2 minutes of the 200 s left).
        startPlaying(listOf(clipA))
        onMain { app.controller.seekTo(LEFT_AT_MS) }
        until("the position near 50 s") { engine.state.value.positionMs.takeIf { abs(it - LEFT_AT_MS) < 4_000 } }
        Thread.sleep(1_000)
        onMain { app.closePlayer() }
        val saved = until("the saved position") { savedPosition(clipA.uri)?.takeIf { abs(it - LEFT_AT_MS) < 8_000 } }
        // The viewer picks it again: the question comes, then Resume continues where it was left.
        mute()
        onMain { app.open(clipA) }
        val question = until("the resume question") { app.player.state.value.resume }
        expect(abs(question.positionMs - saved) < 1_000) { "the question names ${question.positionMs}, saved was $saved" }
        until("paused for the question") { engine.state.value.takeIf { it.status == PlaybackStatus.Paused } }
        onMain { app.player.onEvent(PlayerEvent.Resume) }
        until("playing from the saved place") { mute(); engine.state.value.takeIf { it.status == PlaybackStatus.Playing && abs(it.positionMs - saved) < 6_000 } }
        onMain { app.closePlayer() }
        until("the home screen") { (app.screen == Screen.Home).takeIf { it } }
    }

    /** The saved position of [uri] in the resume plugin's list, read from the settings the plugin writes. */
    private fun savedPosition(uri: String): Long? {
        val count = prefs.getString("plugin.resume.pos.count", null)?.toIntOrNull() ?: return null
        for (i in 0 until count) {
            if (prefs.getString("plugin.resume.pos.$i.uri", null) == uri) return prefs.getString("plugin.resume.pos.$i.at", null)?.substringBefore(',')?.toLongOrNull()
        }
        return null
    }

    /**
     * U3: nothing clipped, overlapping or off the screen in Hindi (the longest labels), on the home screen and in Settings: the phone
     * upright and turned sideways, the TV at its one size; the player keeps playing through the turn.
     */
    private fun size() {
        onMain { app.chooseLanguage(LanguageChoice.Hindi) }
        until("Hindi") { (app.language == "hi").takeIf { it } }
        val sizes = if (tv) listOf("TV" to {}) else listOf("upright" to { device.setOrientationNatural() }, "sideways" to { device.setOrientationLandscape() })
        try {
            for ((name, set) in sizes) {
                set()
                device.waitForIdle()
                until("the $name home screen") { shows(SETTINGS_LABELS).takeIf { it } }
                audit("$name home")
                openSettings()
                audit("$name settings")
                closeSettings()
            }
            // The player follows the screen: it stays on screen and playing through the turn (upright -> sideways -> upright).
            if (!tv) {
                device.setOrientationNatural()
                device.waitForIdle()
            }
            startPlaying(listOf(clipA))
            if (!tv) for (turn in listOf({ device.setOrientationLandscape() }, { device.setOrientationNatural() })) {
                turn()
                device.waitForIdle()
                until("the clip playing after the turn") { mute(); engine.state.value.takeIf { it.status == PlaybackStatus.Playing } }
                expect(app.screen == Screen.Player) { "the player left the screen when the phone turned" }
            }
            onMain { app.closePlayer() }
            until("the home screen") { (app.screen == Screen.Home).takeIf { it } }
        } finally {
            device.setOrientationNatural()
            device.unfreezeRotation()
        }
        onMain { app.chooseLanguage(LanguageChoice.English) }
        until("English") { (app.language == "en").takeIf { it } }
    }

    private fun audit(what: String) {
        val (window, screen) = screenBoxes(roots(), device.displayWidth, device.displayHeight)
        val issues = LayoutAudit.audit(window, screen, tolerance = 2f, minSize = 8f)
        expect(issues.isEmpty()) { "$what: ${issues.take(6).joinToString("; ")}" }
    }

    // ---- Helpers ---------------------------------------------------------------------------------------------------

    /** Opens [items] and plays them from the start: when the app asks whether to resume, the answer is Start over. */
    private fun startPlaying(items: List<MediaRef>) {
        if (app.screen == Screen.Player) {
            onMain { app.closePlayer() }
            until("the home screen") { (app.screen == Screen.Home).takeIf { it } }
        }
        mute()
        onMain { app.openAll(items) }
        until("the player screen") { (app.screen == Screen.Player).takeIf { it } }
        until("playing, or the resume question") {
            mute()
            if (app.player.state.value.resume != null) true
            else engine.state.value.takeIf { it.status == PlaybackStatus.Playing && it.durationMs > 0 && it.media?.uri == items.first().uri }?.let { true }
        }
        if (app.player.state.value.resume != null) {
            onMain { app.player.onEvent(PlayerEvent.StartOver) }
            until("playing from the start") { mute(); engine.state.value.takeIf { it.status == PlaybackStatus.Playing && it.positionMs < 5_000 } }
        }
    }

    private fun mute() {
        if (!engine.state.value.muted) onMain { engine.setMuted(true) }
    }

    // ---- The screen ------------------------------------------------------------------------------------------------

    /** The TV's viewer has only the remote; the keys go in as the real D-pad's. */
    private val remote = TvRemote(
        roots = ::roots,
        press = { key ->
            val code = when (key) {
                Dpad.Up -> KeyEvent.KEYCODE_DPAD_UP
                Dpad.Down -> KeyEvent.KEYCODE_DPAD_DOWN
                Dpad.Left -> KeyEvent.KEYCODE_DPAD_LEFT
                Dpad.Right -> KeyEvent.KEYCODE_DPAD_RIGHT
                Dpad.Ok -> KeyEvent.KEYCODE_DPAD_CENTER
            }
            device.executeShellCommand("input dpad keyevent $code")
            Thread.sleep(150)
        },
        await = { what, ready -> until<Boolean>(what) { ready().takeIf { it } } },
    )

    private fun openSettings() {
        if (tv) remote.openSettings() else click { it in SETTINGS_LABELS }
        until("the settings dialog") { shows(LANGUAGE_LABELS).takeIf { it } }
    }

    private fun closeSettings() {
        if (tv) remote.closeSettings() else click { it in CLOSE_LABELS }
        until("the settings dialog gone") { (!shows(LANGUAGE_LABELS)).takeIf { it } }
    }

    private fun shows(labels: List<String>) = texts().any { it in labels }

    /** Opens the drop-down that shows [current] and picks [wanted] from its list, by touch (phone) or the D-pad (TV). */
    private fun choose(current: String, wanted: String) {
        if (tv) {
            remote.choose(current, wanted)
        } else {
            click { it == current }
            click { it == wanted }
        }
        until("the list closed") { (nodes().count { wanted in it.labels } <= 1).takeIf { it } }
    }

    /** Touches the first item with a label that [match]es, waiting for it to show. */
    private fun click(match: (String) -> Boolean) {
        val node = until("an item to touch") { nodes().firstOrNull { it.labels.any(match) } }
        device.click((node.left + node.right) / 2, (node.top + node.bottom) / 2)
        Thread.sleep(300)
    }

    private fun backgroundBrightness(): Float? {
        val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return null
        val c = bitmap.getPixel(6.coerceAtMost(bitmap.width - 1), bitmap.height / 2)
        return (0.299f * Color.red(c) + 0.587f * Color.green(c) + 0.114f * Color.blue(c)) / 255f
    }

    private companion object {
        const val LEFT_AT_MS = 50_000L
        val LATIN_IN_HINDI = listOf("JaiPlayer", "DEV", "English", "Hz", "kHz", "dB", "Old movie.mkv")
    }

    private fun <T> onMain(block: () -> T): T {
        var value: Result<T>? = null
        instrumentation.runOnMainSync { value = runCatching(block) }
        return value!!.getOrThrow()
    }

    /** The app's windows, as UiAutomator's dump shows them. */
    private fun roots(): List<ScreenNode> {
        // Android keeps what it read of the screen: on a real TV the focus then seems never to move.
        if (Build.VERSION.SDK_INT >= 34) instrumentation.uiAutomation.clearCache()
        val out = ByteArrayOutputStream()
        device.dumpWindowHierarchy(out)
        return readDump(out.toByteArray(), target.packageName)
    }

    private fun nodes(): List<ScreenNode> = roots().flatMap { it.all() }

    private fun texts(): List<String> = nodes().flatMap { it.labels }

    private fun hasDevanagari(text: String) = text.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.DEVANAGARI }

    private fun picture(step: String) {
        runCatching {
            val file = File(target.cacheDir, "selftest/jaiplayer-${step.replace(Regex("[^A-Za-z0-9._-]"), "_")}.png")
            file.parentFile?.mkdirs()
            val bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun expect(ok: Boolean, reason: () -> String) {
        if (!ok) error(reason())
    }

    /** Polls [check] until it gives a value; the state of the engine and the screen go into the message when it never does. */
    private fun <T : Any> until(what: String, timeoutMs: Long = 30_000, check: () -> T?): T {
        val end = System.nanoTime() + timeoutMs * 1_000_000
        while (true) {
            check()?.let { return it }
            if (System.nanoTime() > end) {
                val s = engine.state.value
                error("timed out waiting for $what (engine ${s.status} at ${s.positionMs} of ${s.durationMs}, error ${s.error}, screen ${app.screen}, language ${app.language})")
            }
            Thread.sleep(100)
        }
    }
}

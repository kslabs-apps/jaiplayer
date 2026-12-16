package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.FakeEngine
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.OpenProblem
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.utility.playbackengine.vlc.VlcLocation
import com.ks.utility.playbackengine.vlc.VlcPlayerEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import com.ks.jaiplayer.text
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * AST-031 (JP-032): the Windows checks must prove coverage, not just report PASS. The clip is made by the script itself and checked
 * by its SHA-256; JP-027 needs the same clip, playing, its position rising between two samples of the DEV state report; JP-019
 * knows the previous and the new build by ProductCode and version; a required case that did not run blocks the run (FAIL).
 * PowerShell does not run here, so the script's rules are mirrored by [judge] and its text is checked to hold them.
 */
class WindowsChecksCoverageTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "scripts/windows/jp-checks.ps1").exists() }
    private val script by lazy { File(root, "scripts/windows/jp-checks.ps1").text() }

    /** The script's JP-027 rule on its two samples (jp-checks.ps1, Case 'JP-027'): true, or why not. */
    private fun judge(first: StateReport.Playback?, second: StateReport.Playback?, firstProblem: String?, secondProblem: String?, name: String): Any = when {
        first == null || first.media != name || !first.playing || firstProblem != null -> "the clip $name never played"
        second == null -> "no second sample"
        second.media != name -> "wrong clip: ${second.media}, expected $name"
        secondProblem != null -> "a message is up: $secondProblem"
        !second.playing -> "stalled: not playing at the second sample"
        second.positionMs <= first.positionMs -> "stalled: the position went from ${first.positionMs} to ${second.positionMs} ms"
        else -> true
    }

    private class Host : PlatformHost {
        override val formFactor = FormFactor.Desktop
        override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
        override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
        override fun pickSubtitle(onPicked: (String) -> Unit) {}
        override fun exists(media: MediaRef) = true
        override fun location(media: MediaRef) = ""
    }

    private val clipUri = "file:///C:/Users/test/AppData/Local/Temp/jp-checks/${ClipFixture.NAME}"

    /** The app after a "can't play" message and a second launch with [uri]; what the report says at each step is sampled. */
    private fun secondLaunch(engine: FakeEngine, uri: String): JaiPlayerState {
        val app = JaiPlayerState(engine, Host(), MemorySettingsStore(), listOf("en"), emptyList(), scope = CoroutineScope(Dispatchers.Unconfined))
        app.openTimeoutMs = 100
        app.open(MediaRef("file:///C:/Temp/SHA256SUMS", "SHA256SUMS"))
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Ended, durationMs = 0, positionMs = 0)
        assertEquals(OpenProblem.CannotPlay, app.openProblem)
        app.open(MediaRef(uri, File(uri).name))
        return app
    }

    private fun sample(app: JaiPlayerState, engine: FakeEngine) = StateReport.playback(engine.state.value, app.confirmedUri)

    // issue: JP-032
    @Test fun theScriptMakesTheSameClipAsTheTestsByteForByteAndRefusesAnyOther() {
        val bytes = ClipFixture.bytes()
        assertEquals(2_081_032, bytes.size)
        assertEquals(ClipFixture.SHA256, ClipFixture.sha256(bytes))
        assertContains(script, "\$ClipSha256 = '${ClipFixture.SHA256}'")
        assertContains(script, "\$width = 64; \$height = 36; \$fps = 10; \$frames = 300")
        assertContains(script, "if (\$hash -ne \$ClipSha256) { throw")
        // A missing fixture is a FAIL, never a SKIP: the old "pass -Media" skip is gone.
        assertContains(script, "throw \"the clip given by -Media is missing")
        assertFalse(script.contains("Skip 'JP-027"), "JP-027 is never skipped")
    }

    // issue: JP-032
    @Test fun aSuccessfulSecondLaunchIsTheSameClipPlayingWithItsPositionRising() = runBlocking {
        val engine = FakeEngine()
        val app = secondLaunch(engine, clipUri)
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Playing, durationMs = 30_000, positionMs = 400)
        val first = sample(app, engine)
        engine.state.value = engine.state.value.copy(positionMs = 2_600)
        val second = sample(app, engine)
        assertEquals(ClipFixture.NAME, second.media)
        assertEquals(true, judge(first, second, app.openProblem?.name, app.openProblem?.name, ClipFixture.NAME))
        assertEquals(2_500, second.positionMs, "the position is reported in 500 ms steps")
    }

    // issue: JP-032
    @Test fun stalledPlaybackIsAFailureEvenOnThePlayerScreen() = runBlocking {
        val engine = FakeEngine()
        val app = secondLaunch(engine, clipUri)
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Playing, durationMs = 30_000, positionMs = 1_000)
        val first = sample(app, engine)
        delay(10)
        val stuck = sample(app, engine)
        assertTrue(judge(first, stuck, null, null, ClipFixture.NAME).toString().startsWith("stalled: the position"))
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Paused, positionMs = 3_000)
        assertEquals("stalled: not playing at the second sample", judge(first, sample(app, engine), null, null, ClipFixture.NAME))
        // Buffering with the Player screen up and no message, the old pass, is no evidence either.
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Idle, positionMs = 0, buffering = true)
        assertTrue(judge(sample(app, engine), sample(app, engine), null, null, ClipFixture.NAME).toString().contains("never played"))
    }

    // issue: JP-032
    @Test fun aWrongClipIsAFailure() = runBlocking {
        val engine = FakeEngine()
        val app = secondLaunch(engine, "file:///C:/Videos/other.mkv")
        engine.state.value = engine.state.value.copy(status = PlaybackStatus.Playing, durationMs = 30_000, positionMs = 500)
        val first = sample(app, engine)
        engine.state.value = engine.state.value.copy(positionMs = 3_000)
        assertTrue(judge(first, sample(app, engine), null, null, ClipFixture.NAME).toString().contains("never played"))
        // The right clip first, then something else plays: the wrong clip is named.
        val right = StateReport.Playback(ClipFixture.NAME, true, 500, 30_000, true)
        assertEquals("wrong clip: other.mkv, expected ${ClipFixture.NAME}", judge(right, sample(app, engine), null, null, ClipFixture.NAME))
    }

    // issue: JP-032
    @Test fun theScriptHoldsTheJudgesRulesAndTheReportCarriesWhatTheyRead() {
        for (rule in listOf(
            "\$s.playing -eq \$true -and \$s.media -eq \$name",
            "if (\$second.media -ne \$name) { return \"wrong clip",
            "if (\$second.playing -ne \$true) { return \"stalled",
            "if ([long]\$second.positionMs -le [long]\$first.positionMs) { return \"stalled",
        )) assertContains(script, rule)
        val json = StateReport.json("Player", null, "", "jp-clip.avi", false, 900, 675, StateReport.Playback("jp-clip.avi", true, 1_500, 30_000, true), "1.16.2-dev+abc1234")
        for (key in listOf("\"media\":\"jp-clip.avi\"", "\"playing\":true", "\"positionMs\":1500", "\"durationMs\":30000", "\"confirmed\":true", "\"version\":\"1.16.2-dev+abc1234\"")) {
            assertContains(json, key)
        }
    }

    // issue: JP-032
    @Test fun upgradesKnowThePreviousAndTheNewBuildAndAMissingCaseBlocksTheRun() {
        // Each build by ProductCode and version from its .msi; the previous one verified before, the new one after.
        assertContains(script, "\$older = MsiInfo")
        assertContains(script, "\$ok = IsInstalled \$older")
        assertContains(script, "the previous build \$(\$previous.Code) is still installed")
        assertContains(script, "return (IsInstalled \$new)")
        assertContains(script, "the app reports version \$(\$s.version), expected \$(\$new.Version)")
        // Fresh install, upgrade and partial runs are told apart: every required case is Need-ed and marked by Case.
        assertContains(script, "Log \"RUN  kind=\$kind")
        for (case in listOf("Need \"JP-019 \$kind\"", "Need 'launch'", "Need 'JP-026'", "Need 'JP-025'", "Need 'JP-027'")) assertContains(script, case)
        for (case in listOf("Case \"JP-019 fresh\"", "Case \"JP-019 upgrade\"", "Case 'launch'", "Case 'JP-026'", "Case 'JP-025'", "Case 'JP-027'")) assertContains(script, case)
        assertContains(script, "Log \"BLOCKED  \$case")
        // Blocked cases are counted in both endings, so a crash or a partial run can never PASS.
        assertEquals(2, Regex("Close-Coverage\\s*\\n?\\s*}|Close-Coverage }").findAll(script).count())
        // Only DEV builds are ever removed.
        assertContains(script, "\$_.DisplayName -like '*JaiPlayer DEV*'")
    }

    /** With the libVLC the app bundles (`./gradlew :desktop:mac:bundleVlc`, or JAIPLAYER_TEST_VLC), the clip really plays; skipped without it. */
    @Test fun theClipPlaysInTheBundledLibVlcWithItsPositionRising(): Unit = runBlocking {
        val vlc = System.getenv("JAIPLAYER_TEST_VLC")?.let(::File) ?: File(root, "desktop/mac/build/vlc-resources/common/vlc")
        if (!File(vlc, "lib").isDirectory) return@runBlocking
        val clip = File.createTempFile("jp-clip", ".avi").apply { writeBytes(ClipFixture.bytes()); deleteOnExit() }
        val engine = VlcPlayerEngine.create(listOf(VlcLocation(File(vlc, "lib"), File(vlc, "plugins"))), listOf("--avcodec-hw=none", "--aout=dummy"))
        try {
            engine.open(MediaRef(clip.toURI().toString(), clip.name))
            val first = withTimeout(15_000) { engine.state.first { it.isPlaying && it.positionMs > 0 } }
            delay(1_500)
            val second = engine.state.value
            assertTrue(second.isPlaying && second.positionMs > first.positionMs, "the position rises: ${first.positionMs} then ${second.positionMs}")
            assertTrue(second.durationMs in 29_000..31_000, "30 s long: ${second.durationMs}")
        } finally {
            engine.release()
        }
    }
}

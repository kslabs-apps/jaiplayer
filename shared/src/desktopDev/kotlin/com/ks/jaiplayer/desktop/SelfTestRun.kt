package com.ks.jaiplayer.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.ks.jaiplayer.settings.SettingsStore
import com.ks.utility.playbackengine.desktop.mediaRefOf
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.selftest.SelfTestEnvironment
import com.ks.utility.selftest.SelfTestResult
import com.ks.utility.selftest.SelfTestSandbox
import kotlinx.coroutines.withTimeout
import java.awt.Frame
import java.io.File
import java.nio.file.Files
import java.util.Properties

private const val APP_ID = "ks-jaiplayer"

/** What the run puts in its folder: two copies of the generated clip, and the settings of an earlier release. */
internal class SelfTestFiles(val clipA: MediaRef, val clipB: MediaRef, val settingsFile: File, val earlierMovieUri: String) {
    companion object {
        fun write(box: SelfTestSandbox): SelfTestFiles {
            fun resource(name: String) = SelfTestFiles::class.java.getResourceAsStream("/selftest/$name") ?: error("the DEV build has no selftest/$name")
            fun place(name: String): File = box.resolve(name).also { Files.createDirectories(it.parent) }.toFile()
            // The clip: H.264, two silent audio tracks, an embedded subtitle track, 200 seconds (scripts/make-selftest-clip.sh).
            val a = place("media/Self test A.mkv")
            val b = place("media/Self test B.mkv")
            resource("selftest-clip.mkv").use { Files.copy(it, a.toPath()) }
            resource("selftest-clip.mkv").use { Files.copy(it, b.toPath()) }
            // The settings an earlier release left: the app starts on them, so its real start is the upgrade.
            val settings = place("settings/settings.properties")
            resource("previous-release.properties").use { Files.copy(it, settings.toPath()) }
            val earlier = Properties().also { p -> settings.reader(Charsets.UTF_8).use(p::load) }.getProperty("plugin.resume.pos.0.uri") ?: error("the earlier release's settings hold no resume position")
            return SelfTestFiles(mediaRefOf(a), mediaRefOf(b), settings, earlier)
        }
    }
}

/**
 * One self-test run: a temporary folder (the clip, the settings, the plugins folder), the flows of [SelfTestFlows] against the
 * real window, one result line, and the exit code (0 PASS, 1 FAIL). The window is never focusable; on macOS it is below
 * every ordinary window from its first moment on screen (decision D55, [BehindEverything]).
 */
internal class SelfTestRun private constructor(
    private val env: SelfTestEnvironment,
    private val result: SelfTestResult,
    private val box: SelfTestSandbox,
    private val files: SelfTestFiles,
) : SelfTestHooks {
    override val settings: SettingsStore = FileSettingsStore(files.settingsFile)

    override val pluginsFolder: File = box.resolve("plugins").toFile()

    override suspend fun beforeShow(window: Frame) = BehindEverything.keep(window)

    @Composable
    override fun Drive(scene: SelfTestScene) {
        LaunchedEffect(Unit) { run(scene) }
    }

    private suspend fun run(scene: SelfTestScene) {
        val out = env.out?.let(::File)
        var current = "start"
        var failure: Pair<String, String>? = null
        val ui = UiTree(scene.window)
        try {
            // A little before the runner's own limit and its grace, so this run reports its own FAIL line.
            withTimeout((env.timeoutMillis - 15_000).coerceAtLeast(30_000)) {
                scene.window.toBack()
                val flows = SelfTestFlows(scene, files, settings)
                flows.untilShown()
                for ((id, flow) in flows.steps) {
                    current = id
                    result.progress(id)
                    flow()
                    result.step(id)
                }
            }
        } catch (e: Throwable) {
            failure = current to (e.message ?: e.toString())
        }
        val shot = failure?.let { picture(ui, env.shots, it.first) }
        // The folder can only go once the engine has let go of the clip.
        try {
            scene.release()
        } catch (e: Throwable) {
            if (failure == null) failure = "teardown" to "the app did not release its files: ${e.message ?: e}"
        }
        try {
            box.close()
        } catch (e: Exception) {
            if (failure == null) failure = "teardown" to "the run's folder was not removed: ${e.message ?: e}"
        }
        val code = if (failure == null) {
            result.pass(out)
            0
        } else {
            result.fail(failure.first, failure.second, out, shot)
            1
        }
        Runtime.getRuntime().exit(code)
    }

    /** A picture of the window for a failure; null when none could be made (the line then has no `shot`). */
    private fun picture(ui: UiTree, folder: String?, step: String): String? {
        if (folder == null) return null
        return runCatching {
            val bytes = ui.picture() ?: return null
            val file = File(folder, "jaiplayer-${step.replace(Regex("[^A-Za-z0-9._-]"), "_")}.png")
            file.parentFile.mkdirs()
            file.writeBytes(bytes)
            file.absolutePath
        }.getOrNull()
    }

    companion object {
        fun create(env: SelfTestEnvironment): SelfTestRun {
            val result = SelfTestResult(APP_ID, SelfTestResult.platform(), desktopAppVersion())
            val box = SelfTestSandbox.create("ks-selftest-jaiplayer-")
            try {
                return SelfTestRun(env, result, box, SelfTestFiles.write(box))
            } catch (e: Exception) {
                runCatching { box.close() }
                throw e
            }
        }
    }
}

package com.ks.jaiplayer.plugins.resume

import com.ks.jaiplayer.resources.common_resume
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.plugin.JaiPlugin
import com.ks.jaiplayer.plugin.PluginContext
import kotlin.time.Clock

/**
 * Built-in plugin: keeps where each file was left (long files only, not near the end); the player
 * screen asks whether to resume when it is opened again.
 *
 * [onChanged] gets the list of unfinished files each time it changes; the Google TV app shows
 * it on the home screen's Continue watching row.
 */
class ResumePlugin(
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val onChanged: (List<ResumeEntry>) -> Unit = {},
) : JaiPlugin {
    override val id = "resume"
    override val name = "Resume"
    override val nameResource get() = Res.string.common_resume

    override fun install(context: PluginContext) {
        val store = ResumePositions(context.settings)
        onChanged(store.load())
        context.resumeFrom { uri -> store.get(uri)?.let { it.positionMs to it.durationMs } }
        context.onProgress { uri, title, positionMs, durationMs ->
            onChanged(store.record(uri, title, positionMs, durationMs, now()))
        }
    }
}

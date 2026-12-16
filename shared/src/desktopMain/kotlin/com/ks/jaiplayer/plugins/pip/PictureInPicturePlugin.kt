package com.ks.jaiplayer.plugins.pip

import androidx.compose.runtime.Composable
import androidx.compose.ui.input.key.Key
import com.ks.jaiplayer.plugin.ControlSlot
import com.ks.jaiplayer.plugin.JaiPlugin
import com.ks.jaiplayer.plugin.MenuEntry
import com.ks.jaiplayer.plugin.MenuGroup
import com.ks.jaiplayer.plugin.PluginContext
import com.ks.utility.playbackengine.player.PlayerEngine
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.player_exit_picture_in_picture
import com.ks.jaiplayer.resources.player_picture_in_picture
import com.ks.utility.playbackui.ui.PlayerControlButton
import com.ks.jaiplayer.ui.JaiIcons
import com.ks.utility.playbackengine.vlc.PictureInPicture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Picture-in-Picture on the desktop (specs/plugins.md): a button in the player bar, Playback ›
 * Picture in picture and the I key. Installs nothing where the system does not offer it.
 */
class PictureInPicturePlugin(private val pip: PictureInPicture) : JaiPlugin {
    override val id = "picture-in-picture"
    override val name = "Picture in picture"
    override val nameResource get() = Res.string.player_picture_in_picture

    override fun install(context: PluginContext) {
        if (!pip.supported) return
        val engine = context.engine
        pip.onCommand = { command -> handle(engine, command) }
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            engine.state.collect { pip.playback(it.positionMs, it.durationMs, it.isPlaying, it.speed) }
        }
        context.addControl(ControlSlot.End) { state ->
            if (state.hasVideo) PlayerControlButton(JaiIcons.PictureInPicture, label(), pip::toggle)
        }
        context.addMenuEntry(MenuGroup.Playback, MenuEntry(
            label = { label() },
            enabled = { it.inPlayer && it.playback.hasVideo },
            onClick = pip::toggle,
        ))
        context.addKeyBinding(Key.I) { if (engine.state.value.hasVideo) pip.toggle() }
    }

    @Composable
    private fun label() = stringResource(if (pip.active) Res.string.player_exit_picture_in_picture else Res.string.player_picture_in_picture)

    internal companion object {
        fun handle(engine: PlayerEngine, command: PictureInPicture.Command) = when (command) {
            PictureInPicture.Command.Play -> engine.play()
            PictureInPicture.Command.Pause -> engine.pause()
            is PictureInPicture.Command.SkipBy -> {
                val s = engine.state.value
                val target = s.positionMs + (command.seconds * 1000).toLong()
                engine.seekTo(if (s.durationMs > 0) target.coerceIn(0, s.durationMs) else target.coerceAtLeast(0))
            }
        }
    }
}

package com.ks.jaiplayer.plugins.tracks

import com.ks.jaiplayer.resources.settings_plugin_tracks
import androidx.compose.ui.input.key.Key
import com.ks.utility.playbackengine.player.PlayerEngine
import com.ks.jaiplayer.plugin.JaiPlugin
import com.ks.jaiplayer.plugin.MenuEntry
import com.ks.jaiplayer.plugin.MenuGroup
import com.ks.jaiplayer.plugin.PluginContext
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.player_audio
import com.ks.jaiplayer.resources.player_subtitle_add
import com.ks.jaiplayer.resources.player_subtitles
import org.jetbrains.compose.resources.stringResource

/**
 * Built-in plugin: the menu bar's subtitle and audio entries, and the key A for the next audio
 * track. The lists themselves are the player screen's.
 */
class TracksPlugin : JaiPlugin {
    override val id = "tracks"
    override val name = "Subtitles and audio tracks"
    override val nameResource get() = Res.string.settings_plugin_tracks

    override fun install(context: PluginContext) {
        val engine = context.engine
        val pickSubtitle = { context.host.pickSubtitle(engine::addSubtitle) }
        context.addKeyBinding(Key.A) { nextAudio(engine) }
        context.addMenuEntry(MenuGroup.File, MenuEntry(
            label = { stringResource(Res.string.player_subtitle_add) },
            enabled = { it.inPlayer },
            onClick = pickSubtitle,
        ))
        context.addMenuEntry(MenuGroup.Playback, MenuEntry(
            label = { stringResource(Res.string.player_subtitles) },
            enabled = { it.inPlayer },
            onClick = { nextSubtitle(engine) },
        ))
        context.addMenuEntry(MenuGroup.Playback, MenuEntry(
            label = { stringResource(Res.string.player_audio) },
            enabled = { it.inPlayer && it.playback.audioTracks.size > 1 },
            onClick = { nextAudio(engine) },
        ))
    }

    companion object {
        /** Cycles: off → first track → … → last track → off. */
        fun nextSubtitle(engine: PlayerEngine) {
            val s = engine.state.value
            if (s.subtitleTracks.isEmpty()) return
            val i = s.subtitleTracks.indexOfFirst { it.id == s.subtitleTrackId }
            engine.selectSubtitleTrack(if (i == s.subtitleTracks.lastIndex) null else s.subtitleTracks[i + 1].id)
        }

        /** Cycles through the audio tracks; does nothing with fewer than two. */
        fun nextAudio(engine: PlayerEngine) {
            val s = engine.state.value
            if (s.audioTracks.size < 2) return
            val i = s.audioTracks.indexOfFirst { it.id == s.audioTrackId }
            engine.selectAudioTrack(s.audioTracks[(i + 1) % s.audioTracks.size].id)
        }
    }
}

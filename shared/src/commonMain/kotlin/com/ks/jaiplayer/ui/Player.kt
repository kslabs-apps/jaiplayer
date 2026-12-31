package com.ks.jaiplayer.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.menu_keep_on_top
import com.ks.jaiplayer.resources.player_picture_in_picture
import com.ks.jaiplayer.resources.player_snapshot_failed_folder
import com.ks.jaiplayer.resources.player_snapshot_failed_generic
import com.ks.jaiplayer.resources.player_snapshot_failed_not_playing
import com.ks.jaiplayer.resources.player_snapshot_saved
import com.ks.jaiplayer.resources.settings_off
import com.ks.jaiplayer.resources.settings_on
import com.ks.utility.playbackui.ui.PlayerControlButton
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Clock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.decodeToImageBitmap
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ks.utility.playbackengine.ui.VideoSurface
import com.ks.utility.playbackui.PlayerConfig
import com.ks.utility.playbackui.PlayerEvent
import com.ks.utility.playbackui.PlayerFormFactor
import com.ks.utility.playbackui.PlayerSlots
import com.ks.utility.playbackui.PlayerTheme
import com.ks.utility.playbackui.BrightnessControl as ScreenBrightness
import com.ks.utility.playbackui.ui.PlayerScreen

/**
 * The player: ks-utility's shared screen (playback-ui) with JaiPlayer's own things in its places —
 * the plugins' buttons, dropped files, the file picker for subtitles and full screen.
 */
@Composable
fun Player(app: JaiPlayerState) {
    val state by app.player.state.collectAsState()
    val host = app.host
    val brightness = host.brightness
    // Phone: the player turns (the setting, the Rotate and Lock buttons, Back from full screen). A song keeps its cover.
    val isSongNow = state.episodes?.current?.song != null
    val turning = host.rememberRotation(video = !isSongNow)
    val activeEngine = if (app.engine is EngineShell) {
        val resolved by app.engine.resolvedEngine.collectAsState()
        resolved ?: app.engine
    } else {
        app.engine
    }
    val caps = remember(activeEngine) { activeEngine.capabilities() }
    Box(Modifier.fillMaxSize()) {
        PlayerScreen(
            state = state,
            onEvent = { event -> if (turning?.handle(event) != true) app.onPlayerEvent(event) },
            config = PlayerConfig(
                formFactor = when (host.formFactor) {
                    FormFactor.Desktop -> PlayerFormFactor.Desktop
                    FormFactor.Phone -> PlayerFormFactor.Phone
                    FormFactor.Tv -> PlayerFormFactor.Tv
                },
                episodeMenu = state.episodes != null,
                addSubtitle = true,
                fullScreenButton = host.formFactor == FormFactor.Desktop,
                fullScreen = app.fullScreen,
                subtitleLanguages = listOf(app.language, "en").distinct(),
                inPictureInPicture = host.inPictureInPicture,
                reduceMotion = host.reduceMotion,
                titleBarInset = host.titleBarInsetDp.dp,
                rotation = turning?.state?.takeIf { !isSongNow },
                delayControls = caps.supportsDelays,
                frameStepControls = caps.supportsFrameStep,
                snapshotControls = caps.supportsSnapshot,
                brightness = brightness?.let {
                    object : ScreenBrightness {
                        override fun current() = it.current()
                        override fun set(level: Float) = it.set(level)
                    }
                },
            ),
            slots = PlayerSlots(
                video = { modifier, fill -> VideoSurface(activeEngine, modifier, fill = fill) },
                extras = { ui ->
                    if (host.canEnterPictureInPicture && ui.playback.hasVideo && !host.inPictureInPicture) {
                        PlayerControlButton(
                            JaiIcons.PictureInPicture,
                            stringResource(Res.string.player_picture_in_picture),
                            host::enterPictureInPicture,
                        )
                    }
                    val keepOnTop = host.keepOnTop
                    if (keepOnTop != null && !host.inPictureInPicture) {
                        val stateWord = stringResource(if (keepOnTop.isOn) Res.string.settings_on else Res.string.settings_off)
                        val label = "${stringResource(Res.string.menu_keep_on_top)} · $stateWord"
                        PlayerControlButton(JaiIcons.Pin, label, keepOnTop::toggle)
                    }
                    if (!host.inPictureInPicture) {
                        app.plugins.controls.sortedBy { it.first }.forEach { (_, content) -> content(ui.playback) }
                    }
                },
                artwork = { episode, modifier ->
                    val bytes = app.songTags[episode.id]?.art
                    val picture = remember(bytes) { bytes?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() } }
                    if (picture != null) Image(picture, null, modifier, contentScale = ContentScale.Crop)
                },
                modifier = Modifier.mediaDropTarget { files -> app.openAll(files) },
                onKey = { key ->
                    val action = app.plugins.keyAction(key)
                    action?.invoke()
                    action != null
                },
            ),
            // The app's colours; the type and sizes are the screen's, as the approved mockups draw them.
            theme = PlayerTheme(colors = MaterialTheme.colorScheme),
        )
        if (!host.inPictureInPicture) app.snapshotNotice?.let { notice ->
            LaunchedEffect(notice) {
                delay(3_500)
                if (app.snapshotNotice == notice) app.snapshotNotice = null
            }
            val text = if (notice.saved) {
                stringResource(Res.string.player_snapshot_saved, notice.detail)
            } else {
                when (notice.detail) {
                    SnapshotFailure.Folder.name -> stringResource(Res.string.player_snapshot_failed_folder)
                    SnapshotFailure.NotPlaying.name -> stringResource(Res.string.player_snapshot_failed_not_playing)
                    else -> stringResource(Res.string.player_snapshot_failed_generic)
                }
            }
            Surface(
                Modifier.align(Alignment.TopCenter).padding(top = (host.titleBarInsetDp + 52).dp),
                shape = RoundedCornerShape(16.dp),
                color = if (notice.saved) Color(0xD912161C) else Color(0xD97F1D1D),
            ) {
                Text(text, Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = Color.White, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Every event goes to the screen's state holder; closing, full screen, timing persistence, snapshot and picker are the app's. */
internal fun JaiPlayerState.onPlayerEvent(event: PlayerEvent) {
    player.onEvent(event)
    when (event) {
        PlayerEvent.Close -> closePlayer()
        PlayerEvent.ToggleFullScreen -> fullScreen = !fullScreen
        PlayerEvent.AddSubtitle -> host.pickSubtitle(engine::addSubtitle)
        is PlayerEvent.SetSubtitleDelay, is PlayerEvent.SetAudioDelay -> {
            val s = engine.state.value
            val uri = s.media?.uri
            if (!uri.isNullOrBlank()) {
                timingStore.set(uri, s.subtitleDelayMs, s.audioDelayMs, Clock.System.now().toEpochMilliseconds())
            }
        }
        PlayerEvent.SaveSnapshot -> host.saveSnapshot(engine) { ok, detail ->
            snapshotNotice = SnapshotNotice(ok, detail)
        }
        is PlayerEvent.SelectSound,
        is PlayerEvent.SetBass,
        is PlayerEvent.SetDialogue,
        PlayerEvent.ResetEqualizer,
        is PlayerEvent.SetBand -> syncSoundSettingsFromPlayer()
        else -> Unit
    }
}

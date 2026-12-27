package com.ks.jaiplayer.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.menu_keep_on_top
import org.jetbrains.compose.resources.stringResource
import androidx.compose.foundation.Image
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
            brightness = brightness?.let {
                object : ScreenBrightness {
                    override fun current() = it.current()
                    override fun set(level: Float) = it.set(level)
                }
            },
        ),
        slots = PlayerSlots(
            video = { modifier, fill -> VideoSurface(app.engine, modifier, fill = fill) },
            extras = { ui ->
                val keepOnTop = host.keepOnTop
                if (keepOnTop != null) {
                    val label = stringResource(Res.string.menu_keep_on_top)
                    IconButton(onClick = keepOnTop::toggle) {
                        Icon(
                            JaiIcons.Pin,
                            contentDescription = label,
                            tint = if (keepOnTop.isOn) MaterialTheme.colorScheme.primary else Color.White,
                        )
                    }
                }
                app.plugins.controls.sortedBy { it.first }.forEach { (_, content) -> content(ui.playback) }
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
}

/** Every event goes to the screen's state holder; closing, full screen and the picker are the app's. */
internal fun JaiPlayerState.onPlayerEvent(event: PlayerEvent) {
    player.onEvent(event)
    when (event) {
        PlayerEvent.Close -> closePlayer()
        PlayerEvent.ToggleFullScreen -> fullScreen = !fullScreen
        PlayerEvent.AddSubtitle -> host.pickSubtitle(engine::addSubtitle)
        else -> Unit
    }
}

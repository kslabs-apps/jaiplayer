package com.ks.jaiplayer.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlayerEngine
import org.jetbrains.compose.resources.StringResource

/** Which kind of device the interface is laid out for. */
enum class FormFactor { Desktop, Phone, Tv }

/** What the shared interface needs from the platform it runs on. */
interface PlatformHost {
    val formFactor: FormFactor

    /** A DEV build, installed next to production (KS-Suite "DEV and PROD side by side"): its title says DEV. */
    val isDev: Boolean get() = false

    /** Shows the platform's file picker for video and audio; calls [onPicked] if a file is chosen. */
    fun pickMedia(onPicked: (MediaRef) -> Unit)

    /**
     * Lets the user choose a folder (a series, a season) and returns its video and audio files,
     * subfolders included, in natural name order ([com.ks.jaiplayer.player.naturalNameOrder]).
     */
    fun pickFolder(onPicked: (List<MediaRef>) -> Unit)

    /** Shows the file picker for subtitle files; calls [onPicked] with the file's URI. */
    fun pickSubtitle(onPicked: (String) -> Unit)

    /** Whether the file is still there (recent files that were moved or deleted are greyed out). */
    fun exists(media: MediaRef): Boolean

    /** A short form of where the file is, shown under its name in the recent list. */
    fun location(media: MediaRef): String

    /** Reads a song's title, artist, album and cover; null where the platform cannot (the player then shows the file name). */
    val tags: com.ks.jaiplayer.player.TagReader? get() = null

    /** The device's media library, browsed in the app instead of a picker (the Google TV app); null elsewhere. */
    val library: MediaLibrary? get() = null

    /** True while the video plays in a picture-in-picture window (phone): the app's own controls hide. */
    val inPictureInPicture: Boolean get() = false

    /** True where the platform can enter picture-in-picture directly from a player control (Android phone). */
    val canEnterPictureInPicture: Boolean get() = false

    /** Enters picture-in-picture mode when [canEnterPictureInPicture] is true; no-op elsewhere. */
    fun enterPictureInPicture() {}

    /**
     * TV only: whether surround audio (Dolby / DTS) should be decoded to PCM so Night mode and
     * Clear dialogue work instead of passing through encoded to a soundbar or receiver.
     * Defaults to `true`; backed by [com.ks.jaiplayer.settings.SoundSettingsStore.TV_PREFER_EFFECTS_KEY]
     * and ready for `ks-core v0.42.0`.
     */
    val tvPreferEffectsOverPassthrough: Boolean get() = true

    /** Called on TV when the viewer changes the PCM vs passthrough preference in Settings. */
    fun onTvAudioOutputChanged(preferEffects: Boolean) {}

    /** The system's Reduce Motion (or animations off) setting: the interface then avoids fades. */
    val reduceMotion: Boolean get() = false

    /** Height of a title bar drawn over the content (macOS transparent title bar), kept free at the top; 0 elsewhere. */
    val titleBarInsetDp: Int get() = 0

    /** The screen's brightness for the player (the phone's left-side swipe); null where it cannot be set. */
    val brightness: BrightnessControl? get() = null

    /**
     * The phone's player turns with the phone (Settings, Playback, Screen rotation): holds the
     * orientation for as long as the player is shown and gives the state for ks-utility's player.
     * [video] is false for a song, which has no picture to turn. Null where the player does not
     * turn (desktop and TV). Called while the player is composed.
     */
    @Composable
    fun rememberRotation(video: Boolean): PhoneRotation? = null

    /** The choice for [rememberRotation] (Settings, Playback, Screen rotation); null where the player does not turn. */
    val screenRotation: com.ks.jaiplayer.settings.ScreenRotationSetting? get() = null

    /** The plugins and their switches (desktop, where plugins can be added as jars); null elsewhere. */
    val plugins: PluginManager? get() = null

    /**
     * The system's colour scheme, light or [dark], for the screens outside the player (Material You
     * on the phone, Android 12+, while its switch is on); null keeps the app's own colours. Read
     * during composition, so a snapshot state behind it re-themes the app when it changes.
     */
    fun systemColors(dark: Boolean): androidx.compose.material3.ColorScheme? = null

    /** The theme choice (Settings, Appearance, Theme); the default offers none and stays dark. */
    val theme: com.ks.jaiplayer.settings.ThemeSetting get() = com.ks.jaiplayer.settings.DarkOnlyTheme

    /** Switches that only make sense on this platform, shown under "This device" in Settings. */
    val deviceSettings: List<DeviceSetting> get() = emptyList()

    /** Desktop "Keep window on top" toggle (J5 / C5); null on Phone and TV. */
    val keepOnTop: KeepOnTopControl? get() = null

    /**
     * Saves the current video frame to local disk (J4 / C4); calls [onResult] on the UI thread with
     * `saved = true` and the saved file name ONLY once verified on disk, or `saved = false` and a
     * plain-language [SnapshotFailure] key (raw engine errors stay in the log).
     */
    fun saveSnapshot(engine: PlayerEngine, onResult: (saved: Boolean, detail: String) -> Unit) {
        onResult(false, SnapshotFailure.NotPlaying.name)
    }
}

/** User-facing plain categories for snapshot failures (mapped to EN/HI sentences in `Player.kt`). */
enum class SnapshotFailure { Folder, NotPlaying, Generic }

/** Desktop "Keep window on top" toggle (J5 / C5), surfaced in View menu and More. */
interface KeepOnTopControl {
    val isOn: Boolean
    fun toggle()
}

/** The phone player's rotation as the shared player uses it: the state, and the events it takes. */
interface PhoneRotation {
    val state: com.ks.utility.playbackui.rotation.PlayerRotation

    /** True when [event] was a turn (Rotate, lock, Full screen, or Back from a sideways screen that was upright before): nothing more to do. */
    fun handle(event: com.ks.utility.playbackui.PlayerEvent): Boolean
}

/** Sets the brightness of the app's window only, 0 to 1; [reset] gives it back to the system setting. */
interface BrightnessControl {
    fun current(): Float
    fun set(level: Float)
    fun reset()
}

/** One plugin as Settings shows it. [file] is the jar of an added plugin; [problem] why it cannot load. */
class PluginInfo(
    val id: String,
    val name: String,
    val file: String?,
    val problem: PluginProblem?,
    /** The name in the language files (a built-in plugin); null shows [name] (an added jar). */
    val nameResource: StringResource? = null,
)

enum class PluginProblem { WrongVersion, Unreadable }

/** Lists the plugins and turns them on or off; changes apply the next time the app starts. */
interface PluginManager {
    val plugins: List<PluginInfo>
    fun isOn(id: String): Boolean
    fun set(id: String, on: Boolean)
    /** Opens the folder added plugins go in. */
    fun openFolder()
}

/** An on/off setting of one platform (frame-rate matching on TV, background audio on the phone). */
class DeviceSetting(
    val label: StringResource,
    val description: StringResource,
    val isOn: () -> Boolean,
    val set: (Boolean) -> Unit,
)

/** Lets files be dropped on the element (desktop); no effect where there is no drag and drop. */
expect fun Modifier.mediaDropTarget(onDrop: (List<MediaRef>) -> Unit): Modifier

/** Shows [content] with interface text in [language] (`en` or `hi`). */
@Composable
expect fun ProvideLanguage(language: String, content: @Composable () -> Unit)

package com.ks.jaiplayer.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.jaiplayer.player.PlayerController
import com.ks.utility.playbackengine.player.PlayerEngine
import com.ks.jaiplayer.player.Playlist
import com.ks.jaiplayer.plugin.JaiPlugin
import com.ks.jaiplayer.plugin.PluginContext
import com.ks.jaiplayer.plugin.PluginRegistry
import com.ks.jaiplayer.plugin.PrefixedSettings
import com.ks.jaiplayer.settings.IssueLedger
import com.ks.jaiplayer.settings.LedgerEvent
import com.ks.jaiplayer.settings.LanguageChoice
import com.ks.jaiplayer.settings.SettingsStore
import com.ks.jaiplayer.settings.SoundSettingsStore
import com.ks.jaiplayer.settings.TimingStore
import com.ks.utility.playbackengine.audio.AudioPreset
import com.ks.utility.playbackengine.audio.AudioSettings
import com.ks.utility.playbackengine.audio.AudioSupport
import com.ks.utility.playbackengine.audio.BAND_HZ
import com.ks.utility.playbackengine.audio.CONTROL_MAX
import com.ks.utility.playbackengine.audio.MediaKind
import com.ks.utility.playbackengine.audio.automaticPreset
import com.ks.utility.playbackui.SoundMode
import com.ks.utility.playbackui.SoundSettings
import kotlin.time.Clock
import com.ks.jaiplayer.player.PlayerAction
import com.ks.utility.playbackui.EpisodeList
import com.ks.utility.playbackui.EpisodeNavigator
import com.ks.jaiplayer.player.episodeListOf
import com.ks.utility.playbackui.PlaybackMarks
import com.ks.utility.playbackui.PlayerEvent
import com.ks.utility.playbackui.PlayerStateHolder
import com.ks.utility.playbackui.ProgressListener
import com.ks.utility.playbackui.marksFromChapters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.ks.utility.playbackengine.player.PlayerError
import com.ks.utility.playbackengine.player.PlaybackState
import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.jaiplayer.player.SongTags
import com.ks.jaiplayer.player.PrivateLinks
import com.ks.jaiplayer.player.FolderScan
import com.ks.jaiplayer.player.isSong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.ks.jaiplayer.settings.languageChoice
import com.ks.jaiplayer.settings.resolveLanguage
import com.ks.jaiplayer.settings.setLanguageChoice
import com.ks.utility.appupdate.ui.AppUpdates

enum class Screen { Home, Player }

/** The state of the whole app, the same on every platform. */
/** A file that could not be opened (JP-025). */
/** Why nothing opened. FolderEmpty and FolderUnreadable: a picked folder held no media, or could not be read (AST-037). */
enum class OpenProblem { NotFound, CannotPlay, FolderEmpty, FolderUnreadable }

/** Transient result of saving a video frame snapshot (J4 / C4). */
data class SnapshotNotice(val saved: Boolean, val detail: String)

class JaiPlayerState(
    val engine: PlayerEngine,
    val host: PlatformHost,
    private val settings: SettingsStore,
    /** The system's preferred languages, most preferred first (BCP 47 tags). */
    private val systemLanguages: List<String>,
    plugins: List<JaiPlugin> = emptyList(),
    /** The shared updater; null in the Google Play build. */
    val updates: AppUpdates? = null,
    /** Runs on the interface's thread; the player's state is made in it. */
    private val scope: CoroutineScope = MainScope(),
    /** Optional privacy-first offline issue ledger (Spec 96 §2, Spec 103 A7). */
    val ledger: IssueLedger? = null,
) {
    val controller = PlayerController(engine)
    val plugins = PluginRegistry()

    var screen by mutableStateOf(Screen.Home)
        private set
    /** What is playing and what comes next; null on the home screen. */
    var playlist by mutableStateOf<Playlist?>(null)
        private set
    var fullScreen by mutableStateOf(false)
    var languageChoice by mutableStateOf(settings.languageChoice())
        private set
    /** The Help menu's "Check for updates": Settings opens scrolled to "Updates" and marks it. */
    var showUpdatesInSettings by mutableStateOf(false)
    var showSettings by mutableStateOf(false)

    /** Why the last file could not be opened, with its name (JP-025); null once the message is dismissed. */
    var openProblem by mutableStateOf<OpenProblem?>(null)
    var openProblemName by mutableStateOf("")
    /** The address of the item that has been seen to play: only then it is added to Recent files (JP-028). */
    var confirmedUri by mutableStateOf<String?>(null)
        private set

    /** How long a file may stay without a length, position or error before it counts as "can't be played" (a non-media file opens silently). */
    var openTimeoutMs = 8_000L
    private var openWatch: kotlinx.coroutines.Job? = null

    val language: String get() = resolveLanguage(languageChoice, systemLanguages)

    /** The folder, series or songs playing, as the player screen lists them; null for a single video. */
    private val episodes = MutableStateFlow<EpisodeList?>(null)
    private val titles = mutableMapOf<String, String>()

    /** What the song files say about themselves, read in the background when a list starts; only the playing song keeps its cover. */
    val songTags = androidx.compose.runtime.mutableStateMapOf<String, SongTags>()
    private var tagJob: kotlinx.coroutines.Job? = null

    /** Called (on the interface's thread) when tags arrive, for what shows them outside the app's screens (the notification). */
    var onTagsChanged: () -> Unit = {}

    private val navigator = object : EpisodeNavigator {
        override val episodes = this@JaiPlayerState.episodes
        override fun play(id: String) {
            val list = playlist ?: return
            jumpTo(list.items.indexOfFirst { it.uri == id })
        }
    }

    /** Skip intro and the credits come from the file's own chapters. */
    private val chapterMarks = PlaybackMarks { id ->
        engine.state.map { s -> if (s.media?.uri == id) marksFromChapters(s.chapters, s.durationMs) else emptyList() }
            .distinctUntilChanged()
    }

    /** Shared sound & audio enhancer store backed by [settings]. */
    val soundStore = SoundSettingsStore(settings)

    /** Live sound & audio enhancer settings, synced with [soundStore] and the active [player]. */
    var soundSettings by mutableStateOf(soundStore.load())
        private set

    /**
     * TV only: decode Dolby / DTS to PCM so Night mode and Clear dialogue work instead of passing
     * encoded audio straight to a soundbar. Persisted under [SoundSettingsStore.TV_PREFER_EFFECTS_KEY].
     */
    var tvPreferEffectsOverPassthrough by mutableStateOf(soundStore.tvPreferEffectsOverPassthrough())
        private set

    private var playerScope = newPlayerScope()

    /** The state behind ks-utility's player screen. */
    var player: PlayerStateHolder by mutableStateOf(createPlayer(playerScope))
        private set
    val timingStore = TimingStore(settings)
    /** Transient status after saving a frame snapshot (cleared automatically after a few seconds). */
    var snapshotNotice by mutableStateOf<SnapshotNotice?>(null)

    init {
        require(plugins.map { it.id }.toSet().size == plugins.size) { "Two plugins share an id" }
        plugins.forEach { plugin ->
            plugin.install(
                PluginContext(engine, controller, host, PrefixedSettings(settings, "plugin.${plugin.id}."), ::open, this.plugins),
            )
        }
        engine.setPreferEffectsOverPassthrough(tvPreferEffectsOverPassthrough)
    }

    private fun newPlayerScope(): CoroutineScope =
        CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))

    private fun createPlayer(targetScope: CoroutineScope): PlayerStateHolder = PlayerStateHolder(
        engine, targetScope, navigator, chapterMarks,
        progress = ProgressListener { uri, positionMs, durationMs ->
            // A private stream link's place is never kept (AST-034): it stays in memory only.
            if (!PrivateLinks.isPrivate(uri)) this.plugins.progress(uri, titles[uri] ?: uri, positionMs, durationMs)
        },
        sound = soundStore,
    )

    private fun replacePlayer() {
        playerScope.cancel()
        playerScope = newPlayerScope()
        player = createPlayer(playerScope)
    }

    /** Persists [next] via [soundStore] and updates the active [player] and [engine] immediately. */
    fun updateSoundSettings(next: SoundSettings) {
        val previous = soundSettings
        val clamped = next.copy(
            bass = next.bass.coerceIn(0, CONTROL_MAX),
            dialogue = next.dialogue.coerceIn(0, CONTROL_MAX),
        )
        if (clamped == previous) return
        soundStore.save(clamped)
        soundSettings = clamped
        val supportsAudio = engine.audioSupport != AudioSupport.None
        val modeChanged = clamped.video != previous.video || clamped.music != previous.music
        if (screen == Screen.Home && modeChanged) {
            replacePlayer()
            return
        }
        if (clamped.bass != previous.bass) player.onEvent(PlayerEvent.SetBass(clamped.bass))
        if (clamped.dialogue != previous.dialogue) player.onEvent(PlayerEvent.SetDialogue(clamped.dialogue))
        if (supportsAudio && modeChanged) {
            val playback = engine.state.value
            val isMusic = playback.status == PlaybackStatus.Playing && !playback.hasVideo && playback.positionMs >= 1_000
            val activeMode = if (isMusic) clamped.music else clamped.video
            val previousActiveMode = if (isMusic) previous.music else previous.video
            if (activeMode != previousActiveMode) player.onEvent(PlayerEvent.SelectSound(activeMode))
            val audioSettings = clamped.toAudioSettings(toneOnly = engine.audioSupport == AudioSupport.Equalizer)
            engine.setAudioEffects(audioSettings.chain(MediaKind.Video), audioSettings.chain(MediaKind.Music))
        }
    }

    /** Persists the TV PCM-vs-passthrough preference under [SoundSettingsStore.TV_PREFER_EFFECTS_KEY]. */
    fun updateTvPreferEffectsOverPassthrough(prefer: Boolean) {
        if (tvPreferEffectsOverPassthrough == prefer) return
        soundStore.setTvPreferEffectsOverPassthrough(prefer)
        tvPreferEffectsOverPassthrough = prefer
        engine.setPreferEffectsOverPassthrough(prefer)
        host.onTvAudioOutputChanged(prefer)
    }

    internal fun syncSoundSettingsFromPlayer() {
        val loaded = soundStore.load()
        if (loaded != soundSettings) soundSettings = loaded
    }

    /** Plays one file. */
    fun open(media: MediaRef) = openAll(listOf(media))

    /** Plays [items] one after another (a series, a folder, several dropped files), from [start]. */
    fun openAll(items: List<MediaRef>, start: Int = 0) {
        if (items.isEmpty()) return
        // A new file closes any earlier "can't play" dialog: it must not stay over the video (JP-027).
        openProblem = null
        val first = items[start.coerceIn(items.indices)]
        // A missing file or an empty name opens nothing: a message, and the screen stays (JP-025).
        if (first.uri.isBlank() || (!first.isStream && !host.exists(first))) {
            reportOpenProblem(OpenProblem.NotFound, PrivateLinks.shownName(first))
            return
        }
        play(Playlist(items, start.coerceIn(items.indices)), resume = true)
    }

    fun next() { playlist?.next()?.let(::play) }
    fun previous() { playlist?.previous()?.let(::play) }
    fun jumpTo(index: Int) { playlist?.jumpTo(index)?.let(::play) }

    /**
     * What a key outside the player screen does (a media key, the menu bar, the picture-in-picture
     * window's buttons).
     */
    fun perform(action: PlayerAction) {
        when (action) {
            PlayerAction.TogglePlay -> player.onEvent(PlayerEvent.TogglePlay)
            PlayerAction.NextItem -> next()
            PlayerAction.PreviousItem -> previous()
            else -> controller.perform(action)
        }
    }

    /** The app leaves the screen or quits: the position is kept. */
    fun onBackground() = player.onEvent(PlayerEvent.Background)

    fun dispose() {
        playerScope.cancel()
        scope.cancel()
    }

    /**
     * Plays the current item of [list]. A file the viewer picked ([resume]) may continue where it
     * was left, after asking; the next and previous ones start at the beginning.
     */
    private fun play(list: Playlist, resume: Boolean = false) {
        // The position of what is left behind is reported before the playlist moves on.
        if (playlist != null) onBackground()
        playlist = list
        val media = list.current
        list.items.forEach { titles[it.uri] = songTags[it.uri]?.title ?: it.title }
        episodes.value = episodeListOf(list, songTags::get)
        readTags(list)
        val saved = if (resume) plugins.savedPosition(media.uri) else null
        if (resume) player.open(media, saved?.first ?: 0, saved?.second ?: 0) else engine.open(media)
        timingStore.get(media.uri)?.let { timing ->
            if (timing.subtitleDelayMs != 0L) engine.setSubtitleDelay(timing.subtitleDelayMs)
            if (timing.audioDelayMs != 0L) engine.setAudioDelay(timing.audioDelayMs)
        }
        screen = Screen.Player
        confirmedUri = null
        watchOpening(media)
    }

    /**
     * The result of searching the folder [name] the viewer picked (AST-037): its files are handed to [open]; an empty folder
     * and one that could not be read each get their message instead of nothing happening. Where only some subfolders could
     * be read, the files found play.
     */
    fun folderScanned(name: String, result: FolderScan, open: (List<MediaRef>) -> Unit) {
        when (result) {
            is FolderScan.Complete ->
                if (result.items.isEmpty()) reportOpenProblem(OpenProblem.FolderEmpty, name) else open(result.items)
            is FolderScan.Partial ->
                if (result.items.isEmpty()) reportOpenProblem(OpenProblem.FolderUnreadable, name) else open(result.items)
            FolderScan.Failed -> reportOpenProblem(OpenProblem.FolderUnreadable, name)
        }
    }

    private fun reportOpenProblem(problem: OpenProblem, name: String) {
        openProblemName = name
        openProblem = problem
        when (problem) {
            OpenProblem.NotFound -> ledger?.recordFault(LedgerEvent.OpSourceChanged)
            OpenProblem.CannotPlay -> ledger?.recordFault(LedgerEvent.DecodeFallback)
            OpenProblem.FolderUnreadable -> ledger?.recordFault(LedgerEvent.OpPermissionDenied)
            OpenProblem.FolderEmpty -> Unit
        }
    }

    /** A file that is not media gives no error and no length: after a while it is closed with a message (JP-025). */
    private fun watchOpening(media: MediaRef) {
        openWatch?.cancel()
        val startedAtMs = Clock.System.now().toEpochMilliseconds()
        openWatch = scope.launch {
            fun PlaybackState.cannotPlay() = (error != null && error != PlayerError.EngineMissing) || status == PlaybackStatus.Error ||
                (status == PlaybackStatus.Ended && durationMs <= 0 && positionMs <= 0)
            // A local file has opened once the engine knows its length or position (JP-028). A stream needs positive playback
            // evidence (AST-035): playing, its position rising between two states of that stream; a length alone, or a slow
            // start past the timeout, is not enough.
            var lastPlaying: Long? = null
            fun PlaybackState.played(): Boolean {
                if (!media.isStream) return durationMs > 0 || positionMs > 0
                if (this.media?.uri != media.uri || !isPlaying || buffering) return false
                val before = lastPlaying
                lastPlaying = positionMs
                return before != null && positionMs > before
            }
            // At once when the engine reports an error or ends with nothing played (libVLC does so quickly for a text file); the timeout is only the fallback.
            val first = withTimeoutOrNull(openTimeoutMs) { engine.state.first { it.cannotPlay() || it.played() } }
            val elapsedMs = (Clock.System.now().toEpochMilliseconds() - startedAtMs).coerceAtLeast(0L)
            val failed = first?.cannotPlay() ?: !media.isStream
            if (failed) {
                if (first == null) ledger?.recordFault(LedgerEvent.SlowOpenMs, durationMs = elapsedMs)
                if (playlist?.current?.uri == media.uri) {
                    closePlayer()
                    reportOpenProblem(OpenProblem.CannotPlay, PrivateLinks.shownName(media))
                }
                return@launch
            }
            // A slow stream stays open and may still start: it goes to Recent files only once it is seen to play, never on an error.
            val played = first ?: engine.state.first { it.cannotPlay() || it.played() }
            if (played.cannotPlay() || playlist?.current?.uri != media.uri) return@launch
            val totalElapsedMs = (Clock.System.now().toEpochMilliseconds() - startedAtMs).coerceAtLeast(0L)
            if (totalElapsedMs >= SLOW_OPEN_THRESHOLD_MS) {
                ledger?.recordFault(LedgerEvent.SlowOpenMs, durationMs = totalElapsedMs)
            }
            // Only a file that opened goes to Recent files (JP-028).
            confirmedUri = media.uri
            announceOpened(media.copy(title = songTags[media.uri]?.title ?: media.title))
        }
    }

    /** Tells the plugins (Recent files) what opened; a private stream link is never told, so never kept (AST-034). */
    private fun announceOpened(media: MediaRef) {
        if (!PrivateLinks.isPrivate(media.uri)) plugins.mediaOpened(media)
    }

    /** Reads the tags of the songs in [list], the playing one first and with its cover. */
    private fun readTags(list: Playlist) {
        val reader = host.tags ?: return
        tagJob?.cancel()
        songTags.keys.toList().forEach { uri -> songTags[uri]?.let { if (it.art != null) songTags[uri] = it.withoutArt() } }
        val songs = (listOf(list.current) + list.items.filter { it.uri != list.current.uri }).filter { isSong(it) }
        tagJob = scope.launch {
            for (media in songs) {
                val isCurrent = media.uri == list.current.uri
                if (!isCurrent && songTags.containsKey(media.uri)) continue
                val tags = withContext(Dispatchers.Default) { runCatching { reader.read(media, withArt = isCurrent) }.getOrNull() } ?: SongTags.Empty
                songTags[media.uri] = tags
                tags.title?.let { titles[media.uri] = it }
                // The recent list keeps the song's name, not the file's.
                if (isCurrent && tags.title != null && playlist === list && confirmedUri == media.uri) announceOpened(media.copy(title = tags.title))
                if (playlist === list) episodes.value = episodeListOf(list, songTags::get)
                onTagsChanged()
            }
        }
    }

    /** The in-app media browser while it is open (the TV app, which often has no system picker). */
    var browse by mutableStateOf<BrowseMode?>(null)
    /** Preserves MediaBrowser folder cache and scroll offsets across Screen.Player round-trips. */
    val browserState = MediaBrowserState()

    fun pickAndOpen() { if (host.library != null) browse = BrowseMode.File else host.pickMedia(::open) }

    fun pickFolderAndOpen() { if (host.library != null) browse = BrowseMode.Folder else host.pickFolder { openAll(it) } }

    /** Called by the browser with what was chosen. */
    fun browsed(items: List<MediaRef>) {
        browse = null
        openAll(items)
    }

    fun closePlayer() {
        openWatch?.cancel()
        player.onEvent(PlayerEvent.Close)
        engine.stop()
        playlist = null
        episodes.value = null
        fullScreen = false
        screen = Screen.Home
    }

    fun chooseLanguage(choice: LanguageChoice) {
        settings.setLanguageChoice(choice)
        languageChoice = choice
    }
}

private const val SLOW_OPEN_THRESHOLD_MS = 2_000L

private fun SoundSettings.resolvePreset(kind: MediaKind, toneOnly: Boolean): SoundMode {
    val chosen = if (kind == MediaKind.Video) video else music
    val toneOnlyModes = setOf(
        SoundMode.ClearDialogue, SoundMode.Music, SoundMode.BassBoost,
        SoundMode.Vocals, SoundMode.Original, SoundMode.Custom,
    )
    if (chosen != SoundMode.Auto && (!toneOnly || chosen in toneOnlyModes)) return chosen
    return when {
        kind == MediaKind.Music -> SoundMode.Music
        toneOnly -> SoundMode.Original
        else -> SoundMode.Cinema
    }
}

private fun SoundMode.toAudioPreset(kind: MediaKind): AudioPreset = when (this) {
    SoundMode.Auto -> automaticPreset(kind)
    SoundMode.Cinema -> AudioPreset.Cinema
    SoundMode.ClearDialogue -> AudioPreset.Dialogue
    SoundMode.Night -> AudioPreset.Night
    SoundMode.LoudClear -> AudioPreset.LoudClear
    SoundMode.Music -> AudioPreset.Music
    SoundMode.BassBoost -> AudioPreset.BassBoost
    SoundMode.Vocals -> AudioPreset.Vocal
    SoundMode.Original -> AudioPreset.Original
    SoundMode.Custom -> AudioPreset.Custom
}

private fun SoundSettings.toAudioSettings(toneOnly: Boolean): AudioSettings = AudioSettings(
    videoPreset = resolvePreset(MediaKind.Video, toneOnly).toAudioPreset(MediaKind.Video),
    musicPreset = resolvePreset(MediaKind.Music, toneOnly).toAudioPreset(MediaKind.Music),
    bass = bass.coerceIn(0, CONTROL_MAX),
    dialogue = dialogue.coerceIn(0, CONTROL_MAX),
    customDb = List(BAND_HZ.size) { (equalizer.getOrNull(it) ?: 0).coerceIn(-12, 12).toFloat() },
)

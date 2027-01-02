package com.ks.jaiplayer.desktop

import com.ks.utility.playbackengine.desktop.fileUri
import com.ks.utility.playbackengine.desktop.isWebLink
import com.ks.utility.playbackengine.desktop.mediaRefOf
import com.ks.utility.playbackengine.desktop.mediaRefOfLink
import com.ks.jaiplayer.player.PrivateLinks
import androidx.compose.runtime.Composable
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.Window
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackState
import com.ks.jaiplayer.player.PlayerAction
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.app_name
import com.ks.jaiplayer.resources.common_cancel
import com.ks.jaiplayer.resources.common_loading
import com.ks.jaiplayer.resources.common_pause
import com.ks.jaiplayer.resources.common_settings
import com.ks.jaiplayer.resources.home_open_file
import com.ks.jaiplayer.resources.menu_file
import com.ks.jaiplayer.resources.menu_playback
import com.ks.jaiplayer.resources.common_app_update_check_button
import com.ks.jaiplayer.resources.menu_quit
import com.ks.jaiplayer.resources.menu_view
import com.ks.jaiplayer.resources.menu_help_site
import com.ks.jaiplayer.resources.menu_help
import com.ks.jaiplayer.resources.menu_zoom
import com.ks.jaiplayer.resources.menu_minimize
import com.ks.jaiplayer.resources.menu_window
import com.ks.jaiplayer.resources.menu_keep_on_top
import com.ks.jaiplayer.resources.player_close
import com.ks.jaiplayer.resources.player_full_screen
import com.ks.jaiplayer.resources.player_mute
import com.ks.jaiplayer.resources.player_play
import com.ks.jaiplayer.resources.player_seek_back
import com.ks.jaiplayer.resources.player_seek_forward
import com.ks.jaiplayer.resources.settings_fit_window
import com.ks.jaiplayer.resources.settings_fit_window_hint
import com.ks.jaiplayer.ui.DeviceSetting
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerApp
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.KeepOnTopControl
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.jaiplayer.ui.PluginManager
import com.ks.jaiplayer.ui.ProvideLanguage
import com.ks.jaiplayer.ui.Screen
import com.ks.utility.playbackengine.vlc.VlcLocation
import com.ks.utility.playbackengine.vlc.VlcPlayerEngine
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.window.MenuScope
import com.ks.jaiplayer.player.formatSpeed
import com.ks.utility.playbackengine.player.playbackSpeeds
import com.ks.jaiplayer.plugin.JaiPlugin
import com.ks.jaiplayer.plugin.MenuEntry
import com.ks.jaiplayer.plugin.MenuGroup
import com.ks.jaiplayer.plugin.PluginScreenState
import com.ks.jaiplayer.plugins.builtInPlugins
import com.ks.jaiplayer.resources.home_open_series
import com.ks.jaiplayer.resources.player_next
import com.ks.jaiplayer.resources.player_previous
import com.ks.jaiplayer.resources.player_speed
import javax.swing.JFileChooser
import kotlin.math.abs

/** What differs between the macOS and Windows entry points. */
class DesktopConfig(
    /** Where libVLC is, in order: the copy bundled in the app (or a diagnosis override). */
    val vlcLocations: List<VlcLocation>,
    /** libVLC options this platform needs. */
    val vlcArgs: List<String> = emptyList(),
    /** A per-file libVLC option that decodes in hardware, used for files without subtitles; null for none. */
    val hardwareDecoding: String? = null,
    /** The system's preferred languages, most preferred first. */
    val systemLanguages: List<String>,
    /** Files to open at start, e.g. from the command line. */
    val initialFiles: List<File> = emptyList(),
    /** Web links to play at start, when no file is given. */
    val initialLinks: List<String> = emptyList(),
    /** macOS: the system menu holds Quit and Settings, so the File menu leaves them out. */
    val systemAppMenu: Boolean = false,
    /** Command (macOS) or Ctrl (Windows) shortcuts. */
    val useMetaShortcuts: Boolean = false,
    /** macOS: folders are chosen in the native file dialog; Windows uses a folder chooser. */
    val nativeFolderDialog: Boolean = false,
    /** The features added to the minimal core; see specs/plugins.md. */
    val plugins: List<JaiPlugin> = builtInPlugins(),
    /**
     * Windows: the system's folder picker, run off the window's thread: it gets the owner window,
     * a fallback chooser for when it is unavailable, and where to send the folder (null: cancelled).
     */
    val folderPicker: ((Frame?, () -> File?, (File?) -> Unit) -> Unit)? = null,
    /** macOS: the content runs under a transparent title bar, as in QuickTime. */
    val transparentTitleBar: Boolean = false,
    /** The platform's own video output (macOS: a layer under the window); null draws frames in the app. */
    val videoOutput: com.ks.utility.playbackengine.vlc.NativeVideoOutput? = null,
    /** This OS's Now Playing, media keys and stay-awake; null for none. */
    val integration: DesktopIntegration? = null,
    /** Windows: the menu bar is drawn by the app (language and theme at once); the native one cannot be themed. */
    val ownMenuBar: Boolean = false,
)

/**
 * Files and web links opened from outside while the app runs (Finder "Open With", a second
 * launch, a command line). The entry point sends them here; the window opens the latest.
 */
internal sealed interface ExternalRequest {
    data class Files(val files: List<File>) : ExternalRequest
    data class Links(val links: List<String>) : ExternalRequest
}

object ExternalOpen {
    internal val requests = Channel<ExternalRequest>(Channel.UNLIMITED)

    fun open(files: List<File>) {
        if (files.isNotEmpty()) requests.trySend(ExternalRequest.Files(files))
    }

    /** Plays the http and https links among [links]; anything else is left alone. */
    fun openLinks(links: List<String>) {
        val web = links.filter(::isWebLink)
        // A private link is never named by its token (AST-034).
        if (web.isNotEmpty()) requests.trySend(ExternalRequest.Links(web))
    }
}

/**
 * The files to open from [paths]: folders expand to their media, and a path that does not exist stays
 * in the list so the player says it cannot be found instead of ignoring it (JP-026).
 */
fun withMissing(paths: List<File>): List<File> = paths.flatMap { if (it.exists()) collectMedia(listOf(it)) else listOf(it) }

/** The command-line arguments that are files or folders: everything but web links, found or not (JP-026). */
fun commandLineFiles(args: Array<String>): List<File> = args.filterNot(::isWebLink).map(::File)

/** Defers loading libVLC until after HomeScreen paints frame 1 when no media is passed at launch. */
internal fun shouldDeferEngineInit(initialFiles: List<File>, initialLinks: List<String>): Boolean =
    initialFiles.isEmpty() && initialLinks.isEmpty()

/** Runs the desktop app (macOS or Windows): one window, the shared interface and a menu bar. */
fun runDesktopApp(config: DesktopConfig) {
    com.ks.utility.playbackengine.vlc.FrameStats.mark("main")
    // A DEV build started with KS_SELFTEST=1 tests itself against a temporary folder (SelfTestSeam.kt); a production build has none.
    val selfTest = createSelfTestHooks()
    // A native video output (macOS) sits under the window: Compose must draw see-through there.
    if (config.videoOutput != null) System.setProperty("compose.interop.blending", "true")
    if (selfTest == null) {
        ExternalOpen.open(config.initialFiles)
        if (config.initialFiles.isEmpty()) ExternalOpen.openLinks(config.initialLinks)
    }
    application {
        val appScope = rememberCoroutineScope()
        val deferEngine = remember { shouldDeferEngineInit(config.initialFiles, config.initialLinks) && selfTest == null }
        val engine = remember {
            if (deferEngine) {
                LazyPlayerEngine(appScope, Dispatchers.IO) {
                    VlcPlayerEngine.create(config.vlcLocations, config.vlcArgs, config.hardwareDecoding, config.videoOutput)
                }
            } else {
                VlcPlayerEngine.create(config.vlcLocations, config.vlcArgs, config.hardwareDecoding, config.videoOutput)
            }
        }
        val settings = remember { selfTest?.settings ?: PrefsSettingsStore() }
        // The window comes back where and how big it was, kept on a screen that exists now (JP-014).
        val restored = remember { loadBounds(settings)?.let { clampToScreens(it, currentScreens()) } }
        val windowState = rememberWindowState(
            size = restored?.let { DpSize(it.width.dp, it.height.dp) } ?: DpSize(1120.dp, 720.dp),
            position = restored?.let { androidx.compose.ui.window.WindowPosition(it.x.dp, it.y.dp) } ?: androidx.compose.ui.window.WindowPosition.PlatformDefault,
            placement = if (restored?.maximized == true) WindowPlacement.Maximized else WindowPlacement.Floating,
        )
        val windowRef = remember { arrayOfNulls<Frame>(1) }
        val menusNow = remember { arrayOf<List<TopMenu>>(emptyList()) }
        val fullScreenMemory = remember { FullScreenMemory() }
        // Built-in plugins plus the jars added to the plugins folder (only those switched on load).
        val pluginManager = remember { selfTest?.let { DesktopPlugins(settings, config.plugins, it.pluginsFolder) } ?: DesktopPlugins(settings, config.plugins) }
        val theme = remember { com.ks.jaiplayer.theme.ThemeModeSetting(settings) }
        val fitWindowSetting = remember { FitWindowSetting(settings) }
        val fitWindowEnabled = remember { mutableStateOf(fitWindowSetting.isOn()) }
        val alwaysOnTop = remember { mutableStateOf(false) }
        val keepOnTopControl = remember {
            object : KeepOnTopControl {
                override val isOn: Boolean get() = alwaysOnTop.value
                override fun toggle() { alwaysOnTop.value = !alwaysOnTop.value }
            }
        }
        val shapeController = remember { DesktopWindowShapeController(initialHomeBounds = restored) }
        // Set below: the updater lets go of everything as Quit does, so no file is in use when the installer starts.
        val letGo = remember { arrayOf({}) }
        val shownApp = remember { arrayOfNulls<JaiPlayerState>(1) }
        val folderOpener = remember(appScope) { DesktopFolderOpener(appScope, Dispatchers.IO) }
        DisposableEffect(folderOpener) { onDispose { folderOpener.cancel() } }
        val host = remember {
            DesktopHost(
                config.nativeFolderDialog,
                config.folderPicker,
                pluginManager,
                if (config.transparentTitleBar) MAC_TITLE_BAR_DP else 0,
                theme,
                fitWindowDeviceSetting = DeviceSetting(
                    label = Res.string.settings_fit_window,
                    description = Res.string.settings_fit_window_hint,
                    isOn = { fitWindowEnabled.value },
                    set = { on ->
                        fitWindowSetting.set(on)
                        fitWindowEnabled.value = on
                    },
                ),
                folderOpener = folderOpener,
                onFolderScanned = { name, result, open -> shownApp[0]?.folderScanned(name, result, open) },
                keepOnTop = keepOnTopControl,
                appScope = appScope,
                window = { windowRef[0] },
            )
        }
        val updater = remember {
            desktopUpdater(settings, isBusy = { shownApp[0]?.screen == Screen.Player }, beforeQuit = { java.awt.EventQueue.invokeAndWait { letGo[0]() } })
        }
        val ledger = remember {
            com.ks.jaiplayer.settings.LocalLedger(
                ledgerDir = DesktopVariant.supportDir().toPath().resolve(com.ks.jaiplayer.settings.LocalLedger.LEDGER_DIR_NAME),
                settings = settings,
                version = desktopAppVersion(),
                platform = if (System.getProperty("os.name").startsWith("Windows")) "windows" else "macos",
            )
        }
        val app = remember {
            JaiPlayerState(engine, host, settings, config.systemLanguages, pluginManager.active(), updater, ledger = ledger)
                .also { shownApp[0] = it }
        }

        // The last position is recorded, then saved to disk before the app goes (AST-036).
        val release = { folderOpener.cancel(); app.onBackground(); (settings as? PrefsSettingsStore)?.flushNow(); config.integration?.stop(); engine.release() }
        letGo[0] = release
        val quit = { release(); exitApplication() }
        // A self-test run shows its window only once it is behind all others (SelfTestHooks.beforeShow).
        val shown = remember { mutableStateOf(selfTest == null) }
        Window(
            onCloseRequest = quit,
            state = windowState,
            visible = shown.value,
            // A self-test run never takes the focus (decision D55).
            focusable = selfTest == null,
            title = DesktopVariant.appName,
            // The window's own icon (Windows title bar and taskbar, the Dock when run from Gradle).
            icon = windowIcon,
            // Shortcuts of the app-drawn bar (Windows), whatever has the focus.
            onPreviewKeyEvent = remember { windowShortcutHandler(config.ownMenuBar) { menusNow[0] } },
        ) {
            windowRef[0] = window
            LaunchedEffect(Unit) { com.ks.utility.playbackengine.vlc.FrameStats.mark("windowComposed") }
            if (engine is LazyPlayerEngine) LaunchedEffect(engine) {
                // Paint HomeScreen frame 1 before loading libVLC on Dispatchers.IO.
                androidx.compose.runtime.withFrameNanos { }
                engine.ensureStarted()
            }
            // Keep the macOS native video layer hidden while on Home so WindowServer avoids blending an empty video layer.
            LaunchedEffect(app.screen, config.videoOutput) {
                if (app.screen != Screen.Player) config.videoOutput?.show(visible = false, fill = false)
            }
            if (selfTest == null) LaunchedEffect(Unit) {
                // The first picture is there: a Mac update is kept from now on, and an update may be shown.
                repeat(2) { androidx.compose.runtime.withFrameNanos { } }
                com.ks.utility.appupdate.UpdateConfirm.confirmStartup()
                updater?.onAppOpened()
            }
            if (shown.value) selfTest?.Drive(SelfTestScene(app, engine, window, windowState, release))
            // DEV test hook: what is on screen, to the file named by JAIPLAYER_STATE_FILE (StateReport).
            StateReport.target(DesktopVariant.isDev)?.let { file ->
                LaunchedEffect(Unit) {
                    val version = desktopAppVersion()
                    // What plays (AST-031): the clip's name, playing, its position; a checker samples it twice.
                    val playback = combine(engine.state, snapshotFlow { app.confirmedUri }) { s, confirmed -> StateReport.playback(s, confirmed) }
                    combine(
                        snapshotFlow { ReportedUi(app.screen.name, app.openProblem?.name, app.openProblemName, app.playlist?.current?.title, app.showSettings, window.width, window.height, app.language) },
                        playback,
                    ) { u, p -> StateReport.json(u.screen, u.openProblem, u.openProblemName, u.title, u.settingsOpen, u.widthPx, u.heightPx, playback = p, version = version, language = u.language) }
                        .distinctUntilChanged()
                        .collect { json -> withContext(Dispatchers.IO) { StateReport.write(file, json) } }
                }
            }
            // Packaging only (desktop/AppCds.kt): show the home screen, then the player, then quit,
            // so the classes a normal start uses are recorded for the AppCDS archive.
            if (System.getenv("JAIPLAYER_CDS_TRAIN") == "1") LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(2_500)
                app.open(MediaRef(File(System.getProperty("java.io.tmpdir"), "jaiplayer-cds-training.mp4").toURI().toString(), "training"))
                kotlinx.coroutines.delay(2_500)
                app.showSettings = true
                kotlinx.coroutines.delay(1_500)
                quit()
            }
            if (config.transparentTitleBar) LaunchedEffect(Unit) {
                window.rootPane.putClientProperty("apple.awt.fullWindowContent", true)
                window.rootPane.putClientProperty("apple.awt.transparentTitleBar", true)
                // The app shows the file's name itself, so the title bar shows only the traffic lights.
                window.rootPane.putClientProperty("apple.awt.windowTitleVisible", false)
            }
            config.integration?.takeIf { selfTest == null }?.let { integration ->
                LaunchedEffect(Unit) {
                    val labels = IntegrationLabels(
                        play = org.jetbrains.compose.resources.getString(Res.string.player_play),
                        pause = org.jetbrains.compose.resources.getString(Res.string.common_pause),
                        next = org.jetbrains.compose.resources.getString(Res.string.player_next),
                        previous = org.jetbrains.compose.resources.getString(Res.string.player_previous),
                    )
                    // Pinch out on the trackpad goes full screen while a video plays; pinch in leaves it.
                    integration.pinch(window) { zoomIn ->
                        if (app.screen == Screen.Player && zoomIn != app.fullScreen) app.fullScreen = zoomIn
                    }
                    integration.start(window, labels) { action ->
                        app.perform(action)
                    }
                    kotlinx.coroutines.flow.combine(engine.state, snapshotFlow { app.playlist }) { s, list ->
                        val now = s.media?.let { m ->
                            NowPlaying(m.uri, m.title, s.durationMs, s.positionMs, s.isPlaying, s.speed, list?.hasNext == true, list?.hasPrevious == true)
                        }
                        now to s.hasVideo
                    }.collect { (now, video) -> integration.update(now, video) }
                }
            }
            LaunchedEffect(Unit) {
                ExternalOpen.requests.receiveAsFlow().collect { request ->
                    when (request) {
                        is ExternalRequest.Files -> folderOpener.openPaths(request.files, keepMissing = true) { items ->
                            app.openAll(items)
                            // Opened from outside (Finder, Explorer, a second launch): bring the window forward.
                            if (window.state == Frame.ICONIFIED) window.state = Frame.NORMAL
                            window.toFront()
                        }
                        is ExternalRequest.Links -> {
                            folderOpener.cancel()
                            app.openAll(request.links.map { PrivateLinks.safeTitled(mediaRefOfLink(it)) })
                            if (window.state == Frame.ICONIFIED) window.state = Frame.NORMAL
                            window.toFront()
                        }
                    }
                }
            }
            // Pre-warm reduceMotion off the UI thread so the first Player open never forks a process synchronously.
            LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { host.reduceMotion } }
            // Never smaller than the layouts are made for; remember the frame (not in full screen, and keep Home's frame while video-shaped).
            LaunchedEffect(Unit) {
                window.minimumSize = MINIMUM_WINDOW
                var lastSaved = restored
                snapshotFlow { Triple(windowState.placement, windowState.size, windowState.position) }.collect { (placement, size, position) ->
                    if (placement == WindowPlacement.Fullscreen || !size.isSpecified || !position.isSpecified) return@collect
                    if (placement == WindowPlacement.Floating) {
                        val least = atLeastMinimum(size)
                        if (least != size) { windowState.size = least; return@collect }
                    }
                    if (placement == WindowPlacement.Floating) fullScreenMemory.noteNormal(FrameAccess(window))
                    val maximized = placement == WindowPlacement.Maximized
                    // While maximised keep the floating frame, so un-maximising and restarting find it.
                    val b = if (maximized && lastSaved != null) lastSaved!!.copy(maximized = true)
                    else WindowBounds(position.x.value.toInt(), position.y.value.toInt(), size.width.value.toInt(), size.height.value.toInt(), maximized)
                    if (!maximized) shapeController.noteHomeBounds(b)
                    val toSave = shapeController.boundsToSave(b)
                    if (toSave != lastSaved) {
                        lastSaved = toSave
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { saveBounds(settings, toSave) }
                    }
                }
            }
            // Spec 51 Part 1: fit window to the film's displayed shape (SAR + rotation) and lock drag ratio.
            LaunchedEffect(Unit) {
                var wasInPlayer = false
                combine(
                    snapshotFlow { app.screen },
                    snapshotFlow { fitWindowEnabled.value },
                    snapshotFlow { windowState.placement },
                    snapshotFlow { host.inPictureInPicture },
                    engine.state.map { Triple(it.media, it.hasVideo, it.status) }.distinctUntilChanged(),
                ) { screen, fitOn, placement, inPip, (media, hasVideo, _) ->
                    arrayOf<Any?>(screen, fitOn, placement, inPip, media, hasVideo)
                }.collect { state ->
                    val screen = state[0] as Screen
                    val fitOn = state[1] as Boolean
                    val placement = state[2] as WindowPlacement
                    val inPip = state[3] as Boolean
                    val media = state[4] as? MediaRef
                    val hasVideo = state[5] as Boolean
                    val extraTopDp = if (config.ownMenuBar && placement != WindowPlacement.Fullscreen) APP_MENU_BAR_DP else 0
                    val chromeH = if (config.transparentTitleBar) 0 else window.insets.top + window.insets.bottom + extraTopDp
                    val canFit = screen == Screen.Player && fitOn && hasVideo && !inPip && placement == WindowPlacement.Floating
                    if (screen != Screen.Player) {
                        config.integration?.setContentAspectRatio(window, null, 0)
                        val restore = if (wasInPlayer) shapeController.exitVideoMode() else null
                        wasInPlayer = false
                        if (restore != null && placement == WindowPlacement.Floating) {
                            windowState.position = androidx.compose.ui.window.WindowPosition(restore.x.dp, restore.y.dp)
                            windowState.size = DpSize(restore.width.dp, restore.height.dp)
                        }
                        return@collect
                    }
                    wasInPlayer = true
                    if (!canFit || media == null) {
                        config.integration?.setContentAspectRatio(window, null, 0)
                        if (!fitOn || !hasVideo) shapeController.exitVideoMode()?.let { restore ->
                            if (placement == WindowPlacement.Floating) {
                                windowState.position = androidx.compose.ui.window.WindowPosition(restore.x.dp, restore.y.dp)
                                windowState.size = DpSize(restore.width.dp, restore.height.dp)
                            }
                        }
                        return@collect
                    }
                    val shape = if (media.isStream) null else withContext(Dispatchers.IO) { fileOf(media)?.let(VideoShapeReader::read) }
                    if (shape == null) {
                        config.integration?.setContentAspectRatio(window, null, 0)
                        return@collect
                    }
                    val current = WindowBounds(window.x, window.y, window.width, window.height)
                    val screens = currentScreens()
                    val screenArea = screens.firstOrNull {
                        (current.x + current.width / 2) in it.x until it.x + it.width &&
                            (current.y + current.height / 2) in it.y until it.y + it.height
                    } ?: screens.firstOrNull() ?: ScreenArea(0, 0, current.width, current.height)
                    val fitted = shapeController.onVideoShape(
                        current = current,
                        shape = shape,
                        screen = screenArea,
                        chromeHeight = chromeH,
                        enabled = fitOn,
                        maximized = placement == WindowPlacement.Maximized,
                        fullScreen = placement == WindowPlacement.Fullscreen,
                        hasVideo = hasVideo,
                        inPip = inPip,
                    )
                    config.integration?.setContentAspectRatio(window, shape.displayAspectRatio, extraTopDp)
                    if (fitted != null) {
                        windowState.position = androidx.compose.ui.window.WindowPosition(fitted.x.dp, fitted.y.dp)
                        windowState.size = DpSize(fitted.width.dp, fitted.height.dp)
                    }
                }
            }
            LaunchedEffect(alwaysOnTop.value) {
                window.isAlwaysOnTop = alwaysOnTop.value
            }
            LaunchedEffect(app.fullScreen) {
                if (app.fullScreen) fullScreenMemory.enter(windowState, FrameAccess(window))
                else { fullScreenMemory.leave(windowState); fullScreenMemory.settle(windowState, FrameAccess(window)) }
            }
            LaunchedEffect(Unit) {
                snapshotFlow { windowState.placement }.collect { app.fullScreen = it == WindowPlacement.Fullscreen }
            }
            // The title bar (Windows) follows the theme; the player screen is always dark.
            val darkScreen = app.screen == Screen.Player || theme.isDark(androidx.compose.foundation.isSystemInDarkTheme())
            LaunchedEffect(darkScreen, theme.selected) {
                config.integration?.applyTheme(window, darkScreen)
                // macOS: the traffic lights and window edge follow the choice; System default leaves them to the OS.
                if (config.transparentTitleBar) window.rootPane.putClientProperty(
                    "apple.awt.windowAppearance",
                    if (theme.selected == "system") null else if (darkScreen) "NSAppearanceNameDarkAqua" else "NSAppearanceNameAqua",
                )
            }
            ProvideLanguage(app.language) {
                val appName = stringResource(Res.string.app_name) + if (DesktopVariant.isDev) " DEV" else ""
                window.title = app.playlist?.current?.title?.takeIf { app.screen == Screen.Player } ?: appName
                if (!config.ownMenuBar) DesktopNativeMenuBar(app, config, quit, window) { menusNow[0] = it }
                androidx.compose.foundation.layout.Column {
                    // Windows: the bar is drawn by the app, so it follows the language and theme at once.
                    if (config.ownMenuBar) DesktopOwnMenuBar(app, config, darkScreen, quit, window) { menusNow[0] = it }
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) {
                        JaiPlayerApp(app)
                        if (folderOpener.isScanning) {
                            FolderScanningBanner(
                                onCancel = folderOpener::cancel,
                                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp),
                            )
                        }
                        // The transparent title bar's strip still moves the window (the traffic lights
                        // are drawn by macOS above it).
                        if (config.transparentTitleBar) {
                            WindowDraggableArea(
                                androidx.compose.ui.Modifier.fillMaxWidth().height(MAC_TITLE_BAR_DP.dp),
                            ) {}
                        }
                    }
                }
            }
        }
        selfTest?.let { test ->
            LaunchedEffect(Unit) {
                test.beforeShow(checkNotNull(windowRef[0]))
                shown.value = true
            }
        }
    }
}

/** Playback state with the fast-moving position cleared, so desktop menus never rebuild on position ticks. */
internal fun menuPlaybackFlow(state: Flow<PlaybackState>): Flow<PlaybackState> =
    state.map { it.copy(positionMs = 0L) }.distinctUntilChanged()

/** Keeps the macOS system menu bar in its own restart scope so playback changes never recompose the window content. */
@Composable
private fun FrameWindowScope.DesktopNativeMenuBar(
    app: JaiPlayerState,
    config: DesktopConfig,
    quit: () -> Unit,
    window: Frame,
    onMenus: (List<TopMenu>) -> Unit,
) {
    val menus = appMenus(app, config, quit, window)
    onMenus(menus)
    NativeMenuBar(menus)
}

/** Keeps the Windows app-drawn menu bar (and shortcut table) in its own restart scope. */
@Composable
internal fun DesktopOwnMenuBar(
    app: JaiPlayerState,
    config: DesktopConfig,
    darkScreen: Boolean,
    quit: () -> Unit,
    window: Frame,
    onMenus: (List<TopMenu>) -> Unit,
) {
    val menus = appMenus(app, config, quit, window)
    onMenus(menus)
    if (!app.fullScreen) AppMenuBar(menus, menuBarPalette(darkScreen))
}

/** The menus, as data: the macOS system menu bar and the Windows app-drawn bar both show these. */
@Composable
private fun appMenus(app: JaiPlayerState, config: DesktopConfig, quit: () -> Unit, window: Frame): List<TopMenu> {
    fun shortcut(key: Key, shift: Boolean = false) =
        if (config.useMetaShortcuts) MenuShortcut(key, meta = true, shift = shift) else MenuShortcut(key, ctrl = true, shift = shift)
    val inPlayer = app.screen == Screen.Player
    val playback by remember(app.engine) { menuPlaybackFlow(app.engine.state) }
        .collectAsState(initial = app.engine.state.value.copy(positionMs = 0L))
    val screenState = PluginScreenState(inPlayer, playback)
    val list = app.playlist

    @Composable
    fun pluginEntries(group: MenuGroup): List<MenuNode> =
        app.plugins.menuEntries.filter { it.first == group }.map { (_, entry) -> pluginNode(entry, screenState) }

    val file = buildList {
        add(MenuItemNode(stringResource(Res.string.home_open_file), shortcut = shortcut(Key.O), onClick = app::pickAndOpen))
        add(MenuItemNode(stringResource(Res.string.home_open_series), shortcut = shortcut(Key.O, shift = true), onClick = app::pickFolderAndOpen))
        addAll(pluginEntries(MenuGroup.File))
        add(MenuSeparator)
        add(MenuItemNode(stringResource(Res.string.player_close), enabled = inPlayer, shortcut = shortcut(Key.W), onClick = app::closePlayer))
        if (!config.systemAppMenu) {
            add(MenuItemNode(stringResource(Res.string.common_settings), onClick = { app.showSettings = true }))
            add(MenuSeparator)
            add(MenuItemNode(stringResource(Res.string.menu_quit), shortcut = shortcut(Key.Q), onClick = quit))
        }
    }
    // Menu items carry no single-key shortcuts: the player window handles those keys itself.
    val playbackMenu = buildList {
        add(MenuItemNode(stringResource(if (playback.isPlaying) Res.string.common_pause else Res.string.player_play), onClick = { app.perform(PlayerAction.TogglePlay) }))
        add(MenuItemNode(pluralStringResource(Res.plurals.player_seek_back, 10, "10"), onClick = { app.controller.perform(PlayerAction.SeekBack) }))
        add(MenuItemNode(pluralStringResource(Res.plurals.player_seek_forward, 10, "10"), onClick = { app.controller.perform(PlayerAction.SeekForward) }))
        add(MenuSeparator)
        add(MenuItemNode(stringResource(Res.string.player_previous), enabled = list?.hasPrevious == true, onClick = app::previous))
        add(MenuItemNode(stringResource(Res.string.player_next), enabled = list?.hasNext == true, onClick = app::next))
        add(MenuItemNode(stringResource(Res.string.player_speed), children = playbackSpeeds.map { speed ->
            MenuItemNode(formatSpeed(speed), checked = abs(playback.speed - speed) < 0.001f, onClick = { app.engine.setSpeed(speed) })
        }))
        add(MenuSeparator)
        add(MenuItemNode(stringResource(Res.string.player_mute), onClick = { app.controller.perform(PlayerAction.ToggleMute) }))
        addAll(pluginEntries(MenuGroup.Playback))
    }
    val keepOnTop = app.host.keepOnTop
    val view = buildList {
        add(MenuItemNode(stringResource(Res.string.player_full_screen), enabled = inPlayer,
            shortcut = if (config.useMetaShortcuts) MenuShortcut(Key.F, meta = true, ctrl = true) else MenuShortcut(Key.F11),
            onClick = { app.fullScreen = !app.fullScreen }))
        if (keepOnTop != null) {
            add(MenuSeparator)
            add(MenuItemNode(stringResource(Res.string.menu_keep_on_top), checked = keepOnTop.isOn, onClick = keepOnTop::toggle))
        }
    }
    val windowMenu = if (config.systemAppMenu) listOf(
        MenuItemNode(stringResource(Res.string.menu_minimize), shortcut = shortcut(Key.M), onClick = { window.state = Frame.ICONIFIED }),
        MenuItemNode(stringResource(Res.string.menu_zoom), onClick = {
            window.extendedState = if (window.extendedState and Frame.MAXIMIZED_BOTH != 0) Frame.NORMAL else Frame.MAXIMIZED_BOTH
        }),
    ) else null
    val updates = app.updates
    val help = buildList {
        // Check for updates: the same action as in Settings, which shows the answer.
        if (updates != null) add(MenuItemNode(stringResource(Res.string.common_app_update_check_button), onClick = {
            app.showSettings = true
            app.showUpdatesInSettings = true
            updates.checkNow()
        }))
        add(MenuItemNode(stringResource(Res.string.menu_help_site), onClick = {
            runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(HELP_URL)) }
        }))
    }
    return listOfNotNull(
        TopMenu(stringResource(Res.string.menu_file), true, file),
        TopMenu(stringResource(Res.string.menu_playback), inPlayer, playbackMenu),
        TopMenu(stringResource(Res.string.menu_view), true, view),
        windowMenu?.let { TopMenu(stringResource(Res.string.menu_window), true, it) },
        TopMenu(stringResource(Res.string.menu_help), true, help),
    )
}

/** macOS: the system menu bar. */
@Composable
private fun FrameWindowScope.NativeMenuBar(menus: List<TopMenu>) {
    MenuBar {
        menus.forEach { top -> Menu(top.label, enabled = top.enabled) { nativeItems(top.items) } }
    }
}

@Composable
private fun MenuScope.nativeItems(items: List<MenuNode>) {
    items.forEach { node ->
        when (node) {
            MenuSeparator -> Separator()
            is MenuItemNode -> when {
                node.children != null -> Menu(node.label, enabled = node.enabled) { nativeItems(node.children) }
                node.checked != null -> CheckboxItem(node.label, checked = node.checked, enabled = node.enabled, onCheckedChange = { node.onClick() })
                else -> Item(node.label, enabled = node.enabled, shortcut = node.shortcut?.toKeyShortcut(), onClick = node.onClick)
            }
        }
    }
}

/**
 * macOS: Accessibility › Display › Reduce motion. Windows: "Animation effects" off
 * (SPI_GETCLIENTAREAANIMATION). Read once at start.
 */
private fun systemReducesMotion(): Boolean = runCatching {
    val os = System.getProperty("os.name")
    when {
        os.startsWith("Mac") -> {
            val p = ProcessBuilder("defaults", "read", "com.apple.universalaccess", "reduceMotion").redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText().trim()
            p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)
            out == "1"
        }
        os.startsWith("Windows") -> {
            val value = com.sun.jna.Memory(4).apply { setInt(0, 1) }
            val ok = com.sun.jna.NativeLibrary.getInstance("user32").getFunction("SystemParametersInfoW")
                .invokeInt(arrayOf(0x1042, 0, value, 0)) != 0
            ok && value.getInt(0) == 0
        }
        else -> false
    }
}.getOrDefault(false)

/** The height of the macOS title bar, kept free at the top when the content runs under it. */
/** The screen's part of the DEV state report (StateReport). */
private data class ReportedUi(
    val screen: String, val openProblem: String?, val openProblemName: String, val title: String?, val settingsOpen: Boolean, val widthPx: Int, val heightPx: Int,
    val language: String,
)

private const val MAC_TITLE_BAR_DP = 28
private const val APP_MENU_BAR_DP = 28

/** JaiPlayer's icon from the app's resources, or null to keep the system's default. */
private val windowIcon: androidx.compose.ui.graphics.painter.Painter? by lazy {
    runCatching {
        val stream = DesktopConfig::class.java.getResourceAsStream("/jaiplayer-icon.png") ?: return@runCatching null
        val bitmap = stream.use { it.readBytes() }.decodeToImageBitmap()
        androidx.compose.ui.graphics.painter.BitmapPainter(bitmap)
    }.getOrNull()
}

private const val HELP_URL = "https://github.com/kslabs-apps/jaiplayer"

@Composable
private fun pluginNode(entry: MenuEntry, state: PluginScreenState): MenuItemNode = MenuItemNode(
    entry.label(),
    enabled = entry.enabled(state),
    children = entry.children?.invoke()?.map { pluginNode(it, state) },
    onClick = entry.onClick,
)

/** Non-blocking banner shown while a desktop folder scan runs off the UI thread. */
@Composable
private fun FolderScanningBanner(onCancel: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        tonalElevation = 6.dp,
        shadowElevation = 6.dp,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(stringResource(Res.string.common_loading), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.width(4.dp))
            TextButton(onClick = onCancel) { Text(stringResource(Res.string.common_cancel)) }
        }
    }
}

/** Maps raw engine snapshot failure messages to plain user-facing categories (technical text stays in logs). */
internal fun classifySnapshotFailure(technical: String): com.ks.jaiplayer.ui.SnapshotFailure {
    val msg = technical.lowercase()
    return when {
        "folder" in msg || "permission" in msg || "space" in msg || "directory" in msg -> com.ks.jaiplayer.ui.SnapshotFailure.Folder
        "not ready" in msg || "unavailable" in msg -> com.ks.jaiplayer.ui.SnapshotFailure.NotPlaying
        else -> com.ks.jaiplayer.ui.SnapshotFailure.Generic
    }
}

/** File dialogs and file checks for macOS and Windows. */
private class DesktopHost(
    private val nativeFolderDialog: Boolean,
    private val folderPicker: ((Frame?, () -> File?, (File?) -> Unit) -> Unit)?,
    override val plugins: PluginManager,
    override val titleBarInsetDp: Int,
    override val theme: com.ks.jaiplayer.settings.ThemeSetting,
    fitWindowDeviceSetting: DeviceSetting,
    private val folderOpener: DesktopFolderOpener,
    private val onFolderScanned: (String, com.ks.jaiplayer.player.FolderScan, (List<MediaRef>) -> Unit) -> Unit,
    override val keepOnTop: KeepOnTopControl,
    private val appScope: kotlinx.coroutines.CoroutineScope,
    private val window: () -> Frame?,
) : PlatformHost {
    override val formFactor = FormFactor.Desktop

    override val deviceSettings: List<DeviceSetting> = listOf(fitWindowDeviceSetting)

    override val isDev: Boolean = DesktopVariant.isDev

    override val reduceMotion: Boolean by lazy { systemReducesMotion() }

    override fun pickMedia(onPicked: (MediaRef) -> Unit) {
        choose(mediaExtensions)?.let { onPicked(mediaRefOf(it)) }
    }

    override fun pickSubtitle(onPicked: (String) -> Unit) {
        choose(subtitleExtensions)?.let { onPicked(fileUri(it)) }
    }

    override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {
        fun open(folder: File?) {
            if (folder == null) return
            folderOpener.openFolder(folder) { name, result -> onFolderScanned(name, result, onPicked) }
        }
        val picker = folderPicker
        if (picker != null) picker(window(), ::chooseFolder, ::open) else open(chooseFolder())
    }

    private fun chooseFolder(): File? {
        if (nativeFolderDialog) {
            // macOS: the native dialog chooses folders while this property is set.
            System.setProperty("apple.awt.fileDialogForDirectories", "true")
            try {
                val dialog = FileDialog(window(), null as String?, FileDialog.LOAD)
                dialog.isVisible = true
                val name = dialog.file ?: return null
                return File(dialog.directory, name)
            } finally {
                System.setProperty("apple.awt.fileDialogForDirectories", "false")
            }
        }
        val chooser = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
        return if (chooser.showOpenDialog(window()) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
    }

    override val tags = com.ks.jaiplayer.player.TagReader { media, withArt -> fileOf(media)?.let { com.ks.jaiplayer.player.TagParser.read(it, withArt) } }

    override fun saveSnapshot(
        engine: com.ks.utility.playbackengine.player.PlayerEngine,
        onResult: (saved: Boolean, detail: String) -> Unit,
    ) {
        appScope.launch(Dispatchers.IO) {
            val file = runCatching { SnapshotPaths.nextSnapshotFile(createDir = true) }
                .getOrElse { err ->
                    System.err.println("JaiPlayer: snapshot folder unavailable: ${err.message}")
                    kotlinx.coroutines.withContext(Dispatchers.Main) {
                        onResult(false, com.ks.jaiplayer.ui.SnapshotFailure.Folder.name)
                    }
                    return@launch
                }
            val saved = engine.takeSnapshot(file.absolutePath)
            if (saved) {
                kotlinx.coroutines.withContext(Dispatchers.Main) { onResult(true, file.name) }
            } else {
                val tech = engine.lastSnapshotError() ?: "unknown error"
                System.err.println("JaiPlayer: snapshot failed: $tech")
                val category = classifySnapshotFailure(tech)
                kotlinx.coroutines.withContext(Dispatchers.Main) { onResult(false, category.name) }
            }
        }
    }

    override fun exists(media: MediaRef) = fileOf(media)?.isFile == true

    override fun location(media: MediaRef) = fileOf(media)?.let(::shortLocation).orEmpty()

    private fun choose(extensions: Set<String>): File? {
        val dialog = FileDialog(window(), null as String?, FileDialog.LOAD)
        dialog.setFilenameFilter { _, name -> name.substringAfterLast('.', "").lowercase() in extensions }
        dialog.isVisible = true
        val name = dialog.file ?: return null
        return File(dialog.directory, name)
    }
}

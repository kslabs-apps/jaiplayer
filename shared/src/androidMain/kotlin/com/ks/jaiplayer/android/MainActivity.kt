package com.ks.jaiplayer.android

import com.ks.utility.playbackengine.android.ExoPlayerEngine
import android.app.PictureInPictureParams
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import com.ks.jaiplayer.player.FolderScan
import com.ks.jaiplayer.player.FolderScanner
import android.provider.DocumentsContract
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.jaiplayer.AwayRules
import com.ks.jaiplayer.SystemBarsSync
import com.ks.jaiplayer.plugins.builtInPlugins
import com.ks.jaiplayer.settings.ScreenRotationSetting
import com.ks.jaiplayer.settings.SettingsStore
import com.ks.jaiplayer.ui.PhoneRotation
import com.ks.utility.playbackui.PlayerEvent
import com.ks.utility.playbackui.rotation.rememberPlayerRotation
import com.ks.jaiplayer.ui.DeviceSetting
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.settings_match_frame_rate
import com.ks.jaiplayer.resources.settings_match_frame_rate_hint
import com.ks.jaiplayer.resources.settings_background_audio
import com.ks.jaiplayer.resources.settings_background_audio_hint
import com.ks.jaiplayer.ui.BrightnessControl
import com.ks.jaiplayer.resources.settings_system_colours
import com.ks.jaiplayer.resources.settings_system_colours_hint
import com.ks.jaiplayer.resources.settings_tunneling
import com.ks.jaiplayer.resources.settings_tunneling_hint
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerApp
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.MediaLibrary
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.jaiplayer.ui.Screen
import com.ks.utility.appupdate.ui.SharedAppUpdates

/**
 * The one activity of both Android apps, declared in this module's manifest. The phone app
 * (mobile/android) and the Google TV app (tv/google-tv) only add their launcher entry; which one
 * this is comes from the manifest ([formFactorOf]), never from the device.
 */
class MainActivity : ComponentActivity() {
    private lateinit var app: JaiPlayerState
    private lateinit var themeSetting: com.ks.jaiplayer.theme.ThemeModeSetting
    private lateinit var engine: ExoPlayerEngine
    private lateinit var session: PlayerSession
    private lateinit var pipActions: PipActions
    /** Whether picture-in-picture may start by itself now (Android 12+); kept for refreshes. */
    private var pipAutoEnter = false
    /** Picture-in-picture now; Compose state, so the player's controls follow it. */
    private val inPip = androidx.compose.runtime.mutableStateOf(false)

    /** The player's sideways screen hides the system bars; upright (the phone's turning player) they stay. Not read outside the player. */
    private val playerFullScreen = androidx.compose.runtime.mutableStateOf(true)
    private val systemBars = SystemBarsSync(
        apply = ::applySystemBars,
        post = { block -> window.decorView.post(block) },
    )

    private fun applySystemBars(dark: Boolean) {
        // Only update icon appearance: never call enableEdgeToEdge() or show() here, so hidden
        // immersive bars stay hidden while a film plays sideways.
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        systemBars.onConfigurationChanged()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip.value = isInPictureInPictureMode
        // A landscape lock kept in the small window would turn the whole home screen sideways: the
        // player's rotation (rememberPlayerRotation) leaves the orientation alone while it is paused there,
        // so give it back to the system here and let the rotation ask again when the window is large.
        if (isInPictureInPictureMode) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        if (isInPictureInPictureMode) {
            if (away.takeResumeInPictureInPicture()) engine.play()
            held.value = away.held
        }
    }
    /** Null in the Google Play build, which Play updates. */
    private var updater: SharedAppUpdates? = null
    private var onMediaPicked: ((MediaRef) -> Unit)? = null
    private var onFolderPicked: ((List<MediaRef>) -> Unit)? = null
    private var onSubtitlePicked: ((String) -> Unit)? = null

    private val pickMedia = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        Documents.keepAccess(this, uri)
        onMediaPicked?.invoke(Documents.mediaRef(this, uri))
    }
    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        tree ?: return@registerForActivityResult
        Documents.keepAccess(this, tree)
        // Searched on an I/O thread (AST-037): the screen stays usable, a new pick replaces this one, and an empty or
        // unreadable folder gets its message.
        val root = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()
        if (root == null) return@registerForActivityResult app.folderScanned(tree.lastPathSegment.orEmpty(), FolderScan.Failed) {}
        val context = applicationContext
        folderScanner.scan(Documents.folderSource(context, tree), root, name = { Documents.folderName(context, tree) }) { name, result ->
            app.folderScanned(name, result) { items -> onFolderPicked?.invoke(items) }
        }
    }
    private val folderScanner by lazy { FolderScanner(lifecycleScope, Dispatchers.IO) }
    private var onPermission: ((Boolean) -> Unit)? = null
    private val askPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        onPermission?.invoke(result.values.any { it })
    }
    private val pickSubtitle = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@registerForActivityResult
        onSubtitlePicked?.invoke(uri.toString())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val form = formFactorOf(this)
        engine = ExoPlayerEngine(this)
        if (form == FormFactor.Tv) {
            engine.setFrameRateMatching(deviceFlag(MATCH_FRAME_RATE, default = true))
            engine.setTunneling(deviceFlag(TUNNELING, default = false))
        }
        val settings = PrefsStore(getSharedPreferences("settings", MODE_PRIVATE))
        themeSetting = com.ks.jaiplayer.theme.ThemeModeSetting(settings)
        // The Play build has no updater (the store updates it). One per process (AST-032).
        updater = if (isPlayBuild(this)) null else AndroidUpdates.obtain(this, settings, updatePlatformOf(form))
        val versionName = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull().orEmpty().ifBlank { "0.0.0" }
        val ledger = com.ks.jaiplayer.settings.LocalLedger(
            ledgerDir = filesDir.toPath().resolve(com.ks.jaiplayer.settings.LocalLedger.LEDGER_DIR_NAME),
            settings = settings,
            version = versionName,
            platform = if (form == FormFactor.Tv) "android-tv" else "android",
        )
        app = JaiPlayerState(
            engine = engine,
            host = host(form, settings),
            settings = settings,
            systemLanguages = LocaleList.getDefault().let { list -> (0 until list.size()).map { list[it].toLanguageTag() } },
            // Google TV: unfinished files appear on the home screen's Continue watching row.
            plugins = builtInPlugins(onResumeChanged = if (form == FormFactor.Tv) WatchNext(this)::publish else { _ -> }),
            updates = updater,
            ledger = ledger,
        )
        AndroidUpdates.show(app)
        // After the first picture; a rotation is not an opening.
        if (savedInstanceState == null) window.decorView.post { updater?.onAppOpened() }
        session = PlayerSession(
            this, engine,
            hasNext = { app.playlist?.hasNext == true },
            hasPrevious = { app.playlist?.hasPrevious == true },
            onNext = app::next,
            onPrevious = app::previous,
            songTags = { uri -> app.songTags[uri] },
        )
        app.onTagsChanged = session::playlistChanged
        pipActions = PipActions(this) { app.perform(it) }.also { it.register() }
        listenForHomeAndRecents()
        // Back closes the browser or the video before it leaves the app. On TV the player's
        // controls take the remote's keys while they show, so Compose never sees Back then.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    app.browse != null -> app.browse = null
                    app.screen == Screen.Player -> app.closePlayer()
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        })
        if (savedInstanceState == null) handleViewIntent(intent)
        setContent {
            // The status and navigation bars' icons follow the theme: dark icons on light screens.
            val darkScreen = app.screen == Screen.Player || themeSetting.isDark(androidx.compose.foundation.isSystemInDarkTheme())
            LaunchedEffect(darkScreen) { systemBars.onAppearanceChanged(darkScreen) }
            // Immersive full screen and screen kept on while a video plays.
            LaunchedEffect(Unit) {
                // The phone's player keeps the system bars while upright (the picture is on top of the details).
                snapshotFlow { (app.screen == Screen.Player) to playerFullScreen.value }.collect { (inPlayer, sideways) ->
                    applyImmersive(inPlayer, hideBars = sideways)
                    if (!inPlayer) app.host.brightness?.reset()
                }
            }
            LaunchedEffect(Unit) { snapshotFlow { app.playlist }.collect { session.playlistChanged() } }
            // Phone, Android 12+: swiping home while a video plays moves it to picture-in-picture
            // smoothly (auto-enter); the params follow the video's shape.
            if (pipSupported && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) LaunchedEffect(Unit) {
                // A video paused on the way out keeps it, so Home can still take it into the window.
                val playingOrHeld = combine(engine.state.map { it.isPlaying }, held) { playing, held -> playing || held }
                combine(snapshotFlow { app.screen == Screen.Player }, playingOrHeld) { inPlayer, playing -> inPlayer && playing }
                    // A song has no picture: it plays on in the background, not in a window.
                    .combine(engine.state.map { engine.videoSize() to engine.isAudioOnly() }) { auto, (_, song) -> auto && !song }
                    .distinctUntilChanged()
                    .collect { auto -> pipAutoEnter = auto; setPictureInPictureParams(pipParams(auto)) }
            }
            // Android 8 to 12: the play/pause button in the window follows the playback state.
            if (pipSupported && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) LaunchedEffect(Unit) {
                engine.state.map { it.isPlaying }.distinctUntilChanged()
                    .collect { runCatching { setPictureInPictureParams(pipParams(pipAutoEnter)) } }
            }
            // Phone: an audio file that plays is hosted by the playback service, so it goes on in
            // the background; anything else is not.
            if (form == FormFactor.Phone) LaunchedEffect(Unit) {
                engine.state.map { it.isPlaying && engine.isAudioOnly() }.distinctUntilChanged().collect { audio ->
                    if (audio && backgroundAudioOn()) PlaybackService.attach(this@MainActivity, session.mediaSession)
                }
            }
            JaiPlayerApp(app)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleViewIntent(intent)
    }

    /** ACTION_VIEW from another app (ks-streamflix, ks-tv-launcher, a file manager). */
    private fun handleViewIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        app.open(Documents.mediaRef(this, uri, intent.getStringExtra(Intent.EXTRA_TITLE)))
    }

    private fun applyImmersive(on: Boolean, hideBars: Boolean = true) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        WindowCompat.setDecorFitsSystemWindows(window, !on)
        if (on) {
            if (hideBars) controller.hide(WindowInsetsCompat.Type.systemBars()) else controller.show(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /** Picture-in-picture is for the phone app only. */
    private val pipSupported: Boolean
        get() = app.host.formFactor == FormFactor.Phone && packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    private fun pipParams(autoEnter: Boolean): PictureInPictureParams {
        val (w, h) = engine.videoSize()
        val ratio = if (w > 0 && h > 0) Rational(w, h) else Rational(16, 9)
        val builder = PictureInPictureParams.Builder().setAspectRatio(clamp(ratio))
            .setActions(pipActions.actions(engine.state.value.isPlaying))
        // The animation into the window starts from the picture itself, not the whole screen.
        com.ks.utility.playbackengine.ui.VideoBounds.rect?.let { builder.setSourceRectHint(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Video is not resized seamlessly (that is for other content); the system cross-fades it.
            builder.setAutoEnterEnabled(autoEnter).setSeamlessResizeEnabled(false)
        }
        return builder.build()
    }

    /**
     * Home while a video plays: it pauses at once, unless it goes on in picture-in-picture (the
     * phone; Android 12 and later enters it by itself, older versions are asked here).
     */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (app.screen != Screen.Player || !engine.state.value.isPlaying || engine.isAudioOnly()) return
        if (!pipSupported) {
            engine.pause()
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            !runCatching { enterPictureInPictureMode(pipParams(autoEnter = false)) }.getOrDefault(false)
        ) {
            engine.pause()
        }
    }

    /** Android allows picture-in-picture ratios between 1:2.39 and 2.39:1. */
    private fun clamp(r: Rational): Rational {
        val v = r.toFloat()
        return when {
            v > 2.39f -> Rational(239, 100)
            v < 1 / 2.39f -> Rational(100, 239)
            else -> r
        }
    }

    // Leaving the player: AwayRules says what pauses and what plays on.
    private val away = AwayRules()
    private val held = MutableStateFlow(false)
    private val pauseWhenAway = Runnable {
        if (engine.state.value.isPlaying && away.shouldPause(isInPictureInPictureMode, isInMultiWindowMode) &&
            app.screen == Screen.Player && !engine.isAudioOnly()
        ) {
            away.paused()
            held.value = true
            engine.pause()
            app.onBackground()
        }
    }

    /**
     * The system announces Home and the app switcher as "close the system dialogs", with the reason;
     * the notification shade and the volume panel send neither.
     */
    private val homeOrRecents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val reason = intent.getStringExtra("reason")
            if (reason == "recentapps" || reason == "homekey") away.onHomeOrRecents()
        }
    }

    @Suppress("DEPRECATION") // Deprecated for senders; apps still receive it.
    private fun listenForHomeAndRecents() {
        ContextCompat.registerReceiver(
            this, homeOrRecents, IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        away.onTopResumed(isTopResumedActivity)
        useChanged()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        away.onFocus(hasFocus)
        useChanged()
    }

    private fun useChanged() {
        val view = window.decorView
        view.removeCallbacks(pauseWhenAway)
        val delay = away.pauseDelayMs()
        if (delay != null) {
            view.postDelayed(pauseWhenAway, delay)
        } else {
            if (away.takeResumeOnReturn() && app.screen == Screen.Player) engine.play()
            held.value = away.held
        }
    }

    override fun onResume() {
        super.onResume()
        away.onResumed(true)
        updater?.onForeground()
    }

    override fun onPause() {
        away.onResumed(false)
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        // A stopped screen pauses, a closed picture-in-picture window with it (Android still calls
        // that picture-in-picture here); only background audio on the phone goes on.
        val background = app.host.formFactor == FormFactor.Phone && backgroundAudioOn() && engine.isAudioOnly()
        away.onStopped()
        held.value = false
        if (!background) engine.pause()
        app.onBackground()
    }

    override fun onDestroy() {
        super.onDestroy()
        window.decorView.removeCallbacks(pauseWhenAway)
        unregisterReceiver(homeOrRecents)
        // A new activity makes its own session, and two sessions may not share an id.
        PlaybackService.detach()
        session.release()
        pipActions.unregister()
        app.dispose()
        engine.release()
    }

    private fun host(form: FormFactor, settings: SettingsStore) = object : PlatformHost {
        override val formFactor = form

        override val isDev: Boolean = packageName.endsWith(".dev")

        override val inPictureInPicture: Boolean get() = inPip.value

        override val canEnterPictureInPicture: Boolean get() = pipSupported

        override fun enterPictureInPicture() {
            if (pipSupported && !inPip.value && engine.state.value.hasVideo) {
                runCatching { enterPictureInPictureMode(pipParams(autoEnter = false)) }
            }
        }

        // "Remove animations" in Android's accessibility settings sets the animator scale to 0.
        override val reduceMotion: Boolean
            get() = android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f

        // Phone: ks-utility's rotation holds the orientation (the setting, Rotate, lock, Back from full screen).
        override val screenRotation: ScreenRotationSetting? = if (form == FormFactor.Phone) ScreenRotationSetting(settings) else null

        @Composable
        override fun rememberRotation(video: Boolean): PhoneRotation? {
            val setting = screenRotation ?: return null
            val holder = rememberPlayerRotation(this@MainActivity, setting.chosen, video, paused = inPip.value)
            // Sideways the picture fills the screen and the system bars go; upright they stay.
            val sideways = holder.state.fullScreen
            LaunchedEffect(sideways) { playerFullScreen.value = sideways }
            DisposableEffect(Unit) { onDispose { playerFullScreen.value = true } }
            return remember(holder) {
                object : PhoneRotation {
                    override val state get() = holder.state
                    override fun handle(event: PlayerEvent) = holder.handle(event)
                }
            }
        }

        override val brightness: BrightnessControl? = if (form != FormFactor.Phone) null else object : BrightnessControl {
            override fun current(): Float = window.attributes.screenBrightness.takeIf { it >= 0f }
                ?: (android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128) / 255f)
            override fun set(level: Float) { window.attributes = window.attributes.apply { screenBrightness = level.coerceIn(0.01f, 1f) } }
            override fun reset() { window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
        }

        override fun systemColors(dark: Boolean): androidx.compose.material3.ColorScheme? =
            if (dynamicColorsSupported(form) && systemColorsOn.value) {
                if (dark) androidx.compose.material3.dynamicDarkColorScheme(this@MainActivity) else androidx.compose.material3.dynamicLightColorScheme(this@MainActivity)
            } else null

        override val theme: com.ks.jaiplayer.settings.ThemeSetting get() = themeSetting

        override val deviceSettings: List<DeviceSetting> = buildList {
            if (dynamicColorsSupported(form)) add(
                DeviceSetting(
                    Res.string.settings_system_colours, Res.string.settings_system_colours_hint,
                    isOn = { systemColorsOn.value },
                    set = { setDeviceFlag(SYSTEM_COLOURS, it); systemColorsOn.value = it },
                ),
            )
            if (form == FormFactor.Phone) add(
                DeviceSetting(
                    Res.string.settings_background_audio, Res.string.settings_background_audio_hint,
                    isOn = { backgroundAudioOn() },
                    set = { setDeviceFlag(BACKGROUND_AUDIO, it); if (!it) PlaybackService.detach() },
                ),
            )
            if (form == FormFactor.Tv) add(
                DeviceSetting(
                    Res.string.settings_match_frame_rate, Res.string.settings_match_frame_rate_hint,
                    isOn = { deviceFlag(MATCH_FRAME_RATE, default = true) },
                    set = { setDeviceFlag(MATCH_FRAME_RATE, it); engine.setFrameRateMatching(it) },
                ),
            )
            if (form == FormFactor.Tv) add(
                DeviceSetting(
                    Res.string.settings_tunneling, Res.string.settings_tunneling_hint,
                    isOn = { deviceFlag(TUNNELING, default = false) },
                    set = { setDeviceFlag(TUNNELING, it); engine.setTunneling(it) },
                ),
            )
        }

        override val tags = AndroidTagReader(this@MainActivity)

        // Google TV often has no system file picker, so the TV app browses the media library.
        override val library: MediaLibrary? = if (form == FormFactor.Tv) {
            AndroidMediaLibrary(this@MainActivity) { permissions, onResult ->
                onPermission = onResult
                askPermission.launch(permissions)
            }
        } else null

        override fun pickMedia(onPicked: (MediaRef) -> Unit) {
            onMediaPicked = onPicked
            pickMedia.launch(arrayOf("video/*", "audio/*"))
        }

        override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {
            onFolderPicked = onPicked
            pickFolder.launch(null)
        }

        override fun pickSubtitle(onPicked: (String) -> Unit) {
            onSubtitlePicked = onPicked
            pickSubtitle.launch(arrayOf("application/x-subrip", "text/vtt", "text/plain", "application/octet-stream", "*/*"))
        }

        override fun exists(media: MediaRef) = Documents.exists(this@MainActivity, media)
        override fun location(media: MediaRef) = Documents.location(this@MainActivity, media)
    }

    private fun deviceFlag(key: String, default: Boolean): Boolean =
        getSharedPreferences("settings", MODE_PRIVATE).getString("device.$key", null)?.toBooleanStrictOrNull() ?: default

    private fun setDeviceFlag(key: String, on: Boolean) =
        getSharedPreferences("settings", MODE_PRIVATE).edit().putString("device.$key", on.toString()).apply()

    private fun backgroundAudioOn() = deviceFlag(BACKGROUND_AUDIO, default = true)

    /** Material You: the phone app on Android 12+ (the TV keeps the app's own look). */
    private fun dynamicColorsSupported(form: FormFactor) = form == FormFactor.Phone && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    /** The "Use your wallpaper's colours" switch, as state so turning it re-themes the app at once. */
    private val systemColorsOn by lazy { androidx.compose.runtime.mutableStateOf(deviceFlag(SYSTEM_COLOURS, default = true)) }

    private companion object {
        const val MATCH_FRAME_RATE = "matchFrameRate"
        const val BACKGROUND_AUDIO = "backgroundAudio"
        const val SYSTEM_COLOURS = "systemColours"
        const val TUNNELING = "tunneling"
    }
}

/** Settings in SharedPreferences; a [batch] is one edit, applied (written in the background) once (AST-036). */
private class PrefsStore(private val prefs: SharedPreferences) : SettingsStore {
    private var editor: SharedPreferences.Editor? = null

    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun putString(key: String, value: String?) {
        val open = editor
        val edit = open ?: prefs.edit()
        if (value == null) edit.remove(key) else edit.putString(key, value)
        if (open == null) edit.apply()
    }

    override fun batch(block: () -> Unit) {
        if (editor != null) return block()
        val edit = prefs.edit()
        editor = edit
        try { block() } finally { editor = null; edit.apply() }
    }
}

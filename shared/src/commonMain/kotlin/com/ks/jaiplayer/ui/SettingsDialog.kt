package com.ks.jaiplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.audio_desktop_note
import com.ks.jaiplayer.resources.audio_preset_bass
import com.ks.jaiplayer.resources.audio_preset_cinema
import com.ks.jaiplayer.resources.audio_preset_custom
import com.ks.jaiplayer.resources.audio_preset_music
import com.ks.jaiplayer.resources.audio_preset_night
import com.ks.jaiplayer.resources.audio_preset_original
import com.ks.jaiplayer.resources.common_close
import com.ks.jaiplayer.resources.common_language
import com.ks.jaiplayer.resources.common_language_english
import com.ks.jaiplayer.resources.common_language_hindi
import com.ks.jaiplayer.resources.common_settings
import com.ks.jaiplayer.resources.common_theme_dark
import com.ks.jaiplayer.resources.common_theme_light
import com.ks.jaiplayer.resources.common_theme_title
import com.ks.jaiplayer.resources.settings_general
import com.ks.jaiplayer.resources.settings_language_system
import com.ks.jaiplayer.resources.settings_ledger_empty
import com.ks.jaiplayer.resources.settings_ledger_failed
import com.ks.jaiplayer.resources.settings_ledger_journal_hint
import com.ks.jaiplayer.resources.settings_ledger_journal_toggle
import com.ks.jaiplayer.resources.settings_ledger_kind_bug
import com.ks.jaiplayer.resources.settings_ledger_kind_idea
import com.ks.jaiplayer.resources.settings_ledger_kind_ux_polish
import com.ks.jaiplayer.resources.settings_ledger_note_kind
import com.ks.jaiplayer.resources.settings_ledger_note_placeholder
import com.ks.jaiplayer.resources.settings_ledger_offline_hint
import com.ks.jaiplayer.resources.settings_ledger_saved
import com.ks.jaiplayer.resources.settings_ledger_secret_rejected
import com.ks.jaiplayer.resources.settings_ledger_submit
import com.ks.jaiplayer.resources.settings_ledger_title
import com.ks.jaiplayer.resources.settings_playback
import com.ks.jaiplayer.resources.settings_plugin_added
import com.ks.jaiplayer.resources.settings_plugin_built_in
import com.ks.jaiplayer.resources.settings_plugin_folder
import com.ks.jaiplayer.resources.settings_plugin_restart
import com.ks.jaiplayer.resources.settings_plugin_unreadable
import com.ks.jaiplayer.resources.settings_plugin_warning
import com.ks.jaiplayer.resources.settings_plugin_wrong_version
import com.ks.jaiplayer.resources.settings_plugins
import com.ks.jaiplayer.resources.settings_rotation_follow
import com.ks.jaiplayer.resources.settings_rotation_hint
import com.ks.jaiplayer.resources.settings_rotation_landscape
import com.ks.jaiplayer.resources.settings_rotation_title
import com.ks.jaiplayer.resources.settings_rotation_upright
import com.ks.jaiplayer.resources.settings_sound_auto_movies
import com.ks.jaiplayer.resources.settings_sound_auto_music
import com.ks.jaiplayer.resources.settings_sound_bass
import com.ks.jaiplayer.resources.settings_sound_clear_dialogue
import com.ks.jaiplayer.resources.settings_sound_decrease
import com.ks.jaiplayer.resources.settings_sound_dialogue
import com.ks.jaiplayer.resources.settings_sound_increase
import com.ks.jaiplayer.resources.settings_sound_loud_clear
import com.ks.jaiplayer.resources.settings_sound_movies_default
import com.ks.jaiplayer.resources.settings_sound_music_default
import com.ks.jaiplayer.resources.settings_sound_original_hint
import com.ks.jaiplayer.resources.settings_sound_title
import com.ks.jaiplayer.resources.settings_sound_tv_decode_pcm
import com.ks.jaiplayer.resources.settings_sound_tv_output
import com.ks.jaiplayer.resources.settings_sound_tv_output_hint
import com.ks.jaiplayer.resources.settings_sound_tv_passthrough
import com.ks.jaiplayer.resources.settings_sound_vocals
import com.ks.jaiplayer.resources.settings_theme_system
import com.ks.jaiplayer.resources.settings_this_device
import com.ks.jaiplayer.settings.IssueLedger
import com.ks.jaiplayer.settings.LanguageChoice
import com.ks.jaiplayer.settings.LedgerNoteKind
import com.ks.jaiplayer.settings.NoteSubmitResult
import com.ks.jaiplayer.settings.ScreenRotationSetting
import com.ks.jaiplayer.settings.ThemeSetting
import com.ks.utility.playbackengine.audio.AudioSupport
import com.ks.utility.playbackengine.audio.CONTROL_MAX
import com.ks.utility.playbackui.SoundMode
import com.ks.utility.playbackui.rotation.ScreenRotation
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.stringResource

private val MOVIE_SOUND_MODES = listOf(
    SoundMode.Auto,
    SoundMode.Cinema,
    SoundMode.ClearDialogue,
    SoundMode.Night,
    SoundMode.LoudClear,
    SoundMode.Original,
    SoundMode.Custom,
)

private val MUSIC_SOUND_MODES = listOf(
    SoundMode.Auto,
    SoundMode.Music,
    SoundMode.BassBoost,
    SoundMode.Vocals,
    SoundMode.Original,
    SoundMode.Custom,
)

@Composable
fun SettingsDialog(app: JaiPlayerState) {
    val updatesInView = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    var highlightUpdates by remember { mutableStateOf(false) }
    // Opened from the Help menu's "Check for updates": scroll to the section and mark it.
    androidx.compose.runtime.LaunchedEffect(app.showUpdatesInSettings) {
        if (app.showUpdatesInSettings) {
            highlightUpdates = true
            androidx.compose.runtime.withFrameNanos { }
            updatesInView.bringIntoView()
            app.showUpdatesInSettings = false
        }
    }
    val isTv = LocalFormFactor.current == FormFactor.Tv
    AlertDialog(
        onDismissRequest = { app.showSettings = false },
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .tvSafeArea()
            .then(if (isTv) Modifier else Modifier.padding(16.dp))
            .widthIn(min = 280.dp, max = if (isTv) 680.dp else 560.dp)
            .fillMaxWidth(),
        title = { Text(stringResource(Res.string.common_settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                GeneralSection(app)
                SectionDivider()
                SoundSection(app)
                app.host.screenRotation?.let { setting ->
                    SectionDivider()
                    PlaybackSection(setting)
                }
                app.host.deviceSettings.takeIf { it.isNotEmpty() }?.let { settings ->
                    SectionDivider()
                    SettingsHeading(stringResource(Res.string.settings_this_device))
                    settings.forEachIndexed { index, setting -> DeviceSettingRow(index, setting) }
                }
                app.host.plugins?.let { manager ->
                    SectionDivider()
                    PluginsSection(manager)
                }
                app.ledger?.let { ledger ->
                    SectionDivider()
                    LedgerSection(app, ledger)
                }
                app.updates?.let {
                    SectionDivider()
                    Box(
                        Modifier.fillMaxWidth()
                            .bringIntoViewRequester(updatesInView)
                            .then(if (highlightUpdates) Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f), MaterialTheme.shapes.small).padding(8.dp) else Modifier),
                    ) { com.ks.utility.appupdate.ui.UpdatesSection(it) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { app.showSettings = false }) { Text(stringResource(Res.string.common_close)) }
        },
    )
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 12.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
    )
}

/** Settings, General: Language and Theme together under one calm heading. */
@Composable
private fun GeneralSection(app: JaiPlayerState) {
    SettingsHeading(stringResource(Res.string.settings_general))
    val resolved = stringResource(if (app.language == "hi") Res.string.common_language_hindi else Res.string.common_language_english)
    val options = LanguageChoice.entries.map { choice ->
        DropDownOption(
            choice,
            when (choice) {
                LanguageChoice.System -> stringResource(Res.string.settings_language_system, resolved)
                LanguageChoice.English -> stringResource(Res.string.common_language_english)
                LanguageChoice.Hindi -> stringResource(Res.string.common_language_hindi)
            },
        )
    }
    SettingDropDown("language", stringResource(Res.string.common_language), options, app.languageChoice, app::chooseLanguage)
    ThemeRow(app.host.theme)
}

/** Theme choice: System default (saying light or dark now), Light and Dark, applied at once. Hidden where the app offers no choice. */
@Composable
private fun ThemeRow(theme: ThemeSetting) {
    if (theme.choices.isEmpty()) return
    val systemNow = stringResource(if (androidx.compose.foundation.isSystemInDarkTheme()) Res.string.common_theme_dark else Res.string.common_theme_light)
    val options = theme.choices.map { id ->
        DropDownOption(
            id,
            when (id) {
                "light" -> stringResource(Res.string.common_theme_light)
                "dark" -> stringResource(Res.string.common_theme_dark)
                else -> stringResource(Res.string.settings_theme_system, systemNow)
            },
        )
    }
    SettingDropDown("theme", stringResource(Res.string.common_theme_title), options, theme.selected, theme::select)
}

/** Settings, Sound & Audio Enhancer: presets, compact Dialogue/Bass steppers, and TV PCM vs passthrough preference. */
@Composable
private fun SoundSection(app: JaiPlayerState) {
    val sound = app.soundSettings
    val isTv = LocalFormFactor.current == FormFactor.Tv
    SettingsHeading(stringResource(Res.string.settings_sound_title))

    val movieOptions = MOVIE_SOUND_MODES.map { mode ->
        DropDownOption(mode, soundModeLabel(mode, forMusic = false))
    }
    SettingDropDown(
        id = "sound.video",
        label = stringResource(Res.string.settings_sound_movies_default),
        options = movieOptions,
        selected = sound.video.takeIf { it in MOVIE_SOUND_MODES } ?: SoundMode.Auto,
        onSelect = { app.updateSoundSettings(sound.copy(video = it)) },
    )

    val musicOptions = MUSIC_SOUND_MODES.map { mode ->
        DropDownOption(mode, soundModeLabel(mode, forMusic = true))
    }
    SettingDropDown(
        id = "sound.music",
        label = stringResource(Res.string.settings_sound_music_default),
        options = musicOptions,
        selected = sound.music.takeIf { it in MUSIC_SOUND_MODES } ?: SoundMode.Auto,
        onSelect = { app.updateSoundSettings(sound.copy(music = it)) },
    )

    Spacer(Modifier.height(4.dp))
    SoundLevelRow(
        id = "dialogue",
        label = stringResource(Res.string.settings_sound_dialogue),
        value = sound.dialogue,
        onChange = { app.updateSoundSettings(sound.copy(dialogue = it)) },
    )
    SoundLevelRow(
        id = "bass",
        label = stringResource(Res.string.settings_sound_bass),
        value = sound.bass,
        onChange = { app.updateSoundSettings(sound.copy(bass = it)) },
    )

    if (sound.video == SoundMode.Original && sound.music == SoundMode.Original) {
        Text(
            stringResource(Res.string.settings_sound_original_hint),
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }

    if (isTv) {
        Spacer(Modifier.height(4.dp))
        val outputOptions = listOf(
            DropDownOption(true, stringResource(Res.string.settings_sound_tv_decode_pcm)),
            DropDownOption(false, stringResource(Res.string.settings_sound_tv_passthrough)),
        )
        SettingDropDown(
            id = "sound.tv_output",
            label = stringResource(Res.string.settings_sound_tv_output),
            options = outputOptions,
            selected = app.tvPreferEffectsOverPassthrough,
            onSelect = app::updateTvPreferEffectsOverPassthrough,
            description = stringResource(Res.string.settings_sound_tv_output_hint),
        )
    } else if (app.engine.audioSupport == AudioSupport.Equalizer) {
        Text(
            stringResource(Res.string.audio_desktop_note),
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun soundModeLabel(mode: SoundMode, forMusic: Boolean): String = stringResource(
    when (mode) {
        SoundMode.Auto -> if (forMusic) Res.string.settings_sound_auto_music else Res.string.settings_sound_auto_movies
        SoundMode.Cinema -> Res.string.audio_preset_cinema
        SoundMode.ClearDialogue -> Res.string.settings_sound_clear_dialogue
        SoundMode.Night -> Res.string.audio_preset_night
        SoundMode.LoudClear -> Res.string.settings_sound_loud_clear
        SoundMode.Music -> Res.string.audio_preset_music
        SoundMode.BassBoost -> Res.string.audio_preset_bass
        SoundMode.Vocals -> Res.string.settings_sound_vocals
        SoundMode.Original -> Res.string.audio_preset_original
        SoundMode.Custom -> Res.string.audio_preset_custom
    },
)

/**
 * Compact 0..10 stepper + bar for Dialogue and Bass. Uses Role.Button step buttons (never a Switch
 * or RadioButton), touch/drag bar scrubbing, and Left/Right key stepping for TV remotes and keyboards.
 */
@Composable
private fun SoundLevelRow(
    id: String,
    label: String,
    value: Int,
    onChange: (Int) -> Unit,
) {
    val isTv = LocalFormFactor.current == FormFactor.Tv
    val minTarget = if (isTv) 56.dp else 48.dp
    val accent = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    val currentChange by rememberUpdatedState(onChange)
    val decLabel = stringResource(Res.string.settings_sound_decrease, label)
    val incLabel = stringResource(Res.string.settings_sound_increase, label)

    Column(
        Modifier.fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("sound-level:$id")
            .onPreviewKeyEvent { event ->
                val step = when (event.key) {
                    Key.DirectionLeft -> -1
                    Key.DirectionRight -> 1
                    else -> 0
                }
                if (step == 0) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) {
                    currentChange((value + step).coerceIn(0, CONTROL_MAX))
                }
                true
            }
            .focusable(),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                "$value / $CONTROL_MAX",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium, lineHeight = 20.sp),
                color = colors.onSurfaceVariant,
                modifier = Modifier.testTag("sound-level:$id:value"),
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StepButton(
                symbol = "−",
                description = decLabel,
                enabled = value > 0,
                minSize = minTarget,
                shape = shape,
                tag = "sound-level:$id:dec",
                onClick = { onChange((value - 1).coerceAtLeast(0)) },
            )
            Box(
                Modifier.weight(1f)
                    .height(minTarget)
                    .pointerInput(Unit) {
                        fun applyAt(x: Float) {
                            val next = ((x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) * CONTROL_MAX).roundToInt()
                            currentChange(next)
                        }
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            applyAt(down.position.x)
                            down.consume()
                            drag(down.id) { change ->
                                applyAt(change.position.x)
                                change.consume()
                            }
                        }
                    }
                    .drawBehind {
                        val barH = 6.dp.toPx()
                        val top = (size.height - barH) / 2f
                        val radius = CornerRadius(barH / 2f)
                        drawRoundRect(track, Offset(0f, top), Size(size.width, barH), radius)
                        val fraction = (value.coerceIn(0, CONTROL_MAX)) / CONTROL_MAX.toFloat()
                        if (fraction > 0f) {
                            drawRoundRect(accent, Offset(0f, top), Size(size.width * fraction, barH), radius)
                        }
                    },
            )
            StepButton(
                symbol = "+",
                description = incLabel,
                enabled = value < CONTROL_MAX,
                minSize = minTarget,
                shape = shape,
                tag = "sound-level:$id:inc",
                onClick = { onChange((value + 1).coerceAtMost(CONTROL_MAX)) },
            )
        }
    }
}

@Composable
private fun StepButton(
    symbol: String,
    description: String,
    enabled: Boolean,
    minSize: androidx.compose.ui.unit.Dp,
    shape: RoundedCornerShape,
    tag: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.defaultMinSize(minWidth = minSize, minHeight = minSize)
            .testTag(tag)
            .tvFocusRing(shape)
            .background(colors.surfaceVariant.copy(alpha = if (enabled) 0.45f else 0.18f), shape)
            .border(BorderStroke(1.dp, colors.outline.copy(alpha = if (enabled) 0.55f else 0.25f)), shape)
            .semantics { contentDescription = description }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            symbol,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Medium),
            color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.4f),
        )
    }
}

/** Settings, Playback, Screen rotation (phone only): three choices, remembered per OS user, with the hint about the system's auto-rotate. */
@Composable
private fun PlaybackSection(setting: ScreenRotationSetting) {
    var chosen by remember(setting) { mutableStateOf(setting.chosen) }
    SettingsHeading(stringResource(Res.string.settings_playback))
    val options = ScreenRotationSetting.choices.map { choice ->
        DropDownOption(
            choice,
            stringResource(
                when (choice) {
                    ScreenRotation.FollowPhone -> Res.string.settings_rotation_follow
                    ScreenRotation.LandscapeForVideo -> Res.string.settings_rotation_landscape
                    ScreenRotation.KeepUpright -> Res.string.settings_rotation_upright
                },
            ),
        )
    }
    SettingDropDown(
        "rotation", stringResource(Res.string.settings_rotation_title), options, chosen,
        onSelect = { chosen = it; setting.chosen = it },
        description = stringResource(Res.string.settings_rotation_hint),
    )
}

@Composable
private fun DeviceSettingRow(index: Int, setting: DeviceSetting) {
    var on by remember(setting) { mutableStateOf(setting.isOn()) }
    OnOffDropDown(
        "device.$index", stringResource(setting.label), on,
        onChange = { on = it; setting.set(it) },
        description = stringResource(setting.description),
    )
}

@Composable
private fun PluginsSection(manager: PluginManager) {
    SettingsHeading(stringResource(Res.string.settings_plugins))
    manager.plugins.forEach { info ->
        var on by remember(info.id) { mutableStateOf(manager.isOn(info.id)) }
        val note = when {
            info.problem == PluginProblem.WrongVersion -> stringResource(Res.string.settings_plugin_wrong_version)
            info.problem == PluginProblem.Unreadable -> stringResource(Res.string.settings_plugin_unreadable)
            info.file != null -> stringResource(Res.string.settings_plugin_added, info.file)
            else -> stringResource(Res.string.settings_plugin_built_in)
        }
        val canSwitch = info.problem == null
        OnOffDropDown(
            "plugin.${info.id}", info.nameResource?.let { stringResource(it) } ?: info.name, on && canSwitch,
            onChange = { on = it; manager.set(info.id, it) },
            description = note, descriptionIsProblem = info.problem != null, enabled = canSwitch,
        )
    }
    Text(stringResource(Res.string.settings_plugin_warning), style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp), modifier = Modifier.padding(top = 8.dp))
    Text(stringResource(Res.string.settings_plugin_restart), style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    TextButton(
        onClick = manager::openFolder,
        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp),
    ) { Text(stringResource(Res.string.settings_plugin_folder)) }
}

/** Settings, Diagnostics & Feedback (Spec 96 §2): 15-day fault journal toggle and 1-tap offline note form. */
@Composable
private fun LedgerSection(app: JaiPlayerState, ledger: IssueLedger) {
    val isTv = LocalFormFactor.current == FormFactor.Tv
    var journalEnabled by remember(ledger) { mutableStateOf(ledger.journalEnabled) }
    var noteKind by remember(ledger) { mutableStateOf(LedgerNoteKind.Bug) }
    var noteText by remember(ledger) { mutableStateOf("") }
    var feedback by remember(ledger) { mutableStateOf<NoteSubmitResult?>(null) }

    SettingsHeading(stringResource(Res.string.settings_ledger_title))
    OnOffDropDown(
        id = "ledger.journal",
        label = stringResource(Res.string.settings_ledger_journal_toggle),
        on = journalEnabled,
        onChange = { on ->
            journalEnabled = on
            ledger.setJournalEnabled(on)
        },
        description = stringResource(Res.string.settings_ledger_journal_hint),
    )
    Spacer(Modifier.height(6.dp))
    val kindOptions = listOf(
        DropDownOption(LedgerNoteKind.Bug, stringResource(Res.string.settings_ledger_kind_bug)),
        DropDownOption(LedgerNoteKind.UxPolish, stringResource(Res.string.settings_ledger_kind_ux_polish)),
        DropDownOption(LedgerNoteKind.Idea, stringResource(Res.string.settings_ledger_kind_idea)),
    )
    SettingDropDown(
        id = "ledger.note_kind",
        label = stringResource(Res.string.settings_ledger_note_kind),
        options = kindOptions,
        selected = noteKind,
        onSelect = {
            noteKind = it
            feedback = null
        },
    )
    Spacer(Modifier.height(6.dp))
    OutlinedTextField(
        value = noteText,
        onValueChange = {
            noteText = it.take(1024)
            feedback = null
        },
        placeholder = { Text(stringResource(Res.string.settings_ledger_note_placeholder)) },
        minLines = 2,
        maxLines = 4,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ledger:note_input")
            .tvFocusRing(RoundedCornerShape(8.dp)),
    )
    Spacer(Modifier.height(8.dp))
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            stringResource(Res.string.settings_ledger_offline_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        OutlinedButton(
            onClick = {
                val result = ledger.submitNote(
                    kind = noteKind,
                    text = noteText,
                    screenId = if (app.showSettings) "settings" else app.screen.name.lowercase(),
                )
                feedback = result
                if (result is NoteSubmitResult.Saved) noteText = ""
            },
            modifier = Modifier
                .defaultMinSize(minHeight = if (isTv) 56.dp else 48.dp)
                .testTag("ledger:submit")
                .tvFocusRing(RoundedCornerShape(24.dp)),
        ) {
            Text(stringResource(Res.string.settings_ledger_submit))
        }
    }
    feedback?.let { result ->
        val (message, isError) = when (result) {
            is NoteSubmitResult.Saved -> stringResource(Res.string.settings_ledger_saved) to false
            NoteSubmitResult.Empty -> stringResource(Res.string.settings_ledger_empty) to true
            NoteSubmitResult.RejectedSecret -> stringResource(Res.string.settings_ledger_secret_rejected) to true
            NoteSubmitResult.Failed -> stringResource(Res.string.settings_ledger_failed) to true
        }
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 6.dp).testTag("ledger:feedback"),
        )
    }
}

package com.ks.jaiplayer.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.common_close
import com.ks.jaiplayer.resources.common_language
import com.ks.jaiplayer.resources.common_language_english
import com.ks.jaiplayer.resources.common_language_hindi
import com.ks.jaiplayer.resources.common_settings
import com.ks.jaiplayer.resources.common_theme_dark
import com.ks.jaiplayer.resources.common_theme_light
import com.ks.jaiplayer.resources.common_theme_title
import com.ks.jaiplayer.resources.settings_appearance
import com.ks.jaiplayer.resources.settings_playback
import com.ks.jaiplayer.resources.settings_rotation_follow
import com.ks.jaiplayer.resources.settings_rotation_hint
import com.ks.jaiplayer.resources.settings_rotation_landscape
import com.ks.jaiplayer.resources.settings_rotation_title
import com.ks.jaiplayer.resources.settings_rotation_upright
import com.ks.jaiplayer.settings.ScreenRotationSetting
import com.ks.jaiplayer.settings.ThemeSetting
import com.ks.utility.playbackui.rotation.ScreenRotation
import com.ks.jaiplayer.settings.LanguageChoice
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.ks.jaiplayer.resources.settings_this_device
import com.ks.jaiplayer.resources.settings_general
import com.ks.jaiplayer.resources.settings_language_system
import com.ks.jaiplayer.resources.settings_theme_system
import com.ks.jaiplayer.resources.settings_plugin_folder
import com.ks.jaiplayer.resources.settings_plugin_restart
import com.ks.jaiplayer.resources.settings_plugin_warning
import com.ks.jaiplayer.resources.settings_plugin_unreadable
import com.ks.jaiplayer.resources.settings_plugin_wrong_version
import com.ks.jaiplayer.resources.settings_plugin_added
import com.ks.jaiplayer.resources.settings_plugin_built_in
import com.ks.jaiplayer.resources.settings_plugins
import org.jetbrains.compose.resources.stringResource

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
    AlertDialog(
        onDismissRequest = { app.showSettings = false },
        modifier = Modifier.tvSafeArea(),
        title = { Text(stringResource(Res.string.common_settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                GeneralSection(app)
                HorizontalDivider(Modifier.padding(vertical = 16.dp))
                AppearanceSection(app.host.theme)
                app.host.screenRotation?.let { setting ->
                    HorizontalDivider(Modifier.padding(vertical = 16.dp))
                    PlaybackSection(setting)
                }
                app.host.deviceSettings.takeIf { it.isNotEmpty() }?.let { settings ->
                    HorizontalDivider(Modifier.padding(vertical = 16.dp))
                    SettingsHeading(stringResource(Res.string.settings_this_device))
                    settings.forEachIndexed { index, setting -> DeviceSettingRow(index, setting) }
                }
                app.host.plugins?.let { manager ->
                    HorizontalDivider(Modifier.padding(vertical = 16.dp))
                    PluginsSection(manager)
                }
                app.updates?.let {
                    HorizontalDivider(Modifier.padding(vertical = 16.dp))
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

/** Settings, General, Language: a drop-down; "System language" says which language it follows now. */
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
}

/** Settings, Appearance, Theme: System default (saying light or dark now), Light and Dark, applied at once. Hidden where the app offers no choice. */
@Composable
private fun AppearanceSection(theme: ThemeSetting) {
    if (theme.choices.isEmpty()) return
    SettingsHeading(stringResource(Res.string.settings_appearance))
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
    Text(stringResource(Res.string.settings_plugin_warning), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
    Text(stringResource(Res.string.settings_plugin_restart), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    TextButton(onClick = manager::openFolder) { Text(stringResource(Res.string.settings_plugin_folder)) }
}

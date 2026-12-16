package com.ks.jaiplayer.settings

import com.ks.utility.playbackui.rotation.ScreenRotation

/**
 * Settings, Playback, Screen rotation (phone only): how the player turns. Kept per OS user in the
 * app's settings as ks-utility's [ScreenRotation.id]; anything unknown or damaged reads as the
 * default, "follow the phone".
 */
class ScreenRotationSetting(private val store: SettingsStore) {
    var chosen: ScreenRotation
        get() = ScreenRotation.fromId(store.getString(KEY))
        set(value) = store.putString(KEY, value.id)

    companion object {
        const val KEY = "screenRotation"

        /** The choices in the order Settings shows them. */
        val choices: List<ScreenRotation> = listOf(ScreenRotation.FollowPhone, ScreenRotation.LandscapeForVideo, ScreenRotation.KeepUpright)
    }
}

package com.ks.jaiplayer.settings

import com.ks.utility.playbackui.SoundMode
import com.ks.utility.playbackui.SoundSettings
import com.ks.utility.playbackui.SoundStore

/**
 * The Sound panel's choices, kept in the app's settings under the keys the audio-effects plugin
 * used, so a viewer's choices from earlier versions carry over.
 */
class SoundSettingsStore(private val store: SettingsStore) : SoundStore {

    override fun load(): SoundSettings {
        // Up to 1.13 the effects had a switch; off meant the sound as it is.
        val off = store.getString(PREFIX + "on") == "false"
        fun mode(key: String): SoundMode {
            val saved = store.getString(PREFIX + "mode.$key")
            return SoundMode.entries.firstOrNull { it.name == saved }
                ?: if (off) SoundMode.Original else EARLIER[store.getString(PREFIX + key)] ?: SoundMode.Auto
        }
        return SoundSettings(
            video = mode("video"),
            music = mode("music"),
            bass = store.getString(PREFIX + "bass")?.toIntOrNull()?.coerceIn(0, 10) ?: 0,
            dialogue = store.getString(PREFIX + "dialogue")?.toIntOrNull()?.coerceIn(0, 10) ?: 0,
            equalizer = store.getString(PREFIX + "custom")?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty(),
        )
    }

    override fun save(settings: SoundSettings) {
        store.putString(PREFIX + "mode.video", settings.video.name)
        store.putString(PREFIX + "mode.music", settings.music.name)
        store.putString(PREFIX + "bass", settings.bass.toString())
        store.putString(PREFIX + "dialogue", settings.dialogue.toString())
        store.putString(PREFIX + "custom", settings.equalizer.joinToString(","))
    }

    /**
     * TV only: whether Dolby / DTS audio should be decoded to PCM so Night mode and Clear dialogue
     * work, rather than passed through encoded to a soundbar or receiver. Defaults to `true`.
     */
    fun tvPreferEffectsOverPassthrough(): Boolean =
        store.getString(TV_PREFER_EFFECTS_KEY) != "false"

    fun setTvPreferEffectsOverPassthrough(prefer: Boolean) {
        store.putString(TV_PREFER_EFFECTS_KEY, prefer.toString())
    }

    companion object {
        const val TV_PREFER_EFFECTS_KEY = "sound.tv_prefer_effects_over_passthrough"
        private const val PREFIX = "plugin.audio-effects."

        /** The earlier presets' saved ids. */
        val EARLIER: Map<String?, SoundMode> = mapOf(
            "original" to SoundMode.Original, "bass" to SoundMode.BassBoost, "music" to SoundMode.Music,
            "cinema" to SoundMode.Cinema, "dialogue" to SoundMode.ClearDialogue, "loud" to SoundMode.LoudClear,
            "night" to SoundMode.Night, "vocal" to SoundMode.Vocals, "custom" to SoundMode.Custom,
        )
    }
}

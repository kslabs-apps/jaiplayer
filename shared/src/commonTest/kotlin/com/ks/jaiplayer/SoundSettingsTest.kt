package com.ks.jaiplayer

import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.settings.SoundSettingsStore
import com.ks.utility.playbackui.SoundMode
import com.ks.utility.playbackui.SoundSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class SoundSettingsTest {
    @Test fun nothingSavedIsAutomatic() = assertEquals(SoundSettings(), SoundSettingsStore(MemorySettingsStore()).load())

    @Test fun savedChoicesComeBack() {
        val store = SoundSettingsStore(MemorySettingsStore())
        val chosen = SoundSettings(SoundMode.Night, SoundMode.Vocals, bass = 3, dialogue = 7, equalizer = listOf(-12, 0, 5))
        store.save(chosen)
        assertEquals(chosen, store.load())
    }

    @Test fun anEarlierVersionsChoicesCarryOver() {
        val settings = MemorySettingsStore()
        settings.putString("plugin.audio-effects.video", "dialogue")
        settings.putString("plugin.audio-effects.music", "bass")
        settings.putString("plugin.audio-effects.bass", "4")
        settings.putString("plugin.audio-effects.custom", "1,-2,3")
        assertEquals(
            SoundSettings(SoundMode.ClearDialogue, SoundMode.BassBoost, bass = 4, equalizer = listOf(1, -2, 3)),
            SoundSettingsStore(settings).load(),
        )
    }

    @Test fun effectsSwitchedOffStayOff() {
        val settings = MemorySettingsStore()
        settings.putString("plugin.audio-effects.on", "false")
        settings.putString("plugin.audio-effects.video", "cinema")
        val loaded = SoundSettingsStore(settings).load()
        assertEquals(SoundMode.Original to SoundMode.Original, loaded.video to loaded.music)
    }

    @Test fun tvPreferEffectsOverPassthroughDefaultsTrueAndPersistsToggle() {
        val settings = MemorySettingsStore()
        val store = SoundSettingsStore(settings)
        assertEquals(true, store.tvPreferEffectsOverPassthrough())
        store.setTvPreferEffectsOverPassthrough(false)
        assertEquals("false", settings.getString(SoundSettingsStore.TV_PREFER_EFFECTS_KEY))
        assertEquals(false, SoundSettingsStore(settings).tvPreferEffectsOverPassthrough())
        store.setTvPreferEffectsOverPassthrough(true)
        assertEquals("true", settings.getString(SoundSettingsStore.TV_PREFER_EFFECTS_KEY))
        assertEquals(true, SoundSettingsStore(settings).tvPreferEffectsOverPassthrough())
    }
}

package com.ks.jaiplayer

import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.settings.ScreenRotationSetting
import com.ks.utility.playbackui.PlayerEvent
import com.ks.utility.playbackui.rotation.DeviceOrientation
import com.ks.utility.playbackui.rotation.OrientationRequest
import com.ks.utility.playbackui.rotation.PlayerRotation
import com.ks.utility.playbackui.rotation.ScreenRotation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Settings, Playback, Screen rotation on the phone (the turning itself is ks-utility's, tested there). */
class ScreenRotationSettingTest {
    @Test fun theDefaultFollowsThePhone() = assertEquals(ScreenRotation.FollowPhone, ScreenRotationSetting(MemorySettingsStore()).chosen)

    @Test fun eachChoiceIsRemembered() {
        val store = MemorySettingsStore()
        ScreenRotationSetting.choices.forEach { choice ->
            ScreenRotationSetting(store).chosen = choice
            assertEquals(choice, ScreenRotationSetting(store).chosen)
        }
    }

    @Test fun theChoicesAreTheThreeInSettingsOrder() = assertEquals(
        listOf("follow", "landscape", "upright"), ScreenRotationSetting.choices.map { it.id },
    )

    @Test fun anUnknownOrDamagedValueReadsAsFollowThePhone() {
        val store = MemorySettingsStore()
        store.putString(ScreenRotationSetting.KEY, "sideways-ish")
        assertEquals(ScreenRotation.FollowPhone, ScreenRotationSetting(store).chosen)
    }

    @Test fun theChoiceDecidesTheOrientationAskedFor() {
        fun request(choice: ScreenRotation, video: Boolean = true) = PlayerRotation(setting = choice, video = video).request
        assertEquals(OrientationRequest.FollowSystem, request(ScreenRotation.FollowPhone))
        assertEquals(OrientationRequest.SensorLandscape, request(ScreenRotation.LandscapeForVideo))
        assertEquals(OrientationRequest.FollowSystem, request(ScreenRotation.LandscapeForVideo, video = false))
        assertEquals(OrientationRequest.Portrait, request(ScreenRotation.KeepUpright))
    }

    @Test fun theRotateButtonTurnsEvenWithTheSystemsAutoRotateOffAndBackLeavesFullScreenFirst() {
        var turn = PlayerRotation(setting = ScreenRotation.FollowPhone, systemAutoRotate = false)
            .withShown(DeviceOrientation.Portrait)
        turn = turn.handle(PlayerEvent.Rotate)!!
        assertEquals(OrientationRequest.SensorLandscape, turn.request)
        turn = turn.withShown(DeviceOrientation.Landscape)
        assertTrue(turn.fullScreen)
        assertTrue(turn.showsAutoRotateHint)
        // Back from the sideways screen goes upright, not out of the player.
        val back = turn.handle(PlayerEvent.Close)
        assertEquals(OrientationRequest.Portrait, back!!.request)
        // Upright, Back leaves the player (the app's own to handle).
        assertFalse(PlayerRotation().withShown(DeviceOrientation.Portrait).handle(PlayerEvent.Close) != null)
    }
}

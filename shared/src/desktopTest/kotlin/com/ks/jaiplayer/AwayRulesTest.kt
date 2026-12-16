package com.ks.jaiplayer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The callback orders are those Android gave on an API 36 phone. */
class AwayRulesTest {
    private val rules = AwayRules().apply { onResumed(true) }

    private fun pauseIfDue(pictureInPicture: Boolean = false, multiWindow: Boolean = false) {
        if (rules.shouldPause(pictureInPicture, multiWindow)) rules.paused()
    }

    @Test fun inUseNothingHappens() {
        assertNull(rules.pauseDelayMs())
        assertFalse(rules.shouldPause(pictureInPicture = false, multiWindow = false))
        assertFalse(rules.takeResumeOnReturn())
    }

    // issue: JP-002
    @Test fun theShadePausesAndPlaysOnWhenItCloses() {
        rules.onFocus(false)
        assertEquals(NO_FOCUS_PAUSE_MS, rules.pauseDelayMs())
        pauseIfDue()
        assertTrue(rules.held)
        assertFalse(rules.takeResumeOnReturn(), "still covered")
        rules.onFocus(true)
        assertTrue(rules.takeResumeOnReturn())
        assertFalse(rules.takeResumeOnReturn(), "once")
    }

    // issue: JP-001
    @Test fun theAppSwitcherStaysPausedOnReturn() {
        rules.onTopResumed(false)
        assertEquals(NOT_TOP_PAUSE_MS, rules.pauseDelayMs())
        rules.onFocus(false)
        assertEquals(NO_FOCUS_PAUSE_MS, rules.pauseDelayMs())
        pauseIfDue()
        rules.onTopResumed(true)
        rules.onFocus(true)
        assertFalse(rules.takeResumeOnReturn())
        assertFalse(rules.held)
    }

    // issue: JP-001
    @Test fun theAppSwitcherThatTakesTheFocusFirstAlsoStaysPaused() {
        rules.onFocus(false)
        pauseIfDue()
        rules.onTopResumed(false)
        rules.onTopResumed(true)
        rules.onFocus(true)
        assertFalse(rules.takeResumeOnReturn())
    }

    /** The Pixel gives the switcher no more than a focus loss; the system's notice comes first. */
    // issue: JP-003
    @Test fun theAppSwitcherThatOnlyTakesTheFocusStaysPaused() {
        rules.onHomeOrRecents()
        rules.onFocus(false)
        pauseIfDue()
        rules.onFocus(true)
        assertFalse(rules.takeResumeOnReturn())
        assertFalse(rules.held)
    }

    // issue: JP-003
    @Test fun theAppSwitcherOpenedOverTheShadeStaysPaused() {
        rules.onFocus(false)
        pauseIfDue()
        rules.onHomeOrRecents()
        rules.onFocus(true)
        assertFalse(rules.takeResumeOnReturn())
    }

    // issue: JP-003
    @Test fun theShadeAfterAReturnFromTheAppSwitcherPlaysOn() {
        rules.onHomeOrRecents()
        rules.onFocus(false)
        rules.onFocus(true)
        assertFalse(rules.takeResumeOnReturn())
        rules.onFocus(false)
        pauseIfDue()
        rules.onFocus(true)
        assertTrue(rules.takeResumeOnReturn())
    }

    @Test fun homeStillPlaysOnInPictureInPicture() {
        rules.onHomeOrRecents()
        rules.onFocus(false)
        pauseIfDue()
        assertTrue(rules.takeResumeInPictureInPicture())
    }

    // issue: JP-002
    @Test fun leavingForAnotherScreenStaysPaused() {
        rules.onFocus(false)
        pauseIfDue()
        rules.onResumed(false)
        rules.onStopped()
        rules.onResumed(true)
        rules.onFocus(true)
        assertFalse(rules.takeResumeOnReturn())
    }

    @Test fun homeIntoPictureInPictureNeverPauses() {
        rules.onTopResumed(false)
        rules.onResumed(false)
        rules.onFocus(false)
        pauseIfDue(pictureInPicture = true)
        assertFalse(rules.held)
    }

    @Test fun pictureInPictureThatComesAfterThePausePlaysOn() {
        rules.onFocus(false)
        pauseIfDue()
        rules.onTopResumed(false)
        rules.onResumed(false)
        assertTrue(rules.takeResumeInPictureInPicture())
        assertFalse(rules.takeResumeInPictureInPicture(), "once")
    }

    @Test fun aSharedScreenGoesOn() {
        rules.onFocus(false)
        pauseIfDue(multiWindow = true)
        assertFalse(rules.held)
    }
}

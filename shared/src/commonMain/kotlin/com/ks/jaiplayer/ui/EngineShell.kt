package com.ks.jaiplayer.ui

import com.ks.utility.playbackengine.player.PlayerEngine
import kotlinx.coroutines.flow.StateFlow

/**
 * Implemented by a [PlayerEngine] wrapper that initializes its underlying platform engine lazily
 * after the first frame paints. UI surfaces such as `VideoSurface` observe [resolvedEngine] so
 * they switch to the real platform engine (e.g. `VlcPlayerEngine`) as soon as it attaches.
 */
interface EngineShell {
    val resolvedEngine: StateFlow<PlayerEngine?>
}

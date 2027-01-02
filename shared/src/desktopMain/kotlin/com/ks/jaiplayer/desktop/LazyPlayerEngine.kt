package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.ui.EngineShell
import com.ks.utility.playbackengine.audio.AudioChain
import com.ks.utility.playbackengine.audio.AudioSupport
import com.ks.utility.playbackengine.player.EncryptedMediaSource
import com.ks.utility.playbackengine.player.MediaRef
import com.ks.utility.playbackengine.player.PlaybackCapabilities
import com.ks.utility.playbackengine.player.PlaybackState
import com.ks.utility.playbackengine.player.PlaybackStatus
import com.ks.utility.playbackengine.player.PlayerEngine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Defers creation of the real desktop playback engine (loading libVLC and calling `libvlc_new`)
 * until after the first Home frame paints, running [factory] asynchronously on [loadDispatcher].
 *
 * Calls made before the delegate attaches are kept in order and replayed on attach. Calling [open]
 * triggers initialization immediately if it has not already started.
 */
class LazyPlayerEngine(
    private val loadScope: CoroutineScope,
    private val loadDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val initialAudioSupport: AudioSupport = AudioSupport.Equalizer,
    private val factory: () -> PlayerEngine,
) : PlayerEngine, EngineShell {
    private class PendingBatch(
        val sourcesToRegister: List<EncryptedMediaSource>,
        val effectsToApply: Pair<AudioChain?, AudioChain?>?,
        val compareToApply: Boolean?,
        val preferEffectsToApply: Boolean?,
        val hudVisibleToApply: Boolean?,
        val volumeToApply: Int?,
        val mutedToApply: Boolean?,
        val speedToApply: Float?,
        val actionsToReplay: List<(PlayerEngine) -> Unit>,
    )

    private val lock = Any()
    private var delegate: PlayerEngine? = null
    private var started = false
    private var attaching = false
    private var released = false
    private var stateForwardJob: Job? = null

    private val encryptedSources = linkedMapOf<String, EncryptedMediaSource>()
    private var hasPendingEffects = false
    private var pendingVideoEffects: AudioChain? = null
    private var pendingMusicEffects: AudioChain? = null
    private var pendingCompareOriginal: Boolean? = null
    private var pendingPreferEffectsOverPassthrough: Boolean? = null
    private var pendingHudVisible: Boolean? = null
    private var pendingVolume: Int? = null
    private var pendingMuted: Boolean? = null
    private var pendingSpeed: Float? = null
    private val pendingActions = mutableListOf<(PlayerEngine) -> Unit>()

    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state

    private val _resolvedEngine = MutableStateFlow<PlayerEngine?>(null)
    override val resolvedEngine: StateFlow<PlayerEngine?> = _resolvedEngine

    /** True once initialization has been triggered (by [ensureStarted] or [open]). */
    val isStarted: Boolean get() = synchronized(lock) { started }

    /** Starts loading the real engine on [loadDispatcher] if not already started or released. */
    fun ensureStarted() {
        synchronized(lock) {
            if (started || released) return
            started = true
        }
        loadScope.launch(loadDispatcher) {
            val real = factory()
            var shouldRelease = false
            // Drain all queued settings/actions before publishing delegate = real so a call
            // arriving during attachment cannot race ahead of (and be overwritten by) an older
            // queued action. Never hold lock while invoking real.
            while (true) {
                val batch: PendingBatch? = synchronized(lock) {
                    if (released) {
                        shouldRelease = true
                        return@synchronized null
                    }
                    val hasPending = encryptedSources.isNotEmpty() ||
                        hasPendingEffects ||
                        pendingCompareOriginal != null ||
                        pendingPreferEffectsOverPassthrough != null ||
                        pendingHudVisible != null ||
                        pendingVolume != null ||
                        pendingMuted != null ||
                        pendingSpeed != null ||
                        pendingActions.isNotEmpty()
                    if (!hasPending) {
                        delegate = real
                        _resolvedEngine.value = real
                        return@synchronized null
                    }
                    attaching = true
                    val drained = PendingBatch(
                        sourcesToRegister = encryptedSources.values.toList(),
                        effectsToApply = if (hasPendingEffects) pendingVideoEffects to pendingMusicEffects else null,
                        compareToApply = pendingCompareOriginal,
                        preferEffectsToApply = pendingPreferEffectsOverPassthrough,
                        hudVisibleToApply = pendingHudVisible,
                        volumeToApply = pendingVolume,
                        mutedToApply = pendingMuted,
                        speedToApply = pendingSpeed,
                        actionsToReplay = pendingActions.toList(),
                    )
                    encryptedSources.clear()
                    hasPendingEffects = false
                    pendingVideoEffects = null
                    pendingMusicEffects = null
                    pendingCompareOriginal = null
                    pendingPreferEffectsOverPassthrough = null
                    pendingHudVisible = null
                    pendingVolume = null
                    pendingMuted = null
                    pendingSpeed = null
                    pendingActions.clear()
                    drained
                }
                if (batch == null) {
                    break
                }
                batch.sourcesToRegister.forEach(real::registerEncryptedSource)
                batch.effectsToApply?.let { (video, music) -> real.setAudioEffects(video, music) }
                batch.compareToApply?.let(real::compareOriginal)
                batch.preferEffectsToApply?.let(real::setPreferEffectsOverPassthrough)
                batch.hudVisibleToApply?.let(real::setHudVisible)
                batch.volumeToApply?.let(real::setVolume)
                batch.mutedToApply?.let(real::setMuted)
                batch.speedToApply?.let(real::setSpeed)
                batch.actionsToReplay.forEach { it(real) }
            }
            if (shouldRelease) {
                real.release()
                return@launch
            }
            if (synchronized(lock) { released }) {
                return@launch
            }
            _state.value = real.state.value
            val job = loadScope.launch(loadDispatcher) {
                real.state.collect { _state.value = it }
            }
            synchronized(lock) {
                if (released) {
                    job.cancel()
                } else {
                    stateForwardJob = job
                }
            }
        }
    }

    private fun currentOrQueue(action: (PlayerEngine) -> Unit): Boolean {
        val current = synchronized(lock) {
            if (released) return true
            delegate ?: run {
                pendingActions += action
                null
            }
        }
        if (current != null) {
            action(current)
            return true
        }
        return false
    }

    override fun open(media: MediaRef, startPositionMs: Long) {
        val current = synchronized(lock) {
            if (released) return
            delegate ?: run {
                pendingActions.clear()
                pendingActions += { it.open(media, startPositionMs) }
                _state.value = _state.value.copy(
                    media = media,
                    status = PlaybackStatus.Opening,
                    positionMs = startPositionMs,
                    durationMs = 0L,
                    error = null,
                )
                null
            }
        }
        if (current != null) {
            current.open(media, startPositionMs)
        } else {
            ensureStarted()
        }
    }

    override fun open(source: EncryptedMediaSource, startPositionMs: Long) {
        registerEncryptedSource(source)
        open(source.toMediaRef(), startPositionMs)
    }

    override fun registerEncryptedSource(source: EncryptedMediaSource) {
        val current = synchronized(lock) {
            if (released) return
            delegate ?: run {
                encryptedSources[source.uri] = source
                null
            }
        }
        current?.registerEncryptedSource(source)
    }

    override fun unregisterEncryptedSource(uri: String) {
        val current = synchronized(lock) {
            if (released) return
            delegate ?: run {
                encryptedSources.remove(uri)
                null
            }
        }
        current?.unregisterEncryptedSource(uri)
    }

    override fun play() { currentOrQueue { it.play() } }
    override fun pause() { currentOrQueue { it.pause() } }
    override fun seekTo(positionMs: Long) { currentOrQueue { it.seekTo(positionMs) } }

    override fun setVolume(volume: Int) {
        val current = synchronized(lock) {
            if (released) return
            delegate ?: run {
                pendingVolume = volume
                null
            }
        }
        current?.setVolume(volume)
    }

    override fun setMuted(muted: Boolean) {
        val current = synchronized(lock) {
            if (released) return
            delegate ?: run {
                pendingMuted = muted
                null
            }
        }
        current?.setMuted(muted)
    }

    override fun setSpeed(speed: Float) {
        val current = synchronized(lock) {
            if (released) return
            delegate ?: run {
                pendingSpeed = speed
                null
            }
        }
        current?.setSpeed(speed)
    }

    override fun selectAudioTrack(id: Int) { currentOrQueue { it.selectAudioTrack(id) } }
    override fun selectSubtitleTrack(id: Int?) { currentOrQueue { it.selectSubtitleTrack(id) } }
    override fun addSubtitle(uri: String) { currentOrQueue { it.addSubtitle(uri) } }
    override fun setSubtitleDelay(delayMs: Long) { currentOrQueue { it.setSubtitleDelay(delayMs) } }
    override fun setAudioDelay(delayMs: Long) { currentOrQueue { it.setAudioDelay(delayMs) } }
    override fun stepFrameForward() { currentOrQueue { it.stepFrameForward() } }
    override fun stepFrameBack() { currentOrQueue { it.stepFrameBack() } }

    override fun takeSnapshot(filePath: String): Boolean =
        synchronized(lock) { delegate }?.takeSnapshot(filePath) ?: false

    override fun lastSnapshotError(): String? =
        synchronized(lock) { delegate }?.lastSnapshotError() ?: "Player is not ready"

    override fun capabilities(): PlaybackCapabilities =
        synchronized(lock) { delegate }?.capabilities() ?: PlaybackCapabilities()

    override val audioSupport: AudioSupport
        get() = synchronized(lock) { delegate }?.audioSupport ?: initialAudioSupport

    override fun setAudioEffects(video: AudioChain?, music: AudioChain?) {
        val current = synchronized(lock) {
            if (released) return
            delegate ?: run {
                hasPendingEffects = true
                pendingVideoEffects = video
                pendingMusicEffects = music
                null
            }
        }
        current?.setAudioEffects(video, music)
    }

    override fun compareOriginal(held: Boolean) {
        val current = synchronized(lock) {
            if (released) return
            delegate ?: run {
                pendingCompareOriginal = held
                null
            }
        }
        current?.compareOriginal(held)
    }

    override fun setPreferEffectsOverPassthrough(prefer: Boolean) {
        val current = synchronized(lock) {
            if (released) return
            delegate ?: run {
                pendingPreferEffectsOverPassthrough = prefer
                null
            }
        }
        current?.setPreferEffectsOverPassthrough(prefer)
    }

    override fun setHudVisible(visible: Boolean) {
        val current = synchronized(lock) {
            if (released) return
            delegate ?: run {
                pendingHudVisible = visible
                null
            }
        }
        current?.setHudVisible(visible)
    }

    override fun stop() {
        val current = synchronized(lock) {
            if (released) return
            delegate ?: run {
                pendingActions.clear()
                if (attaching) pendingActions += { it.stop() }
                _state.value = PlaybackState()
                null
            }
        }
        current?.stop()
    }

    override fun release() {
        val toRelease: PlayerEngine?
        val jobToCancel: Job?
        synchronized(lock) {
            if (released) return
            released = true
            pendingActions.clear()
            encryptedSources.clear()
            toRelease = delegate
            delegate = null
            _resolvedEngine.value = null
            jobToCancel = stateForwardJob
            stateForwardJob = null
        }
        jobToCancel?.cancel()
        toRelease?.release()
    }
}

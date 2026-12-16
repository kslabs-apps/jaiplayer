package com.ks.jaiplayer.android

import com.ks.utility.playbackengine.android.ExoPlayerEngine
import android.content.Context
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.Player
import com.ks.jaiplayer.player.SongTags
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * The media session of both Android apps: Bluetooth and headset buttons, the TV remote's media
 * keys and the Google Assistant ("pause", "skip forward"), the play/pause button in
 * picture-in-picture and the TV's now-playing card reach the player through it.
 *
 * ExoPlayer holds one item; the series playlist is the app's, so "next" and "previous" go to
 * [onNext] and [onPrevious], offered only while [hasNext] / [hasPrevious].
 */
class PlayerSession(
    context: Context,
    engine: ExoPlayerEngine,
    private val hasNext: () -> Boolean,
    private val hasPrevious: () -> Boolean,
    private val onNext: () -> Unit,
    private val onPrevious: () -> Unit,
    /** What the playing song's file says about itself, by its URI; null while unread or for a video. */
    private val songTags: (String) -> SongTags? = { null },
) {
    private val player = SeriesPlayer(engine.player)
    private val session = MediaSession.Builder(context, player).setId("jaiplayer").build()

    /** The Media3 session, also hosted by [PlaybackService] while audio plays in the background. */
    val mediaSession: MediaSession get() = session

    /** Call when the playlist changes, so the session offers next/previous correctly. */
    fun playlistChanged() = player.refresh()

    fun release() {
        session.release()
    }

    private inner class SeriesPlayer(player: Player) : ForwardingSimpleBasePlayer(player) {
        fun refresh() = invalidateState()

        override fun getState(): State {
            val state = super.getState()
            val commands = state.availableCommands.buildUpon()
                .removeAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                .removeAll(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            if (hasNext()) commands.addAll(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            if (hasPrevious()) commands.addAll(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            return state.buildUpon().setAvailableCommands(commands.build()).setPlaylist(withSongTags(state.playlist)).build()
        }

        /** The notification, lock screen and Bluetooth show the song's tags, with its cover. */
        private fun withSongTags(items: List<SimpleBasePlayer.MediaItemData>): List<SimpleBasePlayer.MediaItemData> = items.map { item ->
            val uri = item.mediaItem.localConfiguration?.uri?.toString() ?: return@map item
            val tags = songTags(uri) ?: return@map item
            val data = MediaMetadata.Builder().populate(item.mediaMetadata ?: item.mediaItem.mediaMetadata)
            tags.title?.let { data.setTitle(it).setDisplayTitle(it) }
            tags.artist?.let { data.setArtist(it) }
            tags.album?.let { data.setAlbumTitle(it) }
            tags.art?.let { data.setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) }
            item.buildUpon().setMediaMetadata(data.build()).build()
        }

        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> = when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> done { onNext() }
            Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> done { onPrevious() }
            else -> super.handleSeek(mediaItemIndex, positionMs, seekCommand)
        }

        private fun done(action: () -> Unit): ListenableFuture<*> {
            action()
            return Futures.immediateVoidFuture()
        }
    }
}

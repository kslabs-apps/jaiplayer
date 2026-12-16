package com.ks.jaiplayer.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.ks.jaiplayer.player.SongTags
import com.ks.jaiplayer.player.TagParser
import com.ks.jaiplayer.player.TagReader
import com.ks.jaiplayer.player.cleanTag
import com.ks.utility.playbackengine.player.MediaRef
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Song tags from the system's MediaMetadataRetriever, so no library is added. The cover is scaled
 * down to 512 pixels: the notification passes it through the system, which limits its size.
 */
class AndroidTagReader(private val context: Context) : TagReader {
    override fun read(media: MediaRef, withArt: Boolean): SongTags? {
        val uri = Uri.parse(media.uri)
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val art = if (withArt) retriever.embeddedPicture?.let(::scaled) ?: beside(uri) else null
            SongTags(
                cleanTag(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)),
                cleanTag(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)),
                cleanTag(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)),
                art,
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** folder.jpg or cover.jpg beside a file the app can open by path (a content URI hides its folder). */
    private fun beside(uri: Uri): ByteArray? {
        val file = uri.takeIf { it.scheme == "file" }?.path?.let(::File) ?: return null
        return TagParser.folderArt(file)?.let(::scaled)
    }

    private fun scaled(bytes: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= MAX_SIDE && bounds.outHeight / (sample * 2) >= MAX_SIDE) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private companion object { const val MAX_SIDE = 512 }
}

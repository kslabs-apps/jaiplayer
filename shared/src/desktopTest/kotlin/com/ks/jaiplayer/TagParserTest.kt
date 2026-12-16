package com.ks.jaiplayer

import com.ks.jaiplayer.player.Playlist
import com.ks.jaiplayer.player.SongTags
import com.ks.jaiplayer.player.TagParser
import com.ks.jaiplayer.player.episodeListOf
import com.ks.utility.playbackengine.player.MediaRef
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TagParserTest {
    private val dir: File = Files.createTempDirectory("tags").toFile().also { it.deleteOnExit() }
    private val cover = byteArrayOf(1, 2, 3, 4, 5)

    private fun be32(n: Int) = ByteBuffer.allocate(4).putInt(n).array()
    private fun synch(n: Int) = byteArrayOf(((n shr 21) and 0x7F).toByte(), ((n shr 14) and 0x7F).toByte(), ((n shr 7) and 0x7F).toByte(), (n and 0x7F).toByte())

    private fun id3Frame(id: String, body: ByteArray) = id.toByteArray() + synch(body.size) + byteArrayOf(0, 0) + body
    private fun text(s: String) = byteArrayOf(3) + s.toByteArray()

    @Test fun anMp3ReadsTitleArtistAlbumAndCover() {
        val frames = id3Frame("TIT2", text("Monsoon Evening")) + id3Frame("TPE1", text("Asha Rao")) + id3Frame("TALB", text("First Rain")) +
            id3Frame("APIC", byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, 3) + "front".toByteArray() + byteArrayOf(0) + cover)
        val file = File(dir, "a.mp3").apply { writeBytes("ID3".toByteArray() + byteArrayOf(4, 0, 0) + synch(frames.size) + frames + ByteArray(50)) }
        val tags = TagParser.read(file)!!
        assertEquals(listOf("Monsoon Evening", "Asha Rao", "First Rain"), listOf(tags.title, tags.artist, tags.album))
        assertContentEquals(cover, tags.art)
        assertNull(TagParser.read(file, withArt = false)!!.art)
    }

    @Test fun aFlacReadsItsVorbisCommentAndPicture() {
        val vorbis = ByteArrayOutputStream().apply {
            fun le(n: Int) = write(byteArrayOf(n.toByte(), (n shr 8).toByte(), 0, 0))
            le(1); write("x".toByteArray()); le(3)
            listOf("TITLE=River Road", "artist=Asha Rao", "ALBUM=First Rain").forEach { le(it.length); write(it.toByteArray()) }
        }.toByteArray()
        val picture = be32(3) + be32(10) + "image/jpeg".toByteArray() + be32(0) + ByteArray(16) + be32(cover.size) + cover
        fun block(type: Int, last: Boolean, body: ByteArray) = byteArrayOf((type or if (last) 0x80 else 0).toByte(), (body.size shr 16).toByte(), (body.size shr 8).toByte(), body.size.toByte()) + body
        val file = File(dir, "b.flac").apply { writeBytes("fLaC".toByteArray() + block(0, false, ByteArray(34)) + block(4, false, vorbis) + block(6, true, picture)) }
        val tags = TagParser.read(file)!!
        assertEquals(listOf("River Road", "Asha Rao", "First Rain"), listOf(tags.title, tags.artist, tags.album))
        assertContentEquals(cover, tags.art)
    }

    @Test fun anM4aReadsItsItems() {
        fun box(type: String, body: ByteArray) = be32(8 + body.size) + type.toByteArray(Charsets.ISO_8859_1) + body
        fun item(type: String, value: ByteArray) = box(type, box("data", ByteArray(8) + value))
        val ilst = box("ilst", item("©nam", "Kalyani".toByteArray()) + item("©ART", "Asha Rao".toByteArray()) + item("covr", cover))
        val moov = box("moov", box("udta", box("meta", ByteArray(4) + ilst)))
        val file = File(dir, "c.m4a").apply { writeBytes(box("ftyp", "M4A ".toByteArray()) + box("mdat", ByteArray(100)) + moov) }
        val tags = TagParser.read(file)!!
        assertEquals("Kalyani", tags.title)
        assertEquals("Asha Rao", tags.artist)
        assertNull(tags.album)
        assertContentEquals(cover, tags.art)
    }

    @Test fun withoutEmbeddedArtACoverFileBesideItIsUsed() {
        val album = File(dir, "album").apply { mkdirs() }
        File(album, "Folder.JPG").writeBytes(cover)
        val file = File(album, "d.mp3").apply { writeBytes("ID3".toByteArray() + byteArrayOf(4, 0, 0) + synch(0) + ByteArray(20)) }
        // An empty tag and no picture of its own: the folder's cover is all there is.
        assertContentEquals(cover, TagParser.read(file)!!.art)
        assertNull(TagParser.read(File(dir, "missing.mp3")))
    }

    @Test fun theQueueShowsTagsWhereKnownAndFileNamesElsewhere() {
        val a = MediaRef("file:///m/a.mp3", "a.mp3")
        val b = MediaRef("file:///m/b.mp3", "b.mp3")
        val list = episodeListOf(Playlist(listOf(a, b)), { if (it == a.uri) SongTags("Monsoon", "Asha", "Rain") else null })!!
        assertEquals("Monsoon", list.items[0].title)
        assertEquals("Asha", list.items[0].song?.artist)
        assertEquals("b.mp3", list.items[1].title)
        assertNull(list.items[1].song?.artist)
    }
}

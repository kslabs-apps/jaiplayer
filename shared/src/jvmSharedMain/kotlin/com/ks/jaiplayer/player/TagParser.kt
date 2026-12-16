package com.ks.jaiplayer.player

import java.io.File
import java.io.RandomAccessFile

/**
 * Reads title, artist, album and cover from a song file without a library: ID3v2 (mp3), FLAC and
 * MP4 (m4a). Any other type, or a file it cannot make sense of, gives null and the player keeps
 * the file name. Desktop only; Android asks MediaMetadataRetriever.
 */
object TagParser {
    private const val MAX_BLOCK = 16 * 1024 * 1024

    fun read(file: File, withArt: Boolean = true): SongTags? = runCatching {
        val tags = when (file.extension.lowercase()) {
            "mp3" -> RandomAccessFile(file, "r").use { id3(it) }
            "flac" -> RandomAccessFile(file, "r").use { flac(it) }
            "m4a", "mp4", "alac", "aac" -> RandomAccessFile(file, "r").use { mp4(it) }
            else -> null
        }
        val art = if (withArt) tags?.art ?: folderArt(file) else null
        tags?.let { SongTags(it.title, it.artist, it.album, art) } ?: art?.let { SongTags(null, null, null, it) }
    }.getOrNull()

    /** cover / folder / front (jpg, jpeg, png) beside [file], any letter case. */
    fun folderArt(file: File): ByteArray? {
        val names = file.absoluteFile.parentFile?.listFiles() ?: return null
        val wanted = listOf("cover", "folder", "front")
        val picture = wanted.firstNotNullOfOrNull { base ->
            names.firstOrNull { it.isFile && it.nameWithoutExtension.lowercase() == base && it.extension.lowercase() in setOf("jpg", "jpeg", "png") }
        } ?: return null
        return picture.takeIf { it.length() in 1..MAX_BLOCK }?.readBytes()
    }

    // ---- ID3v2.3 / 2.4 ------------------------------------------------------------------------

    private fun id3(f: RandomAccessFile): SongTags? {
        val head = ByteArray(10)
        f.readFully(head)
        if (String(head, 0, 3, Charsets.ISO_8859_1) != "ID3") return null
        val version = head[3].toInt()
        if (version != 3 && version != 4) return null
        val size = synchsafe(head, 6)
        if (size <= 0 || size > MAX_BLOCK) return null
        val tag = ByteArray(size)
        f.readFully(tag)
        var title: String? = null; var artist: String? = null; var album: String? = null; var art: ByteArray? = null
        var at = 0
        // The extended header, when there is one, comes first.
        if (head[5].toInt() and 0x40 != 0 && tag.size >= 4) at = if (version == 4) synchsafe(tag, 0) else 4 + be32(tag, 0)
        while (at + 10 <= tag.size && tag[at].toInt() != 0) {
            val id = String(tag, at, 4, Charsets.ISO_8859_1)
            val len = if (version == 4) synchsafe(tag, at + 4) else be32(tag, at + 4)
            val start = at + 10
            if (len < 0 || start + len > tag.size) break
            val body = tag.copyOfRange(start, start + len)
            when (id) {
                "TIT2" -> title = id3Text(body)
                "TPE1" -> artist = id3Text(body)
                "TALB" -> album = id3Text(body)
                "APIC" -> if (art == null) art = id3Picture(body)
            }
            at = start + len
        }
        return SongTags(cleanTag(title), cleanTag(artist), cleanTag(album), art)
    }

    private fun id3Text(body: ByteArray): String? = if (body.isEmpty()) null else decode(body, 1, body.size, body[0].toInt())

    private fun id3Picture(body: ByteArray): ByteArray? {
        if (body.size < 4) return null
        val enc = body[0].toInt()
        var at = 1
        while (at < body.size && body[at].toInt() != 0) at++      // MIME type
        at += 2                                                    // its end, the picture type
        // The description ends with one zero byte, or two in UTF-16.
        if (enc == 1 || enc == 2) {
            while (at + 1 < body.size && !(body[at].toInt() == 0 && body[at + 1].toInt() == 0)) at += 2
            at += 2
        } else {
            while (at < body.size && body[at].toInt() != 0) at++
            at++
        }
        return if (at < body.size) body.copyOfRange(at, body.size) else null
    }

    private fun decode(b: ByteArray, from: Int, to: Int, enc: Int): String {
        val charset = when (enc) {
            0 -> Charsets.ISO_8859_1
            1 -> if (to - from >= 2 && b[from].toInt() == -1 && b[from + 1].toInt() == -2) Charsets.UTF_16LE else Charsets.UTF_16BE
            2 -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        val skip = if (enc == 1 && to - from >= 2 && (b[from].toInt() and 0xFF) in setOf(0xFF, 0xFE)) 2 else 0
        return String(b, from + skip, to - from - skip, charset)
    }

    private fun synchsafe(b: ByteArray, at: Int) =
        ((b[at].toInt() and 0x7F) shl 21) or ((b[at + 1].toInt() and 0x7F) shl 14) or ((b[at + 2].toInt() and 0x7F) shl 7) or (b[at + 3].toInt() and 0x7F)

    private fun be32(b: ByteArray, at: Int) =
        ((b[at].toInt() and 0xFF) shl 24) or ((b[at + 1].toInt() and 0xFF) shl 16) or ((b[at + 2].toInt() and 0xFF) shl 8) or (b[at + 3].toInt() and 0xFF)

    private fun le32(b: ByteArray, at: Int) =
        (b[at].toInt() and 0xFF) or ((b[at + 1].toInt() and 0xFF) shl 8) or ((b[at + 2].toInt() and 0xFF) shl 16) or ((b[at + 3].toInt() and 0xFF) shl 24)

    // ---- FLAC ---------------------------------------------------------------------------------

    private fun flac(f: RandomAccessFile): SongTags? {
        val magic = ByteArray(4)
        f.readFully(magic)
        if (String(magic, Charsets.ISO_8859_1) != "fLaC") return null
        var title: String? = null; var artist: String? = null; var album: String? = null; var art: ByteArray? = null
        while (true) {
            val h = ByteArray(4)
            f.readFully(h)
            val last = h[0].toInt() and 0x80 != 0
            val type = h[0].toInt() and 0x7F
            val len = ((h[1].toInt() and 0xFF) shl 16) or ((h[2].toInt() and 0xFF) shl 8) or (h[3].toInt() and 0xFF)
            if (type == 4 || type == 6) {
                if (len > MAX_BLOCK) return null
                val b = ByteArray(len)
                f.readFully(b)
                if (type == 4) {
                    var at = 4 + le32(b, 0)
                    val count = le32(b, at); at += 4
                    repeat(count) {
                        val n = le32(b, at); at += 4
                        val kv = String(b, at, n, Charsets.UTF_8); at += n
                        val key = kv.substringBefore('=').uppercase()
                        val value = kv.substringAfter('=', "")
                        when (key) { "TITLE" -> title = value; "ARTIST" -> artist = value; "ALBUM" -> album = value }
                    }
                } else if (art == null) {
                    var at = 4
                    at += 4 + be32(b, at)       // MIME type
                    at += 4 + be32(b, at)       // description
                    at += 16                    // width, height, depth, colours
                    val n = be32(b, at); at += 4
                    art = b.copyOfRange(at, at + n)
                }
            } else {
                f.seek(f.filePointer + len)
            }
            if (last) break
        }
        return SongTags(cleanTag(title), cleanTag(artist), cleanTag(album), art)
    }

    // ---- MP4 / M4A ----------------------------------------------------------------------------

    private fun mp4(f: RandomAccessFile): SongTags? {
        var at = 0L
        while (at + 8 <= f.length()) {
            f.seek(at)
            val h = ByteArray(8)
            f.readFully(h)
            var size = be32(h, 0).toLong() and 0xFFFFFFFFL
            val type = String(h, 4, 4, Charsets.ISO_8859_1)
            var header = 8
            if (size == 1L) { val big = ByteArray(8); f.readFully(big); size = (be32(big, 0).toLong() shl 32) or (be32(big, 4).toLong() and 0xFFFFFFFFL); header = 16 }
            if (size == 0L) size = f.length() - at
            if (size < header) return null
            if (type == "moov") {
                val len = size - header
                if (len > MAX_BLOCK) return null
                val body = ByteArray(len.toInt())
                f.seek(at + header)
                f.readFully(body)
                return mp4Items(body)
            }
            at += size
        }
        return null
    }

    private val containers = setOf("udta", "ilst")

    private fun mp4Items(moov: ByteArray): SongTags? {
        val found = mutableMapOf<String, ByteArray>()
        fun walk(b: ByteArray, from: Int, to: Int) {
            var at = from
            while (at + 8 <= to) {
                val size = be32(b, at)
                val type = String(b, at + 4, 4, Charsets.ISO_8859_1)
                if (size < 8 || at + size > to) return
                when {
                    type in containers -> walk(b, at + 8, at + size)
                    type == "meta" -> walk(b, at + 12, at + size)     // a full box: four bytes of version and flags
                    type in setOf("©nam", "©ART", "©alb", "covr") -> {
                        // Its "data" child: size, "data", type and locale (8 bytes), then the value.
                        if (at + 8 + 16 <= at + size) found[type] = b.copyOfRange(at + 8 + 16, at + size)
                    }
                }
                at += size
            }
        }
        walk(moov, 0, moov.size)
        if (found.isEmpty()) return null
        fun text(key: String) = found[key]?.let { cleanTag(String(it, Charsets.UTF_8)) }
        return SongTags(text("©nam"), text("©ART"), text("©alb"), found["covr"])
    }
}

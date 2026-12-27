package com.ks.jaiplayer.desktop

import java.io.EOFException
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure-Kotlin reader for a local video file's displayed dimensions, sample aspect ratio (SAR),
 * and rotation matrix, using only container headers (MP4/MOV/M4V and MKV/WebM).
 * Returns null for streams or unknown containers so callers can fall back gracefully.
 */
internal object VideoShapeReader {
    private val MP4_EXTS = setOf("mp4", "m4v", "mov", "3gp")
    private val MKV_EXTS = setOf("mkv", "webm")

    fun read(file: File): VideoDisplayShape? = runCatching {
        if (!file.isFile) return null
        val ext = file.extension.lowercase()
        when (ext) {
            in MP4_EXTS -> readMp4(file)
            in MKV_EXTS -> readMkv(file)
            else -> null
        }
    }.getOrNull()

    // ---- MP4 / MOV / M4V -----------------------------------------------------------------------

    private fun readMp4(file: File): VideoDisplayShape? {
        RandomAccessFile(file, "r").use { raf ->
            val len = raf.length()
            val moov = findBox(raf, 0L, len, "moov") ?: return null
            var pos = moov.dataStart
            while (pos + 8 <= moov.end) {
                val box = readBoxHeader(raf, pos, moov.end) ?: break
                if (box.type == "trak") {
                    parseMp4Track(raf, box.dataStart, box.end)?.let { return it }
                }
                pos = box.end
            }
            return null
        }
    }

    private fun parseMp4Track(raf: RandomAccessFile, start: Long, end: Long): VideoDisplayShape? {
        val mdia = findBox(raf, start, end, "mdia") ?: return null
        val hdlr = findBox(raf, mdia.dataStart, mdia.end, "hdlr") ?: return null
        if (hdlr.dataStart + 12 > hdlr.end) return null
        raf.seek(hdlr.dataStart + 8)
        val handlerType = readFourCc(raf)
        if (handlerType != "vide") return null

        val tkhd = findBox(raf, start, end, "tkhd") ?: return null
        val tkhdInfo = parseTkhd(raf, tkhd.dataStart, tkhd.end) ?: return null
        if (tkhdInfo.width <= 0 || tkhdInfo.height <= 0) return null

        // MP4 tkhd already stores the display size; NEVER multiply pasp onto tkhd.
        // Prefer coded stsd dimensions * pasp when both are present, else use tkhd alone (1:1).
        val minf = findBox(raf, mdia.dataStart, mdia.end, "minf")
        val stbl = minf?.let { findBox(raf, it.dataStart, it.end, "stbl") }
        val stsd = stbl?.let { findBox(raf, it.dataStart, it.end, "stsd") }
        val stsdShape = stsd?.let { parseStsdShape(raf, it.dataStart, it.end) }
        return if (stsdShape != null && stsdShape.hSpacing > 0 && stsdShape.vSpacing > 0) {
            VideoDisplayShape(
                width = stsdShape.codedWidth,
                height = stsdShape.codedHeight,
                sarNum = stsdShape.hSpacing,
                sarDen = stsdShape.vSpacing,
                rotationDegrees = tkhdInfo.rotationDegrees,
            )
        } else {
            VideoDisplayShape(
                width = tkhdInfo.width,
                height = tkhdInfo.height,
                sarNum = 1,
                sarDen = 1,
                rotationDegrees = tkhdInfo.rotationDegrees,
            )
        }
    }

    private data class TkhdInfo(val width: Int, val height: Int, val rotationDegrees: Int)

    private fun parseTkhd(raf: RandomAccessFile, dataStart: Long, end: Long): TkhdInfo? {
        if (dataStart + 84 > end) return null
        raf.seek(dataStart)
        val version = raf.readUnsignedByte()
        val matrixOffset = if (version == 1) dataStart + 52 else dataStart + 40
        if (matrixOffset + 44 > end) return null
        raf.seek(matrixOffset)
        val a = raf.readInt() / 65536.0
        val b = raf.readInt() / 65536.0
        raf.readInt() // u
        val c = raf.readInt() / 65536.0
        val d = raf.readInt() / 65536.0
        raf.skipBytes(16) // v, x, y, w
        val width = (raf.readInt().toLong() and 0xFFFF_FFFFL) / 65536.0
        val height = (raf.readInt().toLong() and 0xFFFF_FFFFL) / 65536.0
        val rotation = when {
            abs(a) < 0.1 && abs(b - 1.0) < 0.1 && abs(c + 1.0) < 0.1 && abs(d) < 0.1 -> 90
            abs(a) < 0.1 && abs(b + 1.0) < 0.1 && abs(c - 1.0) < 0.1 && abs(d) < 0.1 -> 270
            abs(a + 1.0) < 0.1 && abs(d + 1.0) < 0.1 -> 180
            else -> 0
        }
        return TkhdInfo(width.roundToInt(), height.roundToInt(), rotation)
    }

    private data class StsdShape(val codedWidth: Int, val codedHeight: Int, val hSpacing: Int, val vSpacing: Int)

    private fun parseStsdShape(raf: RandomAccessFile, dataStart: Long, end: Long): StsdShape? {
        if (dataStart + 8 > end) return null
        raf.seek(dataStart + 4)
        val entryCount = raf.readInt()
        if (entryCount < 1) return null
        val entryBox = readBoxHeader(raf, dataStart + 8, end) ?: return null
        // VisualSampleEntry: 6 reserved + 2 data_ref_idx + 16 pre/res/pre = 24 bytes, then u16 width, u16 height.
        if (entryBox.dataStart + 28 > entryBox.end) return null
        raf.seek(entryBox.dataStart + 24)
        val codedW = raf.readUnsignedShort()
        val codedH = raf.readUnsignedShort()
        if (codedW <= 0 || codedH <= 0) return null
        // VisualSampleEntry has 78 bytes of fixed header after the 8-byte box header.
        val childStart = entryBox.dataStart + 78
        if (childStart >= entryBox.end) return null
        val pasp = findBox(raf, childStart, entryBox.end, "pasp") ?: return null
        if (pasp.dataStart + 8 > pasp.end) return null
        raf.seek(pasp.dataStart)
        val hSpacing = raf.readInt()
        val vSpacing = raf.readInt()
        return if (hSpacing > 0 && vSpacing > 0) StsdShape(codedW, codedH, hSpacing, vSpacing) else null
    }

    private data class BoxHeader(val type: String, val dataStart: Long, val end: Long)

    private fun findBox(raf: RandomAccessFile, start: Long, end: Long, target: String): BoxHeader? {
        var pos = start
        while (pos + 8 <= end) {
            val box = readBoxHeader(raf, pos, end) ?: return null
            if (box.type == target) return box
            if (box.end <= pos) return null
            pos = box.end
        }
        return null
    }

    private fun readBoxHeader(raf: RandomAccessFile, pos: Long, limit: Long): BoxHeader? {
        if (pos + 8 > limit) return null
        raf.seek(pos)
        val size32 = raf.readInt().toLong() and 0xFFFF_FFFFL
        val type = readFourCc(raf)
        return when (size32) {
            0L -> BoxHeader(type, pos + 8, limit)
            1L -> {
                if (pos + 16 > limit) return null
                val size64 = raf.readLong()
                if (size64 < 16 || pos + size64 > limit) return null
                BoxHeader(type, pos + 16, pos + size64)
            }
            else -> if (size32 < 8 || pos + size32 > limit) null else BoxHeader(type, pos + 8, pos + size32)
        }
    }

    private fun readFourCc(raf: RandomAccessFile): String {
        val bytes = ByteArray(4)
        raf.readFully(bytes)
        return String(bytes, Charsets.ISO_8859_1)
    }

    // ---- MKV / WebM (EBML) ---------------------------------------------------------------------

    private const val ID_SEGMENT = 0x18538067L
    private const val ID_TRACKS = 0x1654AE6BL
    private const val ID_TRACK_ENTRY = 0xAEL
    private const val ID_TRACK_TYPE = 0x83L
    private const val ID_VIDEO = 0xE0L
    private const val ID_PIXEL_WIDTH = 0xB0L
    private const val ID_PIXEL_HEIGHT = 0xBAL
    private const val ID_DISPLAY_WIDTH = 0x54B0L
    private const val ID_DISPLAY_HEIGHT = 0x54BAL
    private const val ID_PROJECTION = 0x7670L
    private const val ID_PROJECTION_POSE_ROLL = 0x7675L

    private fun readMkv(file: File): VideoDisplayShape? {
        RandomAccessFile(file, "r").use { raf ->
            val len = raf.length()
            val segment = findEbmlElement(raf, 0L, len, ID_SEGMENT) ?: return null
            val tracks = findEbmlElement(raf, segment.dataStart, minOf(segment.end, len), ID_TRACKS) ?: return null
            var pos = tracks.dataStart
            while (pos < tracks.end) {
                val el = readEbmlElement(raf, pos, tracks.end) ?: break
                if (el.id == ID_TRACK_ENTRY) {
                    parseMkvTrack(raf, el.dataStart, el.end)?.let { return it }
                }
                if (el.end <= pos) break
                pos = el.end
            }
            return null
        }
    }

    private fun parseMkvTrack(raf: RandomAccessFile, start: Long, end: Long): VideoDisplayShape? {
        var isVideo = false
        var videoStart = -1L
        var videoEnd = -1L
        var pos = start
        while (pos < end) {
            val el = readEbmlElement(raf, pos, end) ?: break
            when (el.id) {
                ID_TRACK_TYPE -> if (readEbmlUInt(raf, el.dataStart, el.end - el.dataStart) == 1L) isVideo = true
                ID_VIDEO -> { videoStart = el.dataStart; videoEnd = el.end }
            }
            if (el.end <= pos) break
            pos = el.end
        }
        if (!isVideo || videoStart < 0) return null

        var pixelW = 0
        var pixelH = 0
        var displayW = 0
        var displayH = 0
        var rotation = 0
        pos = videoStart
        while (pos < videoEnd) {
            val el = readEbmlElement(raf, pos, videoEnd) ?: break
            val size = el.end - el.dataStart
            when (el.id) {
                ID_PIXEL_WIDTH -> pixelW = readEbmlUInt(raf, el.dataStart, size).toInt()
                ID_PIXEL_HEIGHT -> pixelH = readEbmlUInt(raf, el.dataStart, size).toInt()
                ID_DISPLAY_WIDTH -> displayW = readEbmlUInt(raf, el.dataStart, size).toInt()
                ID_DISPLAY_HEIGHT -> displayH = readEbmlUInt(raf, el.dataStart, size).toInt()
                ID_PROJECTION -> {
                    var p = el.dataStart
                    while (p < el.end) {
                        val sub = readEbmlElement(raf, p, el.end) ?: break
                        if (sub.id == ID_PROJECTION_POSE_ROLL) {
                            val roll = readEbmlFloat(raf, sub.dataStart, sub.end - sub.dataStart)
                            if (roll != null) rotation = roll.roundToInt()
                        }
                        if (sub.end <= p) break
                        p = sub.end
                    }
                }
            }
            if (el.end <= pos) break
            pos = el.end
        }
        if (pixelW <= 0 || pixelH <= 0) return null
        // Use DisplayWidth/DisplayHeight ratio when stated, preserving pixel dimensions via SAR.
        val sarNum = if (displayW > 0 && displayH > 0) displayW * pixelH else 1
        val sarDen = if (displayW > 0 && displayH > 0) displayH * pixelW else 1
        return VideoDisplayShape(width = pixelW, height = pixelH, sarNum = sarNum, sarDen = sarDen, rotationDegrees = rotation)
    }

    private data class EbmlElement(val id: Long, val dataStart: Long, val end: Long)

    private fun findEbmlElement(raf: RandomAccessFile, start: Long, limit: Long, targetId: Long): EbmlElement? {
        var pos = start
        while (pos < limit) {
            val el = readEbmlElement(raf, pos, limit) ?: return null
            if (el.id == targetId) return el
            if (el.end <= pos) return null
            pos = el.end
        }
        return null
    }

    private fun readEbmlElement(raf: RandomAccessFile, pos: Long, limit: Long): EbmlElement? {
        if (pos >= limit) return null
        raf.seek(pos)
        val id = readVint(raf, keepMarker = true) ?: return null
        val size = readVint(raf, keepMarker = false) ?: return null
        val dataStart = raf.filePointer
        val unknownSize = size < 0
        val end = if (unknownSize) limit else minOf(limit, dataStart + size)
        return EbmlElement(id, dataStart, end)
    }

    private fun readVint(raf: RandomAccessFile, keepMarker: Boolean): Long? = try {
        val first = raf.readUnsignedByte()
        if (first == 0) return null
        var mask = 0x80
        var length = 1
        while (first and mask == 0 && length <= 8) {
            mask = mask shr 1
            length++
        }
        if (length > 8) return null
        var value = if (keepMarker) first.toLong() else (first and (mask - 1)).toLong()
        var allOnes = !keepMarker && (first and (mask - 1)) == (mask - 1)
        for (i in 1 until length) {
            val b = raf.readUnsignedByte()
            value = (value shl 8) or b.toLong()
            if (allOnes && b != 0xFF) allOnes = false
        }
        if (!keepMarker && allOnes) -1L else value
    } catch (_: EOFException) {
        null
    }

    private fun readEbmlUInt(raf: RandomAccessFile, pos: Long, size: Long): Long {
        if (size <= 0 || size > 8) return 0L
        raf.seek(pos)
        var v = 0L
        repeat(size.toInt()) { v = (v shl 8) or raf.readUnsignedByte().toLong() }
        return v
    }

    private fun readEbmlFloat(raf: RandomAccessFile, pos: Long, size: Long): Double? {
        raf.seek(pos)
        return when (size) {
            4L -> Float.fromBits(raf.readInt()).toDouble()
            8L -> Double.fromBits(raf.readLong())
            else -> null
        }
    }
}

package com.ks.jaiplayer.desktop

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * The Windows checks' clip (AST-031), byte for byte as `scripts/windows/jp-checks.ps1` (`New-Clip`) writes it: a silent,
 * uncompressed AVI of [SECONDS] seconds, [WIDTH]x[HEIGHT] at [FPS] frames a second, a white bar moving over grey. Made
 * from nothing (no licence, no download), so the script makes it on the laptop and checks it against [SHA256].
 */
object ClipFixture {
    const val WIDTH = 64
    const val HEIGHT = 36
    const val FPS = 10
    const val SECONDS = 30
    const val FRAMES = FPS * SECONDS
    const val ROW = WIDTH * 3
    const val FRAME_BYTES = ROW * HEIGHT
    const val NAME = "jp-clip.avi"

    /** What the script expects of the file it made (and refuses otherwise). */
    const val SHA256 = "EB397FA233D8C87A2EB5E25A3BFC2212A51D606F02FB59E89C8941DAD6106053"

    fun bytes(): ByteArray {
        val out = Le()
        val hdrl = 4 + (8 + 56) + (8 + 4 + (8 + 56) + (8 + 40))
        val movi = 4 + FRAMES * (8 + FRAME_BYTES)
        val idx1 = 16 * FRAMES
        out.cc("RIFF"); out.i32(4 + (8 + hdrl) + (8 + movi) + (8 + idx1)); out.cc("AVI ")
        out.cc("LIST"); out.i32(hdrl); out.cc("hdrl")
        out.cc("avih"); out.i32(56)
        out.i32(1_000_000 / FPS); out.i32(FRAME_BYTES * FPS); out.i32(0); out.i32(0x10); out.i32(FRAMES); out.i32(0); out.i32(1)
        out.i32(FRAME_BYTES); out.i32(WIDTH); out.i32(HEIGHT); repeat(4) { out.i32(0) }
        out.cc("LIST"); out.i32(4 + (8 + 56) + (8 + 40)); out.cc("strl")
        out.cc("strh"); out.i32(56)
        out.cc("vids"); out.cc("DIB "); out.i32(0); out.i16(0); out.i16(0); out.i32(0); out.i32(1); out.i32(FPS); out.i32(0); out.i32(FRAMES)
        out.i32(FRAME_BYTES); out.i32(-1); out.i32(0); out.i16(0); out.i16(0); out.i16(WIDTH); out.i16(HEIGHT)
        out.cc("strf"); out.i32(40)
        out.i32(40); out.i32(WIDTH); out.i32(HEIGHT); out.i16(1); out.i16(24); out.i32(0); out.i32(FRAME_BYTES); repeat(4) { out.i32(0) }
        out.cc("LIST"); out.i32(movi); out.cc("movi")
        val base = ByteArray(FRAME_BYTES) { 0x30 }
        for (n in 0 until FRAMES) {
            val frame = base.copyOf()
            val bar = (n * 2) % WIDTH
            for (dx in 0 until 4) {
                val x = (bar + dx) % WIDTH
                for (y in 0 until HEIGHT) {
                    val i = y * ROW + x * 3
                    frame[i] = 0xF0.toByte(); frame[i + 1] = 0xF0.toByte(); frame[i + 2] = 0xF0.toByte()
                }
            }
            out.cc("00db"); out.i32(FRAME_BYTES); out.raw(frame)
        }
        out.cc("idx1"); out.i32(idx1)
        for (n in 0 until FRAMES) { out.cc("00db"); out.i32(0x10); out.i32(4 + n * (8 + FRAME_BYTES)); out.i32(FRAME_BYTES) }
        return out.bytes()
    }

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02X".format(it) }

    private class Le {
        private val out = ByteArrayOutputStream()
        fun cc(s: String) { require(s.length == 4); out.write(s.toByteArray(Charsets.US_ASCII)) }
        fun i32(v: Int) { out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array()) }
        fun i16(v: Int) { out.write(ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort(v.toShort()).array()) }
        fun raw(b: ByteArray) { out.write(b) }
        fun bytes(): ByteArray = out.toByteArray()
    }
}

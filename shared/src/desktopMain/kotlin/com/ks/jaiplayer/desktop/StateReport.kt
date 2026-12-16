package com.ks.jaiplayer.desktop

import com.ks.utility.playbackengine.player.PlaybackState
import java.io.File

/**
 * A DEV-only test hook: when a DEV build runs with `JAIPLAYER_STATE_FILE` set, the app writes what is on screen to that
 * file each time it changes (one JSON line, the file replaced), so a script can check the app without anyone looking at it
 * (owner rule 2026-12-06: no hand tests). Never active in a production build.
 *
 * With [Playback] it also says what plays (AST-031): the file's name (never its folder, address or query), whether it
 * plays, its position (to [POSITION_STEP_MS]) and length, and whether the app has seen it play. A checker samples it twice:
 * the same clip, playing, the position rising.
 */
object StateReport {
    /** The position is reported in steps of this, so a playing file rewrites the file at most twice a second. */
    const val POSITION_STEP_MS = 500L

    /** What plays, as the report shows it. */
    data class Playback(val media: String?, val playing: Boolean, val positionMs: Long, val durationMs: Long, val confirmed: Boolean)

    /** The file to write, or null: a production build never reports. */
    fun target(isDev: Boolean, env: (String) -> String? = System::getenv): File? =
        if (isDev) env("JAIPLAYER_STATE_FILE")?.takeIf { it.isNotBlank() }?.let(::File) else null

    /** [state] as the report shows it; [confirmedUri] is the item the app has seen play (JaiPlayerState.confirmedUri). */
    fun playback(state: PlaybackState, confirmedUri: String?): Playback {
        val uri = state.media?.uri
        return Playback(
            media = uri?.let(::mediaName),
            playing = state.isPlaying,
            positionMs = state.positionMs / POSITION_STEP_MS * POSITION_STEP_MS,
            durationMs = state.durationMs,
            confirmed = uri != null && uri == confirmedUri,
        )
    }

    /** The last part of [uri]'s path, decoded: `jp-clip.avi` for `file:///C:/Temp/jp-clip.avi`; no host, user, query or fragment. */
    fun mediaName(uri: String): String {
        if (com.ks.jaiplayer.player.PrivateLinks.isPrivate(uri)) return com.ks.jaiplayer.player.PrivateLinks.safeName(uri) ?: "(private link)"
        val path = runCatching { java.net.URI(uri).let { it.rawPath ?: it.rawSchemeSpecificPart } }.getOrNull()
            ?: uri.substringBefore('#').substringBefore('?')
        val last = path.trimEnd('/').substringAfterLast('/').substringAfterLast('\\')
        return runCatching { java.net.URLDecoder.decode(last.replace("+", "%2B"), Charsets.UTF_8) }.getOrDefault(last)
    }

    fun json(
        screen: String, openProblem: String?, openProblemName: String, title: String?, settingsOpen: Boolean, widthPx: Int, heightPx: Int,
        playback: Playback? = null, version: String? = null, language: String? = null,
    ): String =
        "{" +
            "\"screen\":" + quote(screen) +
            ",\"openProblem\":" + (openProblem?.let(::quote) ?: "null") +
            ",\"openProblemName\":" + quote(openProblemName) +
            ",\"title\":" + (title?.let(::quote) ?: "null") +
            ",\"settingsOpen\":" + settingsOpen +
            ",\"widthPx\":" + widthPx + ",\"heightPx\":" + heightPx +
            (version?.let { ",\"version\":" + quote(it) } ?: "") +
            (language?.let { ",\"language\":" + quote(it) } ?: "") +
            (playback?.let {
                ",\"media\":" + (it.media?.let(::quote) ?: "null") + ",\"playing\":" + it.playing +
                    ",\"positionMs\":" + it.positionMs + ",\"durationMs\":" + it.durationMs + ",\"confirmed\":" + it.confirmed
            } ?: "") +
            "}"

    private fun quote(s: String): String {
        val out = StringBuilder("\"")
        for (c in s) when {
            c == '"' -> out.append("\\\"")
            c == '\\' -> out.append("\\\\")
            c < ' ' -> out.append("\\u").append(c.code.toString(16).padStart(4, '0'))
            else -> out.append(c)
        }
        return out.append('"').toString()
    }

    /** Replaces the file (a temp file renamed over it, so a reader never sees half a line). */
    fun write(file: File, json: String) {
        runCatching {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(json)
            // Windows refuses File.renameTo over an existing file; an atomic replace works there too.
            val moved = runCatching {
                java.nio.file.Files.move(
                    tmp.toPath(), file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                )
            }.isSuccess
            if (!moved) file.writeText(json)
        }
    }
}

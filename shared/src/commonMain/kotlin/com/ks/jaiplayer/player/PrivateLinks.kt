package com.ks.jaiplayer.player

import com.ks.utility.playbackengine.player.MediaRef

/**
 * Stream links that carry temporary access information (AST-034; owner, 2026-12-14: "Leave them out"). Such a link plays,
 * but is kept in memory only: never saved to Recent files, resume positions or Google TV's Continue watching, and never
 * written to logs, titles or row IDs. Plain links and local files keep today's behaviour.
 *
 * The test is deliberately broad (when in doubt, the link is private: it only loses its place in history):
 * - a network link (any scheme but `file` and `content`) with a user name or password (`https://user:pass@host/…`),
 * - or with any query (`?token=…`, `?X-Amz-Signature=…`, `?t=…`, `?quality=hd`) or fragment (`#access_token=…`),
 * - or with a path part that looks like a token: a JWT (`xxx.yyy.zzz`), or 32 or more letters and digits with no dot.
 * `content://` and `file://` addresses, and plain paths, are never private: they name a file on the device.
 */
object PrivateLinks {
    private val scheme = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):")
    private val jwt = Regex("^[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]{8,}$")
    private val token = Regex("^[A-Za-z0-9_=~-]{32,}$")

    fun isPrivate(uri: String): Boolean {
        val s = uri.trim()
        val scheme = scheme.find(s)?.groupValues?.get(1)?.lowercase() ?: return false
        // A drive letter (C:\Videos\a.mkv) is a path, not a scheme.
        if (scheme.length == 1 || scheme == "file" || scheme == "content") return false
        val rest = s.substring(scheme.length + 1)
        if ('?' in rest || '#' in rest) return true
        val afterSlashes = rest.removePrefix("//")
        val authority = afterSlashes.substringBefore('/')
        if ('@' in authority) return true
        val path = if (rest.startsWith("//")) afterSlashes.substringAfter('/', "") else rest
        return path.split('/', ';').any(::looksLikeToken)
    }

    /** The name to show for [media] in a message: its title, else its address, but never a private link's secrets. */
    fun shownName(media: MediaRef): String = media.title.ifBlank {
        if (isPrivate(media.uri)) safeName(media.uri).orEmpty() else media.uri
    }

    /** A link's [media] with a title that carries none of its secrets: unchanged unless the link is private. */
    fun safeTitled(media: MediaRef): MediaRef {
        if (!isPrivate(media.uri)) return media
        val safe = safeName(media.uri).orEmpty()
        return if (media.title.isBlank() || media.title == media.uri || looksLikeToken(media.title)) media.copy(title = safe) else media
    }

    /** Whether a path part looks like an access token (a JWT, or a long run of letters and digits). */
    fun looksLikeToken(part: String): Boolean {
        val p = decode(part)
        return jwt.matches(p) || (token.matches(p) && p.any(Char::isDigit) && p.any(Char::isLetter))
    }

    /**
     * A name for a private link that carries none of its secrets: the last part of its path unless that looks like a token,
     * else its host (no user, password, port, query or fragment); null when it has neither.
     */
    fun safeName(uri: String): String? {
        val s = uri.trim()
        val scheme = scheme.find(s)?.groupValues?.get(1) ?: return null
        val rest = s.substring(scheme.length + 1).substringBefore('#').substringBefore('?')
        val afterSlashes = rest.removePrefix("//")
        val host = afterSlashes.substringBefore('/').substringAfterLast('@').substringBefore(':').takeIf { it.isNotBlank() }
        val last = afterSlashes.substringAfter('/', "").trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }
        return last?.takeUnless(::looksLikeToken)?.let(::decode) ?: host
    }

    private fun decode(s: String): String = buildString {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '%' && i + 2 < s.length) {
                val v = s.substring(i + 1, i + 3).toIntOrNull(16)
                if (v != null) { append(v.toChar()); i += 3; continue }
            }
            append(c); i++
        }
    }
}

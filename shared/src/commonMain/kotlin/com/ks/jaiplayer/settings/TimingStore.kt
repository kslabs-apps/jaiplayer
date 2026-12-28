package com.ks.jaiplayer.settings

import com.ks.jaiplayer.player.PrivateLinks

/** Saved per-file subtitle and audio timing offsets (in milliseconds). */
data class MediaTiming(
    val uri: String,
    val subtitleDelayMs: Long,
    val audioDelayMs: Long,
    val updatedAtMs: Long,
)

/**
 * Remembers per-file subtitle and audio timing offsets (J2 / C1), most recently updated first.
 * Private stream links are never saved (AST-034), values clamp to ±60 s, and entries whose
 * delays are both back to 0 are removed so settings stay small.
 */
class TimingStore(private val store: SettingsStore, private val max: Int = MAX_ENTRIES) {

    fun load(): List<MediaTiming> {
        val count = store.getString(COUNT_KEY)?.toIntOrNull()?.coerceIn(0, max) ?: 0
        val saved = (0 until count).mapNotNull { i ->
            val uri = store.getString("$PREFIX$i.uri") ?: return@mapNotNull null
            val fields = store.getString("$PREFIX$i.val")?.split(',')?.mapNotNull { it.toLongOrNull() }
            if (fields == null || fields.size != 3) return@mapNotNull null
            MediaTiming(
                uri = uri,
                subtitleDelayMs = fields[0].coerceIn(-MAX_DELAY_MS, MAX_DELAY_MS),
                audioDelayMs = fields[1].coerceIn(-MAX_DELAY_MS, MAX_DELAY_MS),
                updatedAtMs = fields[2],
            )
        }
        val kept = saved.filterNot { PrivateLinks.isPrivate(it.uri) || (it.subtitleDelayMs == 0L && it.audioDelayMs == 0L) }
        if (kept.size != saved.size) save(kept)
        return kept
    }

    fun get(uri: String): MediaTiming? {
        if (PrivateLinks.isPrivate(uri)) return null
        return load().firstOrNull { it.uri == uri }
    }

    fun set(uri: String, subtitleDelayMs: Long, audioDelayMs: Long, nowMs: Long): List<MediaTiming> {
        if (PrivateLinks.isPrivate(uri)) return load()
        val sub = subtitleDelayMs.coerceIn(-MAX_DELAY_MS, MAX_DELAY_MS)
        val audio = audioDelayMs.coerceIn(-MAX_DELAY_MS, MAX_DELAY_MS)
        val others = load().filterNot { it.uri == uri }
        val next = if (sub == 0L && audio == 0L) {
            others
        } else {
            (listOf(MediaTiming(uri, sub, audio, nowMs)) + others).take(max)
        }
        return save(next)
    }

    fun reset(uri: String): List<MediaTiming> = save(load().filterNot { it.uri == uri })

    private fun save(list: List<MediaTiming>): List<MediaTiming> {
        val old = store.getString(COUNT_KEY)?.toIntOrNull() ?: 0
        val wanted = LinkedHashMap<String, String?>()
        list.forEachIndexed { i, e ->
            wanted["$PREFIX$i.uri"] = e.uri
            wanted["$PREFIX$i.val"] = "${e.subtitleDelayMs},${e.audioDelayMs},${e.updatedAtMs}"
        }
        for (i in list.size until old) {
            wanted["$PREFIX$i.uri"] = null
            wanted["$PREFIX$i.val"] = null
        }
        wanted[COUNT_KEY] = list.size.toString()
        store.writeChanges(wanted)
        return list
    }

    companion object {
        const val MAX_ENTRIES = 200
        const val MAX_DELAY_MS = 60_000L
        private const val PREFIX = "timing."
        private const val COUNT_KEY = "timing.count"
    }
}

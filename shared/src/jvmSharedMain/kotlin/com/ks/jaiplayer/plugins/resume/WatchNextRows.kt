package com.ks.jaiplayer.plugins.resume

import com.ks.jaiplayer.player.PrivateLinks
import java.security.MessageDigest

/**
 * Which Google TV Continue watching rows to publish, update and delete (AST-034). Each row is known by an opaque ID made
 * from its file's address (`jp1-` and 32 hex digits of its SHA-256), never by the address itself; a private stream link
 * never gets a row. Rows of an earlier version were known by the raw address: such a row is taken over (and given the
 * opaque ID, keeping whether the viewer removed it) when its file is still wanted, and deleted otherwise, private ones
 * included.
 */
object WatchNextRows {
    const val MAX_PROGRAMS = 10

    fun idOf(uri: String): String =
        "jp1-" + MessageDigest.getInstance("SHA-256").digest(uri.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)

    /** [publish]: each wanted entry with the key of its existing row, or null for a new row. [delete]: keys of rows to delete. */
    data class Plan(val publish: List<Pair<ResumeEntry, String?>>, val delete: List<String>)

    fun plan(entries: List<ResumeEntry>, existingKeys: Collection<String>): Plan {
        val wanted = entries.filterNot { PrivateLinks.isPrivate(it.uri) }.take(MAX_PROGRAMS)
        val byId = wanted.associateBy { idOf(it.uri) }
        val byLegacyAddress = wanted.associateBy { it.uri }
        val taken = mutableMapOf<String, String>()
        val delete = mutableListOf<String>()
        // A row with the opaque ID first, then one with the old raw address: one row per file, the rest go.
        for (key in existingKeys.sortedBy { if (it.startsWith("jp1-")) 0 else 1 }) {
            val entry = byId[key] ?: byLegacyAddress[key]
            if (entry == null || entry.uri in taken) delete += key else taken[entry.uri] = key
        }
        return Plan(wanted.map { it to taken[it.uri] }, delete)
    }
}

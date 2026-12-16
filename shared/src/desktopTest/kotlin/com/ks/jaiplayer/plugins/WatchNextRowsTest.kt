package com.ks.jaiplayer.plugins

import com.ks.jaiplayer.plugins.resume.ResumeEntry
import com.ks.jaiplayer.plugins.resume.WatchNextRows
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * AST-034 (JP-037): Google TV's Continue watching rows are known by opaque IDs, never the address; a private stream link never
 * gets a row; rows an earlier version made with raw addresses are taken over or deleted, private ones always deleted.
 */
class WatchNextRowsTest {
    private val marker = "SECRETMARKER7f3a9c"
    private fun entry(uri: String, at: Long = 1) = ResumeEntry(uri, "title", 600_000, 5_400_000, at)
    private val local = "content://media/external/video/media/42"
    private val plain = "https://home.example/films/film.mkv"
    private val secret = "https://cdn.example.com/v/film.mkv?token=$marker"

    // issue: JP-037
    @Test fun rowsUseOpaqueIdsAndPrivateLinksGetNone() {
        val plan = WatchNextRows.plan(listOf(entry(secret), entry(local), entry(plain)), emptyList())
        assertEquals(listOf(local, plain), plan.publish.map { it.first.uri })
        val id = WatchNextRows.idOf(local)
        assertTrue(id.matches(Regex("jp1-[0-9a-f]{32}")))
        assertFalse(local in id)
        assertEquals(id, WatchNextRows.idOf(local), "stable across runs")
    }

    // issue: JP-037
    @Test fun rowsOfAnEarlierVersionAreTakenOverOrDeletedAndPrivateOnesAlwaysGo() {
        // 1.16.2 keyed its rows by the raw address, the private link's too.
        val plan = WatchNextRows.plan(listOf(entry(local), entry(plain)), listOf(secret, local, "content://media/external/video/media/7"))
        assertEquals(listOf(local to local, plain to null), plan.publish.map { it.first.uri to it.second })
        assertEquals(setOf(secret, "content://media/external/video/media/7"), plan.delete.toSet())
        // Once taken over, the opaque ID wins and a leftover raw row for the same file is deleted.
        val again = WatchNextRows.plan(listOf(entry(local)), listOf(local, WatchNextRows.idOf(local)))
        assertEquals(WatchNextRows.idOf(local), again.publish.single().second)
        assertEquals(listOf(local), again.delete)
    }

    // issue: JP-037
    @Test fun atMostTenRowsAreKept() {
        val many = (1..15).map { entry("content://media/external/video/media/$it") }
        assertEquals(10, WatchNextRows.plan(many, emptyList()).publish.size)
    }
}

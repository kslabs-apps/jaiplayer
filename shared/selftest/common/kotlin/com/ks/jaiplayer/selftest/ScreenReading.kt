package com.ks.jaiplayer.selftest

import com.ks.utility.selftest.Box
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import javax.xml.parsers.DocumentBuilderFactory

/*
 * What the Android self-test knows of a screen, and how it steers the TV app with the D-pad: plain Kotlin, with no Android
 * class in it, so desktop tests of a DEV build run it too (TvRemoteTest drives the real TV screens with it).
 */

/** One item on screen, with its place in pixels and the items inside it. */
internal class ScreenNode(
    val labels: List<String>, val left: Int, val top: Int, val right: Int, val bottom: Int,
    val scrollable: Boolean, val focused: Boolean, val children: List<ScreenNode>,
) {
    fun all(): List<ScreenNode> = listOf(this) + children.flatMap { it.all() }

    override fun toString() = "[${labels.joinToString("/")} $left,$top,$right,$bottom${if (focused) " focused" else ""}]"
}

/** The windows of [appPackage] in a UiAutomator dump, one root each (the system's bars are another package and are left out). */
internal fun readDump(xml: ByteArray, appPackage: String): List<ScreenNode> {
    fun elements(e: Element) = (0 until e.childNodes.length).mapNotNull { e.childNodes.item(it) as? Element }.filter { it.tagName == "node" }
    fun read(e: Element): ScreenNode {
        val b = Regex("\\[(-?\\d+),(-?\\d+)]\\[(-?\\d+),(-?\\d+)]").find(e.getAttribute("bounds"))?.groupValues?.drop(1)?.map { it.toInt() } ?: listOf(0, 0, 0, 0)
        return ScreenNode(
            listOf(e.getAttribute("text"), e.getAttribute("content-desc")).filter { it.isNotEmpty() }, b[0], b[1], b[2], b[3],
            e.getAttribute("scrollable") == "true", e.getAttribute("focused") == "true", elements(e).map(::read),
        )
    }
    val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(ByteArrayInputStream(xml))
    return elements(doc.documentElement).filter { it.getAttribute("package") == appPackage }.map(::read)
}

private const val VISIBLE = "visible"

/** The audit's smallest size for an item, in pixels. */
private const val SLIVER = 8f

/**
 * The window and what it shows as boxes for the layout audit. An item is cut to the scrolling area it lies in: what is
 * scrolled out of sight is not a layout fault.
 */
internal fun screenBoxes(roots: List<ScreenNode>, width: Int, height: Int): Pair<Box, Box> {
    fun box(n: ScreenNode, clip: Box): Box? {
        val (l, t) = maxOf(n.left.toFloat(), clip.left) to maxOf(n.top.toFloat(), clip.top)
        val (r, b) = minOf(n.right.toFloat(), clip.right) to minOf(n.bottom.toFloat(), clip.bottom)
        if (l >= r || t >= b) return null
        // The edge of a list shows the last sliver of an item scrolled almost out of sight.
        val atEdge = l <= clip.left || t <= clip.top || r >= clip.right || b >= clip.bottom
        if (clip.id == VISIBLE && atEdge && minOf(r - l, b - t) < SLIVER) return null
        val inside = if (n.scrollable) Box(VISIBLE, l, t, r, b) else clip
        val kids = n.children.mapNotNull { box(it, inside) }
        if (n.labels.isEmpty() && kids.isEmpty()) return null
        return Box(n.labels.firstOrNull() ?: "group", l, t, r, b, kids, scrollable = n.scrollable)
    }
    val window = Box("window", 0f, 0f, width.toFloat(), height.toFloat())
    return window to Box("screen", 0f, 0f, window.right, window.bottom, roots.mapNotNull { box(it, window) }, layered = true)
}

internal enum class Dpad { Up, Down, Left, Right, Ok }

internal val SETTINGS_LABELS = listOf("Settings", "सेटिंग्स")
internal val LANGUAGE_LABELS = listOf("Language", "भाषा")
internal val CLOSE_LABELS = listOf("Close", "बंद करें")

/**
 * The viewer's remote: every step of the TV run moves the focus with the D-pad and presses OK, as a viewer does. [roots] reads
 * the screen, [press] sends one key and waits for the screen to follow, [await] waits until a condition holds or fails the run.
 */
internal class TvRemote(
    private val roots: () -> List<ScreenNode>,
    private val press: (Dpad) -> Unit,
    private val await: (String, () -> Boolean) -> Unit,
) {
    fun openSettings() {
        // The Settings button is at the top end of the home screen.
        moveTo("Settings", listOf(Dpad.Up, Dpad.Right, Dpad.Down, Dpad.Up)) { label -> label in SETTINGS_LABELS }
        press(Dpad.Ok)
    }

    fun closeSettings() {
        moveTo("Close") { it in CLOSE_LABELS }
        press(Dpad.Ok)
    }

    /** Opens the drop-down that shows [current] and picks [wanted] from its list. */
    fun choose(current: String, wanted: String) {
        moveTo(current) { it == current }
        press(Dpad.Ok)
        // The list takes the focus when it shows: a key sent before that would leave the drop-down.
        await("the list with $wanted") { roots().any { root -> root.all().any { wanted in it.labels } } }
        moveTo(wanted) { it == wanted }
        press(Dpad.Ok)
    }

    /** Presses the [keys] in turn, each up to [PRESSES] times, until the focused item, or one inside it, has a label that [match]es. */
    fun moveTo(what: String, keys: List<Dpad> = listOf(Dpad.Down, Dpad.Up, Dpad.Right, Dpad.Left), match: (String) -> Boolean) {
        fun focused() = roots().flatMap { it.all() }.filter { it.focused }
        fun there() = focused().any { f -> f.all().any { it.labels.any(match) } }
        if (there()) return
        val seen = mutableListOf<String>()
        for (key in keys) {
            var before = ""
            for (i in 1..PRESSES) {
                press(key)
                if (there()) return
                val now = focused().joinToString(",") { f -> f.all().flatMap { it.labels }.take(2).joinToString("/") + "@${f.left},${f.top}" }
                seen += "$key: $now"
                // The end of the way in this direction.
                if (i > 1 && now == before) break
                before = now
            }
        }
        error("the D-pad did not reach $what (it passed ${seen.distinct().take(12)})")
    }

    private companion object {
        const val PRESSES = 14
    }
}

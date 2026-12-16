package com.ks.jaiplayer.desktop

import androidx.compose.runtime.tooling.ComposeToolingApi
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.ks.utility.selftest.Box
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skiko.SkiaLayer
import java.awt.Component
import java.awt.Container
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

/**
 * The real window's Compose semantics tree: what a screen reader sees. The self-test reads texts and bounds from it and
 * clicks through the same actions, so no mouse or keyboard event is sent and nothing takes the focus. Call it on the
 * window's thread.
 */
@OptIn(ComposeToolingApi::class, ExperimentalComposeUiApi::class)
internal class UiTree(private val window: ComposeWindow) {
    /** One root per layer: the window's content, then each dialog and pop-up menu. */
    private fun roots(): List<SemanticsNode> = window.semanticsOwners.map { it.rootSemanticsNode }

    fun nodes(): List<SemanticsNode> = buildList {
        fun walk(node: SemanticsNode) {
            add(node)
            node.children.forEach(::walk)
        }
        roots().forEach(::walk)
    }

    private fun SemanticsNode.labels(): List<String> =
        config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()

    /** Every text and description on screen, once each. */
    fun texts(): List<String> = nodes().flatMap { it.labels() }.map(String::trim).filter(String::isNotEmpty).distinct()

    fun tagged(tag: String): SemanticsNode? = nodes().firstOrNull { it.config.getOrNull(SemanticsProperties.TestTag) == tag }

    /** Whether something on screen is named [label] (a description or a text). */
    fun has(label: String): Boolean = nodes().any { label in it.labels() }

    /** Runs the node's click action; false when it has none. */
    fun click(node: SemanticsNode): Boolean = node.config.getOrNull(SemanticsActions.OnClick)?.action?.invoke() == true

    /**
     * The window and everything on screen with a label or a click action, as plain boxes for the layout audit (nodes that
     * are entirely clipped, such as scrolled out of sight, are left out). One layer per root, stacked, so layers may overlap.
     */
    fun layout(): Pair<Box, Box>? {
        val all = roots()
        val main = all.firstOrNull()?.boundsInRoot ?: return null
        fun shown(node: SemanticsNode): List<Box> {
            val inside = node.children.flatMap(::shown)
            val r = node.boundsInRoot
            val worth = r.width > 0f && r.height > 0f && (node.labels().isNotEmpty() || SemanticsActions.OnClick in node.config)
            if (!worth) return inside
            val id = (node.config.getOrNull(SemanticsProperties.TestTag) ?: node.labels().firstOrNull()?.take(24) ?: "node") + "#" + node.id
            val scrolls = SemanticsProperties.VerticalScrollAxisRange in node.config || SemanticsProperties.HorizontalScrollAxisRange in node.config
            return listOf(Box(id, r.left, r.top, r.right, r.bottom, inside, scrollable = scrolls))
        }
        val layers = all.map { root -> root.boundsInRoot.let { Box("layer#" + root.id, it.left, it.top, it.right, it.bottom, shown(root), scrollable = true) } }
        return Box("window", main.left, main.top, main.right, main.bottom) to Box("screen", main.left, main.top, main.right, main.bottom, layers, layered = true)
    }

    /** The window drawn again into a bitmap, as PNG bytes (no screen capture, so no permission and no focus). */
    fun picture(): ByteArray? = runCatching {
        val layer = skiaLayer(window) ?: return null
        val bitmap = layer.screenshot() ?: return null
        Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)?.bytes
    }.getOrNull()

    /** The brightness, 0 to 1, of the window's background at its left edge, half way down; null when it cannot be read. */
    fun backgroundBrightness(): Double? = runCatching {
        val image = ImageIO.read(ByteArrayInputStream(picture() ?: return null)) ?: return null
        val rgb = image.getRGB(6.coerceAtMost(image.width - 1), image.height / 2)
        val r = rgb shr 16 and 0xFF
        val g = rgb shr 8 and 0xFF
        val b = rgb and 0xFF
        (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
    }.getOrNull()

    private fun skiaLayer(component: Component): SkiaLayer? =
        component as? SkiaLayer ?: (component as? Container)?.components?.firstNotNullOfOrNull(::skiaLayer)
}

package com.ks.jaiplayer.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyShortcut
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp

/** One entry of the menus, as data: shown by the macOS system menu bar or the app-drawn bar on Windows. */
internal sealed interface MenuNode

internal object MenuSeparator : MenuNode

internal class MenuItemNode(
    val label: String,
    val enabled: Boolean = true,
    val shortcut: MenuShortcut? = null,
    /** Non-null: a check item. */
    val checked: Boolean? = null,
    /** Non-null: a submenu. */
    val children: List<MenuNode>? = null,
    val onClick: () -> Unit = {},
) : MenuNode

/** A keyboard shortcut (Compose's KeyShortcut hides its fields). */
internal data class MenuShortcut(val key: Key, val ctrl: Boolean = false, val shift: Boolean = false, val alt: Boolean = false, val meta: Boolean = false) {
    fun toKeyShortcut() = KeyShortcut(key, ctrl = ctrl, shift = shift, alt = alt, meta = meta)
}

internal class TopMenu(val label: String, val enabled: Boolean, val items: List<MenuNode>)

/** The bar's colours; they follow the theme (the player screen is always dark). */
internal class MenuBarPalette(val background: Color, val text: Color, val disabled: Color, val popup: Color)

internal fun menuBarPalette(dark: Boolean): MenuBarPalette =
    if (dark) MenuBarPalette(Color(0xFF202020), Color(0xFFF2F2F2), Color(0xFF8A8A8A), Color(0xFF2B2B2B))
    else MenuBarPalette(Color(0xFFF3F3F3), Color(0xFF1A1A1A), Color(0xFF9A9A9A), Color(0xFFFFFFFF))

/** Does [key] with these modifiers trigger [shortcut]? */
internal fun shortcutMatches(shortcut: MenuShortcut, key: Key, ctrl: Boolean, shift: Boolean, alt: Boolean, meta: Boolean): Boolean =
    shortcut.key == key && shortcut.ctrl == ctrl && shortcut.shift == shift && shortcut.alt == alt && shortcut.meta == meta

/** Runs the enabled menu item whose shortcut [event] is; true when it did. */
internal fun handleMenuShortcut(menus: List<TopMenu>, event: KeyEvent): Boolean =
    event.type == KeyEventType.KeyDown &&
        runMenuShortcut(menus, event.key, event.isCtrlPressed, event.isShiftPressed, event.isAltPressed, event.isMetaPressed)

internal fun runMenuShortcut(menus: List<TopMenu>, key: Key, ctrl: Boolean, shift: Boolean, alt: Boolean, meta: Boolean): Boolean {
    fun find(items: List<MenuNode>): MenuItemNode? = items.firstNotNullOfOrNull { n ->
        if (n !is MenuItemNode) null
        else if (n.children != null) find(n.children)
        else n.takeIf { it.enabled && it.shortcut != null && shortcutMatches(it.shortcut, key, ctrl, shift, alt, meta) }
    }
    val item = menus.filter { it.enabled }.firstNotNullOfOrNull { find(it.items) } ?: return false
    item.onClick()
    return true
}

/** The menu bar drawn by the app (Windows). */
@Composable
internal fun AppMenuBar(menus: List<TopMenu>, palette: MenuBarPalette) {
    var open by remember { mutableStateOf<Int?>(null) }
    Row(Modifier.fillMaxWidth().height(28.dp).background(palette.background), verticalAlignment = Alignment.CenterVertically) {
        menus.forEachIndexed { index, top ->
            Box {
                Text(
                    top.label,
                    color = if (top.enabled) palette.text else palette.disabled,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.clickable(enabled = top.enabled) { open = index }.padding(horizontal = 12.dp, vertical = 4.dp),
                )
                DropdownMenu(expanded = open == index, onDismissRequest = { open = null }, containerColor = palette.popup) {
                    MenuItems(top.items, palette) { open = null }
                }
            }
        }
    }
}

@Composable
private fun MenuItems(items: List<MenuNode>, palette: MenuBarPalette, close: () -> Unit) {
    items.forEach { node ->
        when (node) {
            MenuSeparator -> HorizontalDivider(color = palette.disabled.copy(alpha = 0.4f))
            is MenuItemNode -> {
                var sub by remember { mutableStateOf(false) }
                val text = (if (node.checked == true) "✓ " else "") + node.label
                DropdownMenuItem(
                    text = { Text(text, color = if (node.enabled) palette.text else palette.disabled) },
                    trailingIcon = {
                        val hint = node.shortcut?.let(::shortcutText) ?: if (node.children != null) "▸" else null
                        if (hint != null) Text(hint, color = palette.disabled, style = MaterialTheme.typography.bodySmall)
                    },
                    enabled = node.enabled,
                    onClick = { if (node.children != null) sub = true else { close(); node.onClick() } },
                )
                if (node.children != null) {
                    DropdownMenu(expanded = sub, onDismissRequest = { sub = false }, containerColor = palette.popup) {
                        MenuItems(node.children, palette) { sub = false; close() }
                    }
                }
            }
        }
    }
}

internal fun shortcutText(s: MenuShortcut): String = buildString {
    if (s.ctrl) append("Ctrl+")
    if (s.alt) append("Alt+")
    if (s.shift) append("Shift+")
    if (s.meta) append("Win+")
    append(s.key.toString().substringAfter("Key: ").ifBlank { s.key.toString() })
}

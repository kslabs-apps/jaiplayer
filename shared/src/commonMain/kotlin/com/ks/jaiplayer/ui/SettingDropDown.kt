package com.ks.jaiplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.settings_off
import com.ks.jaiplayer.resources.settings_on
import org.jetbrains.compose.resources.stringResource

/*
 * The suite's "Settings choices" rule (KS-Suite specs/conventions.md): every setting with a choice
 * of values is a drop-down that shows its current value, label on the left and drop-down on the
 * right; actions stay buttons. One component for the phone, Google TV, macOS and Windows, so every
 * choice looks and behaves the same:
 *  - mouse, touch and keyboard (Tab to the field, Enter or Space opens, Up and Down move, Enter picks);
 *  - Google TV: OK opens, Up and Down move, OK picks and closes, Back closes without a change,
 *    and the focus returns to the drop-down;
 *  - the open list marks the chosen value with a check and scrolls inside when it is long;
 *  - a pick applies at once (the caller's `onSelect`); the caller remembers it as before.
 */

/** One value of a drop-down: what it stands for and the text shown for it. */
class DropDownOption<T>(val value: T, val label: String)

/** A section heading in Settings. */
@Composable
fun SettingsHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(bottom = 4.dp).semantics { heading() },
    )
}

/**
 * A setting with a choice of values: [label] (and an optional [description] under it) on the left,
 * the drop-down on the right showing the current value; when the room is narrow the drop-down sits
 * below the label at full width. [id] names it for tests and for the accessibility tree.
 */
@Composable
fun <T> SettingDropDown(
    id: String,
    label: String,
    options: List<DropDownOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    descriptionIsProblem: Boolean = false,
    enabled: Boolean = true,
) {
    // The field stays the same one at every width (JP-044): made anew while the window is laid out, its open
    // list would be closed at a moment when Compose cannot bear it, and the window would stand still.
    Layout(
        content = {
            Column {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                if (description != null) Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (descriptionIsProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropDownField(id, options, selected, onSelect, Modifier, enabled, label)
        },
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) { (text, field), constraints ->
        val width = constraints.maxWidth
        if (width < STACK_BELOW.roundToPx()) {
            val above = text.measure(Constraints.fixedWidth(width))
            val below = field.measure(Constraints.fixedWidth(width))
            val top = above.height + 6.dp.roundToPx()
            layout(width, top + below.height) {
                above.placeRelative(0, 0)
                below.placeRelative(0, top)
            }
        } else {
            val right = field.measure(Constraints.fixedWidth((width / 2).coerceIn(FIELD_MIN.roundToPx(), FIELD_MAX.roundToPx())))
            val left = text.measure(Constraints(maxWidth = (width - right.width - 12.dp.roundToPx()).coerceAtLeast(0)))
            val height = maxOf(left.height, right.height)
            layout(width, height) {
                left.placeRelative(0, (height - left.height) / 2)
                right.placeRelative(width - right.width, (height - right.height) / 2)
            }
        }
    }
}

/** A choice between On and Off, as a drop-down (the suite rule: no switches). */
@Composable
fun OnOffDropDown(
    id: String,
    label: String,
    on: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    descriptionIsProblem: Boolean = false,
    enabled: Boolean = true,
) {
    val options = listOf(DropDownOption(true, stringResource(Res.string.settings_on)), DropDownOption(false, stringResource(Res.string.settings_off)))
    SettingDropDown(id, label, options, on, onChange, modifier, description, descriptionIsProblem, enabled)
}

@Composable
private fun <T> DropDownField(
    id: String,
    options: List<DropDownOption<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    label: String,
) {
    var open by remember { mutableStateOf(false) }
    var wasOpen by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    val chosenFocus = remember { FocusRequester() }
    val chosenIndex = options.indexOfFirst { it.value == selected }
    val current = options.getOrNull(chosenIndex)?.label ?: ""
    val tv = LocalFormFactor.current == FormFactor.Tv
    val shape = RoundedCornerShape(8.dp)
    val colors = MaterialTheme.colorScheme

    // Open: the remote starts on the chosen value. Closed again (pick, Back or a tap outside): the focus returns to the field.
    LaunchedEffect(open) {
        if (open) {
            withFrameNanos { }
            runCatching { chosenFocus.requestFocus() }
        } else if (wasOpen) {
            runCatching { fieldFocus.requestFocus() }
        }
        wasOpen = open
    }

    androidx.compose.foundation.layout.Box(modifier) {
        Row(
            Modifier.fillMaxWidth()
                .defaultMinSize(minHeight = if (tv) 56.dp else 48.dp)
                .testTag("dropdown:$id")
                .focusRequester(fieldFocus)
                .onFocusChanged { focused = it.isFocused || it.hasFocus }
                .background(colors.surfaceVariant.copy(alpha = if (enabled) 0.38f else 0.16f), shape)
                .border(if (focused) BorderStroke(3.dp, colors.primary) else BorderStroke(1.dp, colors.outline.copy(alpha = if (enabled) 0.55f else 0.3f)), shape)
                .onKeyEvent { event ->
                    // Space opens too (Enter and OK are the button's own).
                    if (enabled && event.key == Key.Spacebar && event.type == KeyEventType.KeyUp) { open = true; true } else false
                }
                .clickable(enabled = enabled, role = Role.DropdownList) { open = true }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                current,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.5f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            Arrow(if (enabled) colors.onSurfaceVariant else colors.onSurfaceVariant.copy(alpha = 0.5f))
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            modifier = Modifier.widthIn(min = FIELD_MIN).testTag("dropdown:$id:list"),
        ) {
            // A long list scrolls inside the drop-down.
            Column(
                Modifier.heightIn(max = LIST_MAX)
                    // Back (Escape on a desktop keyboard) closes the list and changes nothing, wherever the platform's own popup does not do it.
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && (event.key == Key.Escape || event.key == Key.Back)) { open = false; true } else false
                    }
                    .verticalScroll(rememberScrollState()),
            ) {
                options.forEachIndexed { index, option ->
                    val isChosen = index == chosenIndex
                    var itemFocused by remember { mutableStateOf(false) }
                    DropdownMenuItem(
                        text = {
                            Text(option.label, fontWeight = if (isChosen) FontWeight.SemiBold else FontWeight.Normal)
                        },
                        leadingIcon = { Text(if (isChosen) "✓" else "", Modifier.width(16.dp)) },
                        onClick = {
                            open = false
                            if (!isChosen) onSelect(option.value)
                        },
                        modifier = Modifier
                            .testTag("dropdown:$id:item:$index")
                            .then(if (index == maxOf(chosenIndex, 0)) Modifier.focusRequester(chosenFocus) else Modifier)
                            .onFocusChanged { itemFocused = it.isFocused || it.hasFocus }
                            .background(if (itemFocused) colors.primary.copy(alpha = 0.22f) else Color.Transparent)
                            .semantics { this.selected = isChosen },
                    )
                }
            }
        }
    }
}

@Composable
private fun Arrow(tint: Color) {
    Canvas(Modifier.size(width = 12.dp, height = 8.dp)) {
        val path = Path().apply {
            moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2f, size.height); close()
        }
        drawPath(path, tint)
    }
}

internal val STACK_BELOW = 340.dp
private val FIELD_MIN = 160.dp
private val FIELD_MAX = 260.dp
private val LIST_MAX = 320.dp

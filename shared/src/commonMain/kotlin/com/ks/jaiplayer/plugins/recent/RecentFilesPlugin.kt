package com.ks.jaiplayer.plugins.recent

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ks.jaiplayer.player.formatPlaybackTime
import com.ks.jaiplayer.player.isSong
import com.ks.jaiplayer.plugin.JaiPlugin
import com.ks.jaiplayer.plugin.MenuEntry
import com.ks.jaiplayer.plugin.MenuGroup
import com.ks.jaiplayer.plugin.PluginContext
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.common_remove
import com.ks.jaiplayer.resources.home_clear_recent
import com.ks.jaiplayer.resources.home_recent
import com.ks.jaiplayer.resources.home_recent_empty
import com.ks.jaiplayer.resources.home_recent_missing
import com.ks.jaiplayer.resources.home_recent_resume_cd
import com.ks.jaiplayer.resources.menu_open_recent
import com.ks.jaiplayer.ui.JaiIcons
import com.ks.jaiplayer.ui.LocalMetrics
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.jaiplayer.ui.tvFocusRing
import com.ks.utility.playbackengine.player.MediaRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

/** Built-in plugin: the last 20 files played, on the home screen and in File → Open recent. */
class RecentFilesPlugin : JaiPlugin {
    override val id = "recent-files"
    override val name = "Recent files"
    override val nameResource get() = Res.string.home_recent

    private var recent by mutableStateOf(emptyList<MediaRef>())

    override fun install(context: PluginContext) {
        val store = RecentFiles(context.settings)
        recent = store.load()
        context.onMediaOpened { recent = store.add(it) }
        context.addHomeSection {
            RecentSection(
                recent, context.host,
                resumeVersion = context.registry.resumeVersion,
                resumeOf = { uri -> context.registry.savedPosition(uri) },
                open = context.open,
                remove = { recent = store.remove(it.uri) },
                clear = { recent = store.clear() },
            )
        }
        context.addMenuEntry(
            MenuGroup.File,
            MenuEntry(
                label = { stringResource(Res.string.menu_open_recent) },
                enabled = { recent.isNotEmpty() },
                children = {
                    recent.map { media -> MenuEntry(label = { media.title }, onClick = { context.open(media) }) } +
                        MenuEntry(label = { stringResource(Res.string.home_clear_recent) }, onClick = { recent = store.clear() })
                },
            ),
        )
    }
}

/** Normalized progress fraction in (0f, 1f], or null when there is no valid unfinished position. */
internal fun resumeProgressFraction(positionMs: Long, durationMs: Long): Float? {
    if (durationMs <= 0L || positionMs <= 0L) return null
    return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
}

@Composable
private fun RecentSection(
    recent: List<MediaRef>,
    host: PlatformHost,
    resumeVersion: Int,
    resumeOf: (String) -> Pair<Long, Long>?,
    open: (MediaRef) -> Unit,
    remove: (MediaRef) -> Unit,
    clear: () -> Unit,
) {
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.home_recent), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (recent.isNotEmpty()) TextButton(onClick = clear) { Text(stringResource(Res.string.home_clear_recent)) }
        }
        Spacer(Modifier.height(8.dp))
        if (recent.isEmpty()) {
            Text(
                stringResource(Res.string.home_recent_empty),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            )
        } else {
            // A plain column: the home screen scrolls as a whole (the list is short), so nothing is cut off.
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                recent.forEach { media ->
                    androidx.compose.runtime.key(media.uri) {
                        RecentRow(media, host, resumeVersion, resumeOf, open, remove)
                    }
                }
            }
        }
    }
}

private data class RecentMeta(
    val exists: Boolean,
    val location: String,
    val resume: Pair<Long, Long>? = null,
)

@Composable
private fun RecentRow(
    media: MediaRef,
    host: PlatformHost,
    resumeVersion: Int,
    resumeOf: (String) -> Pair<Long, Long>?,
    open: (MediaRef) -> Unit,
    remove: (MediaRef) -> Unit,
) {
    val m = LocalMetrics.current
    // Check local/content files and resume positions off the UI thread so Home composes without blocking on Binder IPC or disk stat.
    val initial = RecentMeta(exists = true, location = if (media.isStream) media.streamHost else "", resume = null)
    val meta = produceState(initial, media, host, resumeVersion) {
        value = withContext(Dispatchers.Default) {
            val resume = runCatching { resumeOf(media.uri) }.getOrNull()
            if (media.isStream) {
                RecentMeta(exists = true, location = media.streamHost, resume = resume)
            } else {
                val (exists, loc) = runCatching { host.exists(media) to host.location(media) }.getOrDefault(false to "")
                RecentMeta(exists = exists, location = loc, resume = resume)
            }
        }
    }.value
    val exists = meta.exists
    val resume = meta.resume
    val fraction = resume?.let { (pos, dur) -> resumeProgressFraction(pos, dur) }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth().tvFocusRing(RoundedCornerShape(10.dp)),
    ) {
        Row(
            Modifier.clickable(enabled = exists) { open(media) }.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(if (isSong(media)) JaiIcons.Music else JaiIcons.Film, null, Modifier.size(m.icon).alpha(if (exists) 1f else 0.4f))
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f).alpha(if (exists) 1f else 0.5f)) {
                Text(media.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                Text(
                    if (exists) meta.location else stringResource(Res.string.home_recent_missing),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (exists && resume != null && fraction != null) {
                    val posText = formatPlaybackTime(resume.first)
                    val durText = formatPlaybackTime(resume.second)
                    val cd = stringResource(Res.string.home_recent_resume_cd, posText, durText)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        Modifier.fillMaxWidth()
                            .testTag("recent:progress:${media.uri}")
                            .semantics(mergeDescendants = true) { contentDescription = cd },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier.weight(1f)
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        ) {
                            Box(
                                Modifier.fillMaxHeight()
                                    .fillMaxWidth(fraction)
                                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp)),
                            )
                        }
                        Text(
                            "$posText / $durText",
                            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
            IconButton(onClick = { remove(media) }, modifier = Modifier.tvFocusRing()) {
                Icon(JaiIcons.Close, stringResource(Res.string.common_remove), Modifier.size(m.icon * 0.8f))
            }
        }
    }
}

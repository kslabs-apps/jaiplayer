package com.ks.jaiplayer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ks.utility.playbackengine.player.PlayerError
import com.ks.jaiplayer.resources.Res
import com.ks.jaiplayer.resources.app_name
import com.ks.jaiplayer.resources.common_settings
import com.ks.jaiplayer.resources.error_vlc_missing_body
import com.ks.jaiplayer.resources.error_vlc_missing_title
import com.ks.jaiplayer.resources.home_drop_hint
import com.ks.jaiplayer.resources.home_open_file
import com.ks.jaiplayer.resources.home_open_series
import org.jetbrains.compose.resources.stringResource

@Composable
fun HomeScreen(app: JaiPlayerState) {
    val m = LocalMetrics.current
    val form = LocalFormFactor.current
    val engineMissing by remember(app.engine) {
        app.engine.state.map { it.error == PlayerError.EngineMissing }.distinctUntilChanged()
    }.collectAsState(initial = app.engine.state.value.error == PlayerError.EngineMissing)
    val openFocus = remember { FocusRequester() }
    if (form == FormFactor.Tv) LaunchedEffect(Unit) { runCatching { openFocus.requestFocus() } }

    // Laid out by width class (compact under 600 dp, medium to 840 dp, expanded above) and height,
    // so a compact landscape phone (JP-010) or small desktop window fits cleanly and scrolls when needed.
    BoxWithConstraints(
        Modifier.fillMaxSize()
            .mediaDropTarget { files -> app.openAll(files) }
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(m.safe),
    ) {
        val compactHeight = form != FormFactor.Tv && maxHeight < 440.dp
        val topGap = homeTopGap(widthClassOf(maxWidth.value), compactHeight)
        val sectionGap = if (compactHeight) 16.dp else 32.dp
        // The settings button has its own row at the top right, so it never overlaps the title.
        Row(Modifier.fillMaxWidth().align(Alignment.TopEnd), horizontalArrangement = Arrangement.End) {
            IconButton(onClick = { app.showSettings = true }, modifier = Modifier.tvFocusRing()) {
                Icon(JaiIcons.Settings, stringResource(Res.string.common_settings), Modifier.size(m.icon))
            }
        }
        // The whole page scrolls, so at the smallest window (or a big scale) the hint and the recent files stay reachable.
        Column(
            Modifier.align(Alignment.TopCenter).widthIn(max = 720.dp).fillMaxWidth()
                .padding(top = m.icon + 24.dp).verticalScroll(rememberScrollState()).padding(top = topGap),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Wordmark(dev = app.host.isDev)
            Spacer(Modifier.height(sectionGap))
            if (engineMissing) {
                EngineMissingCard()
                Spacer(Modifier.height(if (compactHeight) 16.dp else 24.dp))
            }
            if (compactHeight) {
                // In compact landscape, place both actions side-by-side when wide enough so empty recent text fits unclipped (JP-010).
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OpenFileButton(m, openFocus, app::pickAndOpen)
                    OpenSeriesButton(m, app::pickFolderAndOpen)
                }
            } else {
                OpenFileButton(m, openFocus, app::pickAndOpen)
                Spacer(Modifier.height(10.dp))
                OpenSeriesButton(m, app::pickFolderAndOpen)
            }
            if (form == FormFactor.Desktop) {
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(Res.string.home_drop_hint),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            // Sections added by plugins (recent files, …).
            app.plugins.homeSections.forEach { section ->
                Spacer(Modifier.height(sectionGap))
                section()
            }
        }
    }
}

@Composable
private fun OpenFileButton(m: Metrics, focusRequester: FocusRequester, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.focusRequester(focusRequester).tvFocusRing(RoundedCornerShape(14.dp)).height(m.button + 12.dp),
        shape = RoundedCornerShape(14.dp),
    ) {
        Icon(JaiIcons.Folder, null, Modifier.size(m.icon))
        Spacer(Modifier.size(10.dp))
        Text(stringResource(Res.string.home_open_file), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun OpenSeriesButton(m: Metrics, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.tvFocusRing(RoundedCornerShape(14.dp)).height(m.button + 8.dp),
    ) {
        Icon(JaiIcons.Episodes, null, Modifier.size(m.icon))
        Spacer(Modifier.size(10.dp))
        Text(stringResource(Res.string.home_open_series))
    }
}

/** Space above the content: tighter in a compact width or landscape height. */
internal fun homeTopGap(width: WidthClass, compactHeight: Boolean = false) =
    if (width == WidthClass.Compact || compactHeight) 0.dp else 16.dp

@Composable
private fun Wordmark(dev: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(10.dp)) {
            Icon(
                JaiIcons.Play, null,
                Modifier.padding(8.dp).size(24.dp),
                tint = MaterialTheme.colorScheme.onPrimary,
            )
        }
        Spacer(Modifier.size(12.dp))
        Text(stringResource(Res.string.app_name) + if (dev) " DEV" else "", fontSize = 28.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun EngineMissingCard() {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(Res.string.error_vlc_missing_title),
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(stringResource(Res.string.error_vlc_missing_body), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

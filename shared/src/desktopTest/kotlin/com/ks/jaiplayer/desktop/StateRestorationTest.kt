package com.ks.jaiplayer.desktop

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.ks.jaiplayer.FakeEngine
import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.ui.BrowseMode
import com.ks.jaiplayer.ui.FormFactor
import com.ks.jaiplayer.ui.JaiPlayerApp
import com.ks.jaiplayer.ui.JaiPlayerState
import com.ks.jaiplayer.ui.MediaFolder
import com.ks.jaiplayer.ui.MediaLibrary
import com.ks.jaiplayer.ui.PlatformHost
import com.ks.jaiplayer.ui.Screen
import com.ks.utility.playbackengine.player.MediaRef
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class StateRestorationTest {
    private class FakeLibrary(
        private val folderList: List<MediaFolder>,
        private val fileMap: Map<String, List<MediaRef>>,
    ) : MediaLibrary {
        val accessCalls = AtomicInteger(0)
        val foldersCalls = AtomicInteger(0)
        val filesCalls = AtomicInteger(0)

        override fun requestAccess(onResult: (Boolean) -> Unit) {
            accessCalls.incrementAndGet()
            onResult(true)
        }

        override suspend fun folders(): List<MediaFolder> {
            foldersCalls.incrementAndGet()
            return folderList
        }

        override suspend fun files(folder: MediaFolder): List<MediaRef> {
            filesCalls.incrementAndGet()
            return fileMap[folder.id].orEmpty()
        }
    }

    private class StubHost(override val library: MediaLibrary? = null) : PlatformHost {
        override val formFactor = FormFactor.Desktop
        override fun pickMedia(onPicked: (MediaRef) -> Unit) {}
        override fun pickFolder(onPicked: (List<MediaRef>) -> Unit) {}
        override fun pickSubtitle(onPicked: (String) -> Unit) {}
        override fun exists(media: MediaRef) = true
        override fun location(media: MediaRef) = ""
    }

    @Test fun homeScreenSurvivesPlayerRoundTripViaSaveableStateHolder() = runComposeUiTest {
        val engine = FakeEngine()
        val app = JaiPlayerState(engine, StubHost(), MemorySettingsStore(), listOf("en"), scope = CoroutineScope(Dispatchers.Unconfined))
        app.plugins.homeSections += {
            Spacer(Modifier.height(1200.dp))
            Text("Bottom sentinel")
        }

        setContent { JaiPlayerApp(app) }
        waitForIdle()
        onNodeWithText("Open file…").assertIsDisplayed()

        // Scroll HomeScreen down to the bottom sentinel before entering Player.
        onNodeWithText("Bottom sentinel").performScrollTo().assertIsDisplayed()

        // Navigate Home -> Player -> Home; SaveableStateHolder restores Home's scroll state.
        app.open(MediaRef("file:///sample.mp4", "sample.mp4"))
        waitForIdle()
        assertEquals(Screen.Player, app.screen)

        app.closePlayer()
        waitForIdle()
        assertEquals(Screen.Home, app.screen)
        onNodeWithText("Bottom sentinel").assertIsDisplayed()
    }

    @Test fun mediaBrowserPreservesFolderAndScrollCacheWithoutRescanning() = runComposeUiTest {
        val folders = (1..30).map { i -> MediaFolder("f$i", "Folder $i", "/media/f$i", 20) }
        val filesByFolder = folders.associate { f ->
            f.id to (1..25).map { j -> MediaRef("file://${f.location}/ep$j.mp4", "Episode $j") }
        }
        val library = FakeLibrary(folders, filesByFolder)
        val app = JaiPlayerState(FakeEngine(), StubHost(library), MemorySettingsStore(), listOf("en"), scope = CoroutineScope(Dispatchers.Unconfined))

        setContent { JaiPlayerApp(app) }
        app.browse = BrowseMode.File
        waitForIdle()

        assertEquals(1, library.accessCalls.get())
        assertEquals(1, library.foldersCalls.get())

        // Open Folder 1 and play Episode 1 (closes browser, enters Player).
        onNodeWithText("Folder 1").performClick()
        waitForIdle()
        assertEquals("f1", app.browserState.openFolder?.id)
        assertEquals(1, library.filesCalls.get())

        // Simulate scrolled position in the open folder's list.
        app.browserState.fileListStateFor("f1").requestScrollToItem(8)
        waitForIdle()
        assertEquals(8, app.browserState.fileListStateFor("f1").firstVisibleItemIndex)

        app.browsed(listOf(filesByFolder.getValue("f1").first()))
        waitForIdle()
        assertEquals(Screen.Player, app.screen)

        // Return to Home and re-open MediaBrowser: same folder, same scroll index, zero extra disk scans.
        app.closePlayer()
        app.browse = BrowseMode.File
        waitForIdle()

        assertEquals("f1", app.browserState.openFolder?.id)
        assertEquals(8, app.browserState.fileListStateFor("f1").firstVisibleItemIndex)
        assertEquals(1, library.accessCalls.get(), "must not re-request access when already granted")
        assertEquals(1, library.foldersCalls.get(), "must not re-scan folders on return")
        assertEquals(1, library.filesCalls.get(), "must not re-scan open folder files on return")
        onNodeWithText("Folder 1").assertIsDisplayed()
    }
}

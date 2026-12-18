package com.ks.jaiplayer.update

import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.utility.appupdate.HttpAnswer
import com.ks.utility.appupdate.UpdateHttp
import com.ks.utility.appupdate.UpdateManifest
import com.ks.utility.appupdate.UpdatePlatform
import com.ks.utility.appupdate.VerifiedUpdate
import com.ks.utility.appupdate.ui.HandedTo
import com.ks.utility.appupdate.ui.UpdateInstall
import com.ks.utility.appupdate.ui.UpdateStep
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** This app's use of the shared updater; the updater itself is tested in ks-utility. */
class AppUpdaterTest {
    private val dir = createTempDirectory("jaiplayer-update").toFile()
    private val settings = MemorySettingsStore()
    private val asked = mutableListOf<String>()
    private var online = true

    @AfterTest fun clean() { dir.deleteRecursively() }

    private val http = object : UpdateHttp {
        override fun get(url: String, headers: Map<String, String>, maxBytes: Int): HttpAnswer {
            asked += url
            if (!online) throw IOException("offline")
            val file = """{"version":"1.18.0","tag":"v1.18.0","asset":"ks-jaiplayer-v1.18.0.apk","sha256":"${"0".repeat(64)}"}"""
            return HttpAnswer(200, """{"schema":1,"apps":{"jaiplayer":{"app":{"android":$file},"summary":["Sound"],"notesUrl":"https://github.com/kslabs-apps/jaiplayer/releases/tag/v1.18.0"}}}""".toByteArray())
        }
        override fun download(url: String, to: File, progress: (Long, Long) -> Unit) = throw IOException("offline")
    }
    private val system = object : UpdateInstall {
        override fun downloadDir() = dir
        override fun install(update: VerifiedUpdate) = HandedTo.AndroidInstaller
        override fun openLink(url: String) {}
    }

    private fun updater(version: String = "1.17.1", isDev: Boolean = false, busy: Boolean = false) =
        appUpdater(version, isDev, UpdatePlatform.ANDROID, settings, system, { busy }, http, CoroutineScope(Dispatchers.Unconfined))

    @Test fun itStartsOffAlsoAfterAnOlderVersionAndAsksNobody() {
        for (key in listOf("update.auto", "update.lastCheck", "update.lastAutoAttempt")) settings.putString(key, "true")
        val updates = updater()
        assertFalse(updates.state.value.automatic)
        updates.onAppOpened()
        assertEquals(emptyList(), asked)
        assertEquals(emptyList(), settings.dump(), "the old updater's values are gone")
    }

    // issue: JP-034
    // issue: JP-035
    @Test fun openingTheScreenAgainAndAgainAsksOnceAlsoOffline() {
        online = false
        updater().setAutomatic(true)
        val updates = updater()
        repeat(5) { updates.onAppOpened(); updates.onForeground() }
        assertEquals(listOf(UpdateManifest.URL), asked)
    }

    @Test fun anUpdateIsFoundUnderThisAppsNameAndWaitsForThePlayerToClose() {
        updater().setAutomatic(true)
        updater(busy = true).also { it.onAppOpened() }.state.value.let {
            assertEquals("1.18.0", it.news?.version)
            assertFalse(it.popup, "never over a playing video")
        }
        assertTrue(updater().also { it.onAppOpened() }.state.value.popup)
    }

    // issue: JP-018
    @Test fun aDevBuildIsOfferedNothingWhateverItsVersionSays() {
        val updates = updater("1.17.1", isDev = true)
        updates.setAutomatic(true)
        updates.onAppOpened()
        updates.checkNow()
        assertEquals(UpdateStep.DevBuild, updates.state.value.step)
        assertEquals(emptyList(), asked)
    }

    // issue: JP-017
    @Test fun theInstallerOfTheVersionThatRunsIsDeletedAndANewerOneStays() {
        for (v in listOf("1.15.0", "1.17.1", "1.18.0")) File(dir, "ks-jaiplayer-v$v-macos-arm64.dmg").writeText("x")
        updater().onAppOpened()
        assertEquals(listOf("ks-jaiplayer-v1.18.0-macos-arm64.dmg"), dir.list()?.toList())
    }
}

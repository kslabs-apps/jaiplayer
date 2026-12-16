package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.jaiplayer.update.GitHubUpdater
import com.ks.jaiplayer.update.OpenedOn
import com.ks.jaiplayer.update.SignedSums
import com.ks.jaiplayer.update.UpdateInstaller
import com.ks.utility.appupdate.DesktopInstaller as UtilityInstaller
import com.ks.utility.appupdate.UpdatePlatform
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class InstalledUpdatesTest {
    // issue: JP-017
    @Test
    fun theInstallerOfTheVersionThatRunsIsDeletedAndANewerOneStays() {
        val dir = File.createTempFile("ks-jaiplayer-update", "").apply { delete(); mkdirs(); deleteOnExit() }
        val old = File(dir, "ks-jaiplayer-v1.15.0-macos-arm64.dmg").apply { writeText("x") }
        val same = File(dir, "ks-jaiplayer-v1.16.1-macos-arm64.dmg").apply { writeText("x") }
        val newer = File(dir, "ks-jaiplayer-v1.17.0-macos-arm64.dmg").apply { writeText("x") }
        assertEquals(2, removeInstalledUpdates(dir, "1.16.1"))
        assertFalse(old.exists())
        assertFalse(same.exists())
        assertTrue(newer.exists(), "an installer for a newer version, not yet run, stays")
        dir.deleteRecursively()
    }

    @Test
    fun gitHubUpdaterCleanUpDeletesInstalledVersionsAndSkipsDevBuilds() {
        val dir = File.createTempFile("ks-jaiplayer-upd-gh", "").apply { delete(); mkdirs(); deleteOnExit() }
        File(dir, "ks-jaiplayer-v1.15.0-android.apk").apply { writeText("x") }
        File(dir, "ks-jaiplayer-v1.16.1-android.apk").apply { writeText("x") }
        val newer = File(dir, "ks-jaiplayer-v1.17.0-android.apk").apply { writeText("x") }
        fun make(version: String) = GitHubUpdater(
            GitHubUpdater.REPO, version, UpdatePlatform.ANDROID, MemorySettingsStore(),
            object : UpdateInstaller {
                override fun downloadDir() = dir
                override fun open(file: File, signed: SignedSums?) = OpenedOn.Android
            },
        )
        assertEquals(0, make("1.16.1-dev+abc1234").cleanUp())
        assertEquals(3, dir.listFiles()?.size)
        assertEquals(2, make("1.16.1").cleanUp())
        assertEquals(setOf(newer.name), dir.list()?.toSet())
        dir.deleteRecursively()
    }

    @Test
    fun quarantineRemainsMapsToDedicatedHandOffStatus() {
        val installer = DesktopInstaller(beforeQuit = {})
        assertEquals(OpenedOn.MacQuarantined, installer.handedOn(UtilityInstaller.Opened.MAC, UtilityInstaller.Why.QUARANTINE_REMAINS))
        assertEquals(OpenedOn.Mac, installer.handedOn(UtilityInstaller.Opened.MAC, UtilityInstaller.Why.NOT_SIGNED))
        assertEquals(OpenedOn.Windows, installer.handedOn(UtilityInstaller.Opened.WINDOWS, UtilityInstaller.Why.NOT_MAC))
    }
}

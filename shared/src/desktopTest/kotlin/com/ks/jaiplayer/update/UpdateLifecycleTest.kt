package com.ks.jaiplayer.update

import com.ks.jaiplayer.settings.MemorySettingsStore
import com.ks.utility.appupdate.AppUpdate
import com.ks.utility.appupdate.GitHubRepo
import com.ks.utility.appupdate.UpdatePlatform
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * AST-032 (JP-034): one updater and one schedule per process, whatever happens to the screens; a destroyed screen never gets
 * the installer; the Play and DEV builds do no update work. AST-033 (JP-035): automatic checks, manual checks and installs
 * never overlap; an automatic attempt counts even when it fails (PRIVACY.md: at most one automatic check a day); a manual
 * check is always allowed; nothing a check finds replaces a newer state. All with a fake clock, transport and installer.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class UpdateLifecycleTest {
    private val repo = requireNotNull(GitHubRepo.parse(GitHubUpdater.REPO))
    private val apk = "apk bytes".toByteArray()
    private val apkSha = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }

    private fun releases(version: String) =
        """[{"tag_name":"v$version","assets":[{"name":"ks-jaiplayer-v$version-android.apk","size":${apk.size},""" +
            """"digest":"sha256:$apkSha","browser_download_url":"${repo.downloadPrefix}v$version/ks-jaiplayer-v$version-android.apk"}]}]"""

    private class FakeTransport(var body: String) : UpdateTransport {
        var asked = 0
        var active = 0
        var mostAtOnce = 0
        var offline = false
        var answerGate: CompletableDeferred<Unit>? = null
        var downloadGate: CompletableDeferred<Unit>? = null
        lateinit var content: ByteArray

        override suspend fun latest(): String {
            asked++; active++; mostAtOnce = maxOf(mostAtOnce, active)
            try {
                answerGate?.await()
                if (offline) throw IOException("offline")
                return body
            } finally { active-- }
        }

        override suspend fun download(url: String, to: File) {
            active++; mostAtOnce = maxOf(mostAtOnce, active)
            try { downloadGate?.await(); to.writeBytes(content) } finally { active-- }
        }
    }

    /** Opens on the screen attached at that moment, as the Android installer does ("app" when none is). */
    private class FakeInstaller(private val dir: File, private val host: InstallerHost<String>) : UpdateInstaller {
        val openedOn = mutableListOf<String>()
        override fun downloadDir() = dir
        override fun open(file: File, signed: SignedSums?): OpenedOn { openedOn += host.current() ?: "app"; return OpenedOn.Android }
    }

    private inner class Rig(scope: TestScope) {
        val settings = MemorySettingsStore()
        val transport = FakeTransport(releases("1.16.2")).apply { content = apk }
        val host = InstallerHost<String>()
        val installer = FakeInstaller(File.createTempFile("jp-upd", "").apply { delete(); mkdirs(); deleteOnExit() }, host)
        val updater = GitHubUpdater(
            GitHubUpdater.REPO, "1.16.2", UpdatePlatform.ANDROID, settings, installer,
            scope = scope.backgroundScope, now = { DAY0 + scope.testScheduler.currentTime }, transport = transport,
        )
    }

    private fun TestScope.passHours(hours: Int) { advanceTimeBy(hours * HOUR); runCurrent() }
    private fun TestScope.afterStart() { advanceTimeBy(AppUpdate.STARTUP_DELAY_MS + 1); runCurrent() }

    // issue: JP-034
    @Test fun recreatingTheScreenManyTimesKeepsOneUpdaterAndOneSchedule() = runTest {
        val owner = UpdaterOwner<GitHubUpdater>()
        var made = 0
        val rig = Rig(this)
        repeat(10) { i ->
            val updater = owner.obtain(enabled = true) { made++; rig.updater.also { it.start() } }!!
            rig.host.attach("activity $i")
            updater.start()
            updater.onForeground()
            if (i < 9) rig.host.detach("activity $i")
        }
        assertEquals(1, made)
        assertTrue(rig.updater.isScheduled)
        afterStart()
        assertEquals(1, rig.transport.asked, "ten recreations, one check")
        passHours(22)
        assertEquals(1, rig.transport.asked, "one schedule: hourly looks, at most one check a day")
        passHours(3)
        assertEquals(2, rig.transport.asked, "the next day it checks again, once")
        rig.updater.stop()
    }

    // issue: JP-034
    @Test fun anInstallGoesOnAcrossARecreationAndOpensFromTheNewScreenNeverTheDestroyedOne() = runTest {
        val rig = Rig(this)
        rig.transport.body = releases("2.0.0")
        rig.updater.checkNow(); runCurrent()
        assertIs<UpdateStatus.Available>(rig.updater.status.value)
        rig.host.attach("first")
        rig.transport.downloadGate = CompletableDeferred()
        rig.updater.install(); runCurrent()
        assertIs<UpdateStatus.Downloading>(rig.updater.status.value)
        // The screen turns: the old one is destroyed, a new one attached; the download is not interrupted.
        rig.host.attach("second")
        rig.host.detach("first")
        rig.transport.downloadGate!!.complete(Unit); runCurrent()
        assertEquals(listOf("second"), rig.installer.openedOn)
        assertEquals(UpdateStatus.Opened(OpenedOn.Android), rig.updater.status.value)
        // Destroyed with no new screen: the application opens it, never the destroyed screen.
        rig.host.detach("second")
        rig.updater.install(); runCurrent()
        assertEquals(listOf("second", "app"), rig.installer.openedOn)
    }

    // issue: JP-034
    @Test fun thePlayAndDevBuildsMakeNoUpdaterAndDoNoWork() {
        val owner = UpdaterOwner<GitHubUpdater>()
        repeat(5) { assertNull(owner.obtain(enabled = false) { error("the Play and DEV builds never make an updater") }) }
        val host = InstallerHost<String>()
        host.attach("a"); host.detach("b")
        assertEquals("a", host.current(), "a late detach of another screen leaves the attached one")
    }

    // issue: JP-035
    @Test fun simultaneousTriggersNeverOverlapAndTheManualAnswerWins() = runTest {
        val rig = Rig(this)
        rig.transport.answerGate = CompletableDeferred()
        rig.updater.start()
        afterStart()
        repeat(3) { rig.updater.onForeground() }
        rig.updater.checkNow(); rig.updater.checkNow()
        runCurrent()
        assertEquals(UpdateStatus.Checking, rig.updater.status.value)
        rig.transport.answerGate!!.complete(Unit); runCurrent()
        assertEquals(1, rig.transport.mostAtOnce, "never two requests at once")
        assertEquals(2, rig.transport.asked, "one automatic check and one manual check")
        assertEquals(UpdateStatus.UpToDate("1.16.2"), rig.updater.status.value)
        rig.updater.stop()
    }

    // issue: JP-035
    @Test fun anOfflineAutomaticCheckStillCountsAsTheDaysCheckAndAManualOneIsAllowed() = runTest {
        val rig = Rig(this)
        rig.transport.offline = true
        rig.updater.start()
        afterStart()
        repeat(23) { rig.updater.onForeground(); passHours(1) }
        assertEquals(1, rig.transport.asked, "one automatic attempt a day, even offline and resumed every hour")
        assertTrue(rig.settings.getString(GitHubUpdater.LAST_AUTO_ATTEMPT_KEY) != null)
        assertNull(rig.settings.getString(GitHubUpdater.LAST_CHECK_KEY), "a failed check is no success")
        assertEquals(UpdateStatus.Idle, rig.updater.status.value, "an automatic check says nothing")
        rig.updater.checkNow(); runCurrent()
        assertEquals(2, rig.transport.asked)
        assertIs<UpdateStatus.Failed>(rig.updater.status.value)
        // The next day, back online: eligible again.
        rig.transport.offline = false
        passHours(2)
        assertEquals(3, rig.transport.asked)
        assertTrue(rig.settings.getString(GitHubUpdater.LAST_CHECK_KEY) != null)
        rig.updater.stop()
    }

    // issue: JP-035
    @Test fun turnedOffAutomaticChecksAskNothingButTheManualCheckStillWorks() = runTest {
        val rig = Rig(this)
        rig.updater.setAutoCheck(false)
        rig.updater.start()
        afterStart()
        repeat(3) { rig.updater.onForeground(); passHours(24) }
        assertEquals(0, rig.transport.asked)
        rig.updater.checkNow(); runCurrent()
        assertEquals(1, rig.transport.asked)
        assertEquals(UpdateStatus.UpToDate("1.16.2"), rig.updater.status.value)
        rig.updater.stop()
    }

    // issue: JP-035
    @Test fun noCheckRunsDuringAnInstallAndNoAnswerReplacesItsState() = runTest {
        val rig = Rig(this)
        rig.transport.body = releases("2.0.0")
        rig.updater.checkNow(); runCurrent()
        rig.transport.downloadGate = CompletableDeferred()
        rig.updater.install(); runCurrent()
        val asked = rig.transport.asked
        // A day later, while the download still runs: the timer, a resume and a press do nothing.
        rig.updater.start()
        passHours(25)
        rig.updater.onForeground(); rig.updater.checkNow(); runCurrent()
        assertEquals(asked, rig.transport.asked)
        assertIs<UpdateStatus.Downloading>(rig.updater.status.value)
        rig.transport.downloadGate!!.complete(Unit); runCurrent()
        assertEquals(UpdateStatus.Opened(OpenedOn.Android), rig.updater.status.value)
        // The next automatic check finds the same update: the handed-on state stays.
        passHours(25)
        assertTrue(rig.transport.asked > asked)
        assertEquals(UpdateStatus.Opened(OpenedOn.Android), rig.updater.status.value)
        rig.updater.stop()
    }

    // issue: JP-035
    @Test fun aSecondStartDoesNotStartASecondSchedule() = runTest {
        val rig = Rig(this)
        rig.updater.start(); rig.updater.start(); rig.updater.start()
        afterStart()
        assertEquals(1, rig.transport.asked)
        val owner = UpdaterOwner<GitHubUpdater>()
        assertSame(owner.obtain(true) { rig.updater }, owner.obtain(true) { error("made twice") })
        rig.updater.stop()
    }

    private companion object {
        const val HOUR = 60L * 60 * 1000
        /** A fixed day, so the fake clock never starts at 0. */
        const val DAY0 = 1_765_700_000_000L
    }
}

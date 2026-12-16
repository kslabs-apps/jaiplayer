package com.ks.jaiplayer.update

import com.ks.utility.appupdate.AppUpdate
import com.ks.utility.appupdate.GitHubRepo
import com.ks.utility.appupdate.UpdateOutcome
import com.ks.utility.appupdate.UpdatePlatform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Releases after 1.13.0 have no Intel Mac installer (specs/plan-per-platform.md). An Intel build
 * must never be given the Apple Silicon one, which it cannot run: to it, such a release is not a
 * newer version (ks-utility's specs/app-update.md).
 */
class IntelMacUpdateTest {
    private val repo = requireNotNull(GitHubRepo.parse(GitHubUpdater.REPO))

    private fun asset(name: String) =
        """{"name":"$name","size":1,"digest":"sha256:${"0".repeat(64)}",""" +
            """"browser_download_url":"${repo.downloadPrefix}v2.0.0/$name"}"""

    private val releases = listOf("macos-arm64.dmg", "windows-x64.msi", "android.apk", "google-tv.apk")
        .joinToString(",", """[{"tag_name":"v2.0.0","assets":[""", "]}]") { asset("ks-jaiplayer-v2.0.0-$it") }

    @Test fun anIntelMacIsNeverGivenTheAppleSiliconInstaller() {
        val outcome = AppUpdate.evaluateReleases(releases, repo, "1.13.0", UpdatePlatform.MACOS_X64)
        assertEquals(UpdateOutcome.UpToDate("1.13.0"), outcome)
    }

    @Test fun anAppleSiliconMacIsOfferedIt() {
        val outcome = AppUpdate.evaluateReleases(releases, repo, "1.13.0", UpdatePlatform.MACOS_ARM64)
        assertEquals("ks-jaiplayer-v2.0.0-macos-arm64.dmg", assertIs<UpdateOutcome.Available>(outcome).asset.name)
    }
}

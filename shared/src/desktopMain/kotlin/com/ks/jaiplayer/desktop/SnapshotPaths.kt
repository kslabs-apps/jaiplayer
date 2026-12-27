package com.ks.jaiplayer.desktop

import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Resolves local snapshot destinations in the system Pictures folder (J4 / C4).
 * Snapshots are written strictly on this computer and never uploaded or sent anywhere.
 */
object SnapshotPaths {
    private val timestampFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")

    /** Returns `~/Pictures` (macOS/Linux) or `%USERPROFILE%\Pictures` (Windows). */
    fun picturesDir(
        userHome: String = System.getProperty("user.home").orEmpty(),
        userProfile: String? = System.getenv("USERPROFILE"),
        osName: String = System.getProperty("os.name").orEmpty(),
    ): File {
        val root = if (osName.startsWith("Windows", ignoreCase = true) && !userProfile.isNullOrBlank()) {
            userProfile
        } else {
            userHome
        }
        return File(root, "Pictures")
    }

    /**
     * Picks a non-colliding `JaiPlayer-YYYYMMDD-HHmmss.png` path inside [dir].
     * Ensures [dir] exists only when [createDir] is true.
     */
    fun nextSnapshotFile(
        dir: File = picturesDir(),
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        createDir: Boolean = false,
    ): File {
        if (createDir && !dir.exists()) dir.mkdirs()
        val stamp = timestampFormat.format(now.atZone(zone))
        val base = "JaiPlayer-$stamp"
        val first = File(dir, "$base.png")
        if (!first.exists()) return first
        var index = 1
        while (true) {
            val candidate = File(dir, "$base-$index.png")
            if (!candidate.exists()) return candidate
            index++
        }
    }
}

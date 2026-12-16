package com.ks.jaiplayer.update

import com.ks.jaiplayer.settings.SettingsStore
import com.ks.utility.appupdate.AppUpdate
import com.ks.utility.appupdate.GitHubRepo
import com.ks.utility.appupdate.Release
import com.ks.utility.appupdate.ReleaseAsset
import com.ks.utility.appupdate.Sha256
import com.ks.utility.appupdate.UpdateOutcome
import com.ks.utility.appupdate.UpdatePlatform
import com.ks.utility.appupdate.UpdateSignature
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI

/** The platform's part: where downloads go and how the verified file reaches the installer. */
interface UpdateInstaller {
    /** A folder of the app's own, emptied before each download. */
    fun downloadDir(): File

    /** True when the system lets this app install the file (Android's "install unknown apps"). */
    fun canInstall(): Boolean = true

    /** True where [open] checks the release's signature, so it is downloaded too (desktop). */
    val checksSignature: Boolean get() = false

    /**
     * Installs the verified file or hands it to the system; returns which, for the sentence
     * shown. [signed] is the release's checksum list and its signature, given only when
     * [checksSignature] and the release has the list. Throws [UpdateRefused] when they do not
     * vouch for the file.
     */
    fun open(file: File, signed: SignedSums?): OpenedOn

    fun openPermissionSettings() {}
}

/** A release's `SHA256SUMS` and the text of its `SHA256SUMS.sig`; [signature] null without one. */
class SignedSums(val sums: ByteArray, val signature: String?)

/** The update failed its checks; nothing was opened or changed. */
class UpdateRefused(cause: Throwable) : Exception(cause.message, cause)

/** How the updater reaches GitHub: the release list, and a file. Replaced in tests (AST-033). */
interface UpdateTransport {
    /** The newest releases' JSON; throws [IOException] when it cannot be had. */
    suspend fun latest(): String

    /** Saves [url] as [to]; throws [IOException] when it cannot. */
    suspend fun download(url: String, to: File)
}

/**
 * Checks this app's GitHub releases and installs a newer version, following ks-utility's
 * `specs/app-update.md`: one unauthenticated GET of the newest releases (each platform has its
 * own tags), at most once a day by itself (10 s after start, then hourly if due), never by itself
 * for a build from source; the download's SHA-256 must match the one GitHub lists, or nothing is
 * opened. On the desktop the release's signature is checked too, and the Mac app installs a signed
 * update itself.
 *
 * One updater per process (AST-032): [start] keeps a single schedule however often it is called.
 * Automatic checks, manual checks and installs run one at a time (AST-033); an automatic check
 * records its attempt before it asks, so a failed one still counts as the day's check (PRIVACY.md:
 * at most one automatic check a day); a manual check is always allowed and waits for one in progress;
 * nothing a check finds overwrites a newer state (a download, an install handed on).
 */
class GitHubUpdater(
    repo: String,
    override val currentVersion: String,
    private val platform: UpdatePlatform,
    private val settings: SettingsStore,
    private val installer: UpdateInstaller,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val now: () -> Long = System::currentTimeMillis,
    transport: UpdateTransport? = null,
) : UpdateService {
    private val repo = requireNotNull(GitHubRepo.parse(repo)) { "Not owner/name: $repo" }
    private val transport: UpdateTransport = transport ?: HttpUpdateTransport(this.repo)
    override val isDevBuild = AppUpdate.parseVersion(currentVersion) == null || AppUpdate.isDevVersion(currentVersion)

    private val _status = MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    override val status: StateFlow<UpdateStatus> = _status
    private val _auto = MutableStateFlow(settings.getString(AUTO_KEY) != "false")
    override val autoCheck: StateFlow<Boolean> = _auto

    /** The update found: its version, installer, and the release's other files. */
    @Volatile private var found: Found? = null

    private data class Found(val version: String, val asset: ReleaseAsset, val release: Release?)

    /** One operation at a time: an automatic check, a manual check or an install. */
    private val operations = Mutex()
    private var schedule: Job? = null
    @Volatile private var manual: Job? = null
    @Volatile private var installing: Job? = null

    /** Whether the automatic schedule runs (for tests: exactly one, however often [start] is called). */
    internal val isScheduled: Boolean get() = schedule?.isActive == true

    /** Deletes downloaded installers of this version and older from the update cache (KU-037). */
    internal fun cleanUp(): Int =
        runCatching { AppUpdate.removeInstalledDownloads(installer.downloadDir(), currentVersion) }.getOrDefault(0)

    /** Starts the automatic schedule once, and removes already-installed installers off the main thread. */
    @Synchronized
    fun start() {
        if (schedule?.isActive == true) return
        schedule = scope.launch {
            cleanUp()
            delay(AppUpdate.STARTUP_DELAY_MS)
            while (isActive) {
                checkIfDue()
                delay(AppUpdate.RECHECK_EVERY_MS)
            }
        }
    }

    /** Ends the schedule (an updater that is thrown away). */
    @Synchronized
    fun stop() {
        schedule?.cancel()
        schedule = null
    }

    /** Android and TV: also when the app comes back to the foreground. */
    fun onForeground() {
        scope.launch { checkIfDue() }
    }

    /** The last automatic attempt or the last successful check, whichever is later. */
    private fun lastCheckOrAttempt(): Long? =
        listOfNotNull(settings.getString(LAST_CHECK_KEY)?.toLongOrNull(), settings.getString(LAST_AUTO_ATTEMPT_KEY)?.toLongOrNull()).maxOrNull()

    private fun isDue(): Boolean = AppUpdate.isCheckDue(_auto.value, currentVersion, lastCheckOrAttempt(), now())

    private suspend fun checkIfDue() {
        // Busy (another check, a download) or not due: nothing; the next hour or resume looks again.
        if (!isDue() || operations.isLocked) return
        operations.withLock {
            if (!isDue()) return
            settings.putString(LAST_AUTO_ATTEMPT_KEY, now().toString())
            check(silent = true)
        }
    }

    override fun setAutoCheck(enabled: Boolean) {
        settings.putString(AUTO_KEY, enabled.toString())
        _auto.value = enabled
    }

    /** Always allowed: it waits for an automatic check in progress; a second press while one is pending does nothing. */
    override fun checkNow() {
        if (manual?.isActive == true || installing?.isActive == true) return
        _status.value = UpdateStatus.Checking
        manual = scope.launch { operations.withLock { check(silent = false) } }
    }

    private suspend fun check(silent: Boolean) {
        val body = try {
            transport.latest()
        } catch (e: IOException) {
            if (!silent) _status.value = UpdateStatus.Failed(UpdateFailure.Check, e.message ?: e.javaClass.simpleName)
            return
        }
        settings.putString(LAST_CHECK_KEY, now().toString())
        when (val outcome = AppUpdate.evaluateReleases(body, repo, currentVersion, platform)) {
            null -> if (!silent) _status.value = UpdateStatus.Failed(UpdateFailure.Unreadable)
            is UpdateOutcome.UpToDate -> if (!silent) _status.value = UpdateStatus.UpToDate(outcome.version)
            is UpdateOutcome.NoInstaller -> if (!silent) _status.value = UpdateStatus.NoInstaller(outcome.version)
            is UpdateOutcome.Available -> {
                found = Found(outcome.version, outcome.asset, AppUpdate.parseReleases(body, repo, platform))
                // A check never replaces a newer state: one the viewer is in the middle of, or an install handed on.
                if (!silent || _status.value.isSettled()) _status.value = UpdateStatus.Available(outcome.version, outcome.asset.size)
            }
        }
    }

    private fun UpdateStatus.isSettled() =
        this is UpdateStatus.Idle || this is UpdateStatus.UpToDate || this is UpdateStatus.NoInstaller ||
            this is UpdateStatus.Available || this is UpdateStatus.Failed

    override fun install() {
        val (version, asset, release) = found ?: return
        if (installing?.isActive == true) return
        if (!installer.canInstall()) {
            _status.value = UpdateStatus.NeedsPermission
            return
        }
        _status.value = UpdateStatus.Downloading(version)
        installing = scope.launch {
            operations.withLock {
                val dir = installer.downloadDir().apply { deleteRecursively(); mkdirs() }
                val file = File(dir, asset.name)
                val signed = try {
                    downloadChecked(asset, file)
                    if (installer.checksSignature && release != null) signedSums(release, dir) else null
                } catch (e: DamagedDownload) {
                    file.delete()
                    _status.value = UpdateStatus.Failed(UpdateFailure.Damaged)
                    return@withLock
                } catch (e: IOException) {
                    file.delete()
                    _status.value = UpdateStatus.Failed(UpdateFailure.Download, e.message ?: e.javaClass.simpleName)
                    return@withLock
                }
                _status.value = try {
                    UpdateStatus.Opened(installer.open(file, signed))
                } catch (e: UpdateRefused) {
                    file.delete()
                    UpdateStatus.Failed(UpdateFailure.Refused)
                } catch (e: Exception) {
                    UpdateStatus.Failed(UpdateFailure.Open, e.message ?: e.javaClass.simpleName)
                }
            }
        }
    }

    override fun openInstallPermissionSettings() = installer.openPermissionSettings()

    /** [asset] saved as [to], its SHA-256 the one GitHub lists. */
    private suspend fun downloadChecked(asset: ReleaseAsset, to: File) {
        transport.download(asset.url, to)
        if (!Sha256.matches(Sha256.hex(to), asset.sha256)) throw DamagedDownload()
    }

    /** The release's checksum list and its signature; null for a release without the list. */
    private suspend fun signedSums(release: Release, dir: File): SignedSums? {
        suspend fun fetch(name: String): File? = release.find { it == name }?.let { asset -> File(dir, name).also { downloadChecked(asset, it) } }
        val sums = fetch(UpdateSignature.SUMS_NAME) ?: return null
        return SignedSums(sums.readBytes(), fetch(UpdateSignature.SIGNATURE_NAME)?.readText())
    }

    private class DamagedDownload : IOException("The download does not match its checksum")

    companion object {
        const val REPO = "kslabs-apps/jaiplayer"
        private const val AUTO_KEY = "update.auto"
        /** The last check that got an answer (manual or automatic). */
        internal const val LAST_CHECK_KEY = "update.lastCheck"
        /** The last automatic attempt, answered or not (AST-033). */
        internal const val LAST_AUTO_ATTEMPT_KEY = "update.lastAutoAttempt"
    }
}

/** GitHub over HTTPS: the release list, and downloads following a few redirects over HTTPS only. */
class HttpUpdateTransport(private val repo: GitHubRepo) : UpdateTransport {
    override suspend fun latest(): String = withContext(Dispatchers.IO) {
        val connection = URI(repo.releasesApiUrl).toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            repo.requestHeaders.forEach { (k, v) -> connection.setRequestProperty(k, v) }
            val code = connection.responseCode
            if (code != 200) throw IOException("HTTP $code")
            connection.inputStream.use { input -> readAtMost(input, AppUpdate.MAX_RESPONSE_BYTES).decodeToString() }
        } finally {
            connection.disconnect()
        }
    }

    override suspend fun download(url: String, to: File) = withContext(Dispatchers.IO) {
        var current = URI(url).toURL()
        // GitHub redirects release downloads to its file host; follow a few redirects over HTTPS only.
        repeat(5) {
            val c = current.openConnection() as HttpURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 15_000
                c.readTimeout = 60_000
                c.setRequestProperty("User-Agent", "ks-jaiplayer")
                when (val code = c.responseCode) {
                    200 -> {
                        c.inputStream.use { input -> to.outputStream().use { input.copyTo(it) } }
                        return@withContext
                    }
                    301, 302, 303, 307, 308 -> {
                        val next = URI(current.toString()).resolve(c.getHeaderField("Location") ?: throw IOException("HTTP $code"))
                        if (next.scheme != "https") throw IOException("Refused redirect to ${next.scheme}")
                        current = next.toURL()
                    }
                    else -> throw IOException("HTTP $code")
                }
            } finally {
                c.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }
}

/**
 * Up to [max] bytes of [input]. `InputStream.readNBytes` would do this, but Android has it only
 * from Android 13, and this code runs on Android 8 and later too.
 */
internal fun readAtMost(input: java.io.InputStream, max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    while (out.size() < max) {
        val n = input.read(buffer, 0, minOf(buffer.size, max - out.size()))
        if (n < 0) break
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}

/**
 * The one updater of the process (AST-032): an activity recreated by a rotation, a theme change or a
 * return to the app gets the same updater and schedule. [enabled] false (the Play and DEV builds,
 * which leave the updater out) makes none and does no work.
 */
class UpdaterOwner<T : Any> {
    @Volatile private var instance: T? = null

    @Synchronized
    fun obtain(enabled: Boolean, create: () -> T): T? {
        if (!enabled) return null
        return instance ?: create().also { instance = it }
    }
}

/**
 * The screen that may show the system installer (AST-032): attached when an activity is made,
 * detached when it is destroyed, so an install that finishes after a recreation goes to the new
 * screen, never to a destroyed one, and the updater keeps no destroyed screen alive.
 */
class InstallerHost<T : Any> {
    @Volatile private var current: T? = null

    @Synchronized
    fun attach(host: T) { current = host }

    /** Only the host still attached is let go: a late detach of an old screen leaves the new one. */
    @Synchronized
    fun detach(host: T) { if (current === host) current = null }

    fun current(): T? = current
}

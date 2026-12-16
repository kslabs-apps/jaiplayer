package com.ks.jaiplayer.update

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Where the downloaded update went: handed to the system, or being installed by the Mac app
 * itself, which then closes and opens again. Each has its own sentence.
 */
enum class OpenedOn { Mac, MacInstalling, MacQuarantined, Windows, Android }

/** What can go wrong, each with its own sentence (`common.appUpdate.*`). */
enum class UpdateFailure { Check, Unreadable, Download, Damaged, Refused, Install, Open }

/** The state of the "App updates" section. */
sealed interface UpdateStatus {
    data object Idle : UpdateStatus
    data object Checking : UpdateStatus

    /** A DEV build never looks for production versions (KS-Suite "DEV and PROD side by side"). */
    data object DevBuild : UpdateStatus
    data class UpToDate(val version: String) : UpdateStatus
    data class Available(val version: String, val sizeBytes: Long) : UpdateStatus
    data class NoInstaller(val version: String) : UpdateStatus
    data class Downloading(val version: String) : UpdateStatus
    data class Opened(val on: OpenedOn) : UpdateStatus

    /** Android: the user must allow this app to install unknown apps first. */
    data object NeedsPermission : UpdateStatus
    data class Failed(val failure: UpdateFailure, val detail: String = "") : UpdateStatus
}

/**
 * App updates from the app's GitHub releases (the suite's ks-utility `app-update` spec). The
 * implementation is JVM code shared by desktop and Android; the interface shows its state.
 */
interface UpdateService {
    /** The running version, from the git tag; `0.0.0` for a build from source. */
    val currentVersion: String
    val isDevBuild: Boolean
    val status: StateFlow<UpdateStatus>
    val autoCheck: StateFlow<Boolean>

    fun setAutoCheck(enabled: Boolean)
    fun checkNow()

    /** Downloads the update found, verifies it, and installs it or hands it to the system installer. */
    fun install()

    /** Android: opens "install unknown apps" for this app. */
    fun openInstallPermissionSettings() {}
}

/** "48.2 MB": a download size, binary units, Latin digits. */
fun formatSize(bytes: Long): String {
    val units = listOf("B", "KB", "MB", "GB")
    var v = bytes.toDouble()
    var i = 0
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    val tenths = kotlin.math.round(v * 10).toLong()
    return if (i == 0 || tenths % 10 == 0L) "${tenths / 10} ${units[i]}" else "${tenths / 10}.${tenths % 10} ${units[i]}"
}

/**
 * The update service of a DEV build: the "Check for updates" action is there, but it never asks
 * GitHub, because a DEV build must not be offered production files. It says so instead.
 */
class DevUpdateService(
    override val currentVersion: String,
    private val scope: kotlinx.coroutines.CoroutineScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default),
) : UpdateService {
    override val isDevBuild = true
    private val _status = kotlinx.coroutines.flow.MutableStateFlow<UpdateStatus>(UpdateStatus.Idle)
    override val status: StateFlow<UpdateStatus> = _status
    override val autoCheck: StateFlow<Boolean> = kotlinx.coroutines.flow.MutableStateFlow(false)

    override fun setAutoCheck(enabled: Boolean) {}
    // Every press gives a visible answer: "Checking…" for a moment, then the DEV sentence again.
    override fun checkNow() {
        if (_status.value == UpdateStatus.Checking) return
        _status.value = UpdateStatus.Checking
        scope.launch {
            delay(400)
            _status.value = UpdateStatus.DevBuild
        }
    }
    override fun install() {}
}

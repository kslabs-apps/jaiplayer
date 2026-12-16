package com.ks.jaiplayer.windows

import com.ks.jaiplayer.desktop.ExternalOpen
import com.ks.utility.playbackengine.desktop.isWebLink
import java.io.File
import java.io.RandomAccessFile
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileLock

/**
 * One KS JaiPlayer at a time on Windows: a second launch (double click in Explorer, "Open with")
 * hands its files and web links to the running app over a socket on this computer only, and exits; the running
 * window opens them and comes to the front. The first instance holds a lock file in the user's
 * app-data folder and writes the socket's port next to it.
 */
object SingleInstance {
    private val dir = com.ks.jaiplayer.desktop.DesktopVariant.cacheDir().apply { mkdirs() }
    private var lock: FileLock? = null

    /** True when this process should run the app; false after handing [files] and [links] to the running one. */
    fun claim(files: List<File>, links: List<String> = emptyList()): Boolean {
        val channel = runCatching { RandomAccessFile(File(dir, "instance.lock"), "rw").channel }.getOrNull() ?: return true
        lock = runCatching { channel.tryLock() }.getOrNull()
        if (lock != null) {
            serve()
            return true
        }
        runCatching { channel.close() }
        // Another instance runs: send it the files (nothing to send still brings it forward).
        val sent = runCatching {
            val port = File(dir, "instance.port").readText().trim().toInt()
            Socket(InetAddress.getLoopbackAddress(), port).use { s ->
                s.soTimeout = 3_000
                s.getOutputStream().bufferedWriter().use { w ->
                    w.write(MAGIC); w.newLine()
                    files.forEach { w.write(it.absolutePath); w.newLine() }
                    links.forEach { w.write(it); w.newLine() }
                }
            }
        }.isSuccess
        return !sent // If the running instance cannot be reached, run normally.
    }

    private fun serve() {
        val server = runCatching { ServerSocket(0, 8, InetAddress.getLoopbackAddress()) }.getOrNull() ?: return
        runCatching { File(dir, "instance.port").writeText(server.localPort.toString()) }
        Thread({
            while (true) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    socket.use { s ->
                        s.soTimeout = 3_000
                        val lines = s.getInputStream().bufferedReader().readLines()
                        if (lines.firstOrNull() == MAGIC) {
                            // Paths (a missing one gets the "can't be found" message, JP-026) and http(s) links: nothing else.
                            val (web, paths) = lines.drop(1).take(MAX_FILES).partition(::isWebLink)
                            ExternalOpen.open(paths.map(::File))
                            ExternalOpen.openLinks(web)
                        }
                    }
                }
            }
        }, "single-instance").apply { isDaemon = true }.start()
    }

    private const val MAGIC = "ks-jaiplayer-open-1"
    private const val MAX_FILES = 500
}

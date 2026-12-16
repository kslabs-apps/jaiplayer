package com.ks.jaiplayer.desktop

import com.ks.jaiplayer.settings.SettingsStore
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

/**
 * The settings of a self-test run: a properties file in the run's own folder, written through at once (a temporary file,
 * then a rename). The run's file is seeded with what an earlier release left, so the real start is the upgrade.
 */
internal class FileSettingsStore(private val file: File) : SettingsStore {
    private val values = Properties()

    init {
        if (file.isFile) file.reader(Charsets.UTF_8).use(values::load)
    }

    @Synchronized
    override fun getString(key: String): String? = values.getProperty(key)

    @Synchronized
    override fun putString(key: String, value: String?) {
        if (value == null) values.remove(key) else values.setProperty(key, value)
        val temporary = File(file.parentFile, file.name + ".tmp")
        temporary.writer(Charsets.UTF_8).use { values.store(it, null) }
        Files.move(temporary.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}

// Removes the other Mac chip's Skia library from the macOS app image before libVLC's plugin cache
// re-seals the bundle. Guarded with `tasks.names.contains(...)` so that when ks-utility provides
// stripOtherChipSkia tasks in bundled-vlc.gradle.kts, this file does not double-register them.
// Legacy static app.jsa archiving was removed (JP-051): ks-utility/kotlin/desktop/class-sharing.gradle.kts
// now supplies classes.jsa for the bundled Temurin 25 runtime.
if (System.getProperty("os.name").startsWith("Mac")) {
    for (type in listOf("", "Release")) {
        val taskName = "stripOtherChipSkia$type"
        if (!tasks.names.contains(taskName)) {
            val appDir = layout.buildDirectory.dir(if (type == "") "compose/binaries/main/app" else "compose/binaries/main-release/app")
            // Skiko's runtime jar holds the Skia library for both Mac chips. Compose unpacks this
            // chip's copy into the app (skiko.library.path) and the other one stays in the jar, 22 MB
            // that can never load. Removed before the plugin cache re-seals the app.
            val strip = tasks.register(taskName) {
                description = "Removes the other Mac chip's Skia library from the ${type.ifEmpty { "debug" }} app."
                dependsOn("create${type}Distributable")
                doLast {
                    val contents = appDir.get().asFile.listFiles { f -> f.name.endsWith(".app") }?.singleOrNull()
                        ?.let { File(it, "Contents/app") } ?: return@doLast
                    val unpacked = contents.list()?.filter { it.startsWith("libskiko-macos-") && it.endsWith(".dylib") }.orEmpty()
                    if (unpacked.isEmpty()) return@doLast // nothing unpacked: leave the jar as Skiko's only source
                    contents.listFiles { f -> f.name.startsWith("skiko-awt-runtime-macos-") && f.extension == "jar" }.orEmpty().forEach { jar ->
                        val unused = { name: String -> name.startsWith("libskiko-macos-") && unpacked.none { name.startsWith(it) } }
                        val names = java.util.zip.ZipFile(jar).use { zip -> zip.entries().toList().map { it.name } }
                        if (names.none(unused)) return@forEach
                        val stripped = File(jar.path + ".tmp")
                        java.util.zip.ZipFile(jar).use { zip ->
                            java.util.zip.ZipOutputStream(stripped.outputStream()).use { out ->
                                zip.entries().asSequence().filterNot { unused(it.name) }.forEach { entry ->
                                    out.putNextEntry(java.util.zip.ZipEntry(entry.name).apply { time = entry.time })
                                    zip.getInputStream(entry).use { it.copyTo(out) }
                                    out.closeEntry()
                                }
                            }
                        }
                        val saved = jar.length() - stripped.length()
                        check(stripped.renameTo(jar) || run { jar.delete(); stripped.renameTo(jar) }) { "could not replace $jar" }
                        println("Skia: removed the other chip's library from ${jar.name} (${saved / 1_048_576} MB)")
                    }
                }
            }
            tasks.matching { it.name == "vlcPluginCache$type" }.configureEach { dependsOn(strip) }
        }
    }
}

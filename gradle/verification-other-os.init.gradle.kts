// Used only when gradle/verification-metadata.xml is written (D45, specs/dependency-verification.md), never by a normal build:
//   ./gradlew --write-verification-metadata sha256 --init-script gradle/verification-other-os.init.gradle.kts resolveOtherOsArtifacts
// A Mac resolves the macOS builds of the libraries that differ per system (Skia for Compose, Compose's desktop bundle, Android's
// aapt2). CI also builds on Linux (tests, Android) and Windows (the .msi), so this resolves the Linux and Windows builds of the
// same versions, read from the macOS entries already in the file, and Gradle records their SHA-256 too.
fun otherOsNotations(metadata: File): List<String> {
    if (!metadata.isFile) return emptyList()
    val text = metadata.readText()
    val out = mutableListOf<String>()
    val component = Regex("""<component group="([^"]+)" name="([^"]+)" version="([^"]+)">""")
    for (m in component.findAll(text)) {
        val (group, name, version) = m.destructured
        when {
            // Skia and Compose's per-system bundle: org.jetbrains.skiko:skiko-awt-runtime-macos-arm64, ...:desktop-jvm-macos-arm64
            name.endsWith("-macos-arm64") -> for (os in listOf("linux-x64", "windows-x64")) {
                val other = name.removeSuffix("-macos-arm64") + "-" + os
                out += if (name.startsWith("skiko-awt-runtime")) "$group:$other:$version@jar" else "$group:$other:$version@pom"
            }
            // Android's resource tool, one jar per system: the Android jobs run on Linux.
            group == "com.android.tools.build" && name == "aapt2" -> out += "$group:$name:$version:linux@jar"
        }
    }
    return out.distinct()
}

rootProject {
    tasks.register("resolveOtherOsArtifacts") {
        description = "Resolves the Linux and Windows builds of the per-system libraries, for the verification metadata."
        val notations = otherOsNotations(rootDir.resolve("gradle/verification-metadata.xml"))
        // One configuration each: in one, two versions of a library would be narrowed to the newest.
        val each = notations.map { configurations.detachedConfiguration(dependencies.create(it)).apply { isTransitive = false } }
        doLast {
            println("Resolved ${each.sumOf { it.resolve().size }} files for other systems: ${notations.joinToString()}")
        }
    }
}

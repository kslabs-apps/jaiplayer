import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// macOS entry point and packaging (.dmg). Builds a dmg only on a Mac.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin { jvmToolchain(17) }

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(libs.ks.utility)
    implementation(libs.jna)
}

// libVLC and its LGPL plugins go into the installer (build/vlc-resources).
apply(from = rootProject.file("ks-utility/kotlin/playback-engine/bundled-vlc.gradle.kts"))
// Strips the other Mac chip's Skia library before libVLC's plugin cache re-seals the app.
apply(from = rootProject.file("gradle/app-cds.gradle.kts"))

// The video layer (native/JaiVideoLayer.m, Apple frameworks only, specs/plan-macos-playback.md):
// built for Apple Silicon, the only Mac chip, into the app's macOS resources, next to libVLC.
val videoLayer = tasks.register<Exec>("buildVideoLayer") {
    description = "Builds the macOS video layer (libjaivideolayer.dylib) into the app's resources."
    val source = rootProject.file("ks-utility/kotlin/playback-engine/native/JaiVideoLayer.m")
    val out = layout.buildDirectory.file("vlc-resources/macos/libjaivideolayer.dylib").get().asFile
    onlyIf { System.getProperty("os.name").startsWith("Mac") }
    inputs.file(source)
    outputs.file(out)
    doFirst { out.parentFile.mkdirs() }
    commandLine(
        "xcrun", "clang", "-fobjc-arc", "-O2", "-Wall", "-dynamiclib", "-arch", "arm64", "-mmacosx-version-min=11.0", "-install_name", "@rpath/libjaivideolayer.dylib",
        "-framework", "AppKit", "-framework", "AVFoundation", "-framework", "AVKit", "-framework", "CoreMedia",
        "-framework", "CoreVideo", "-framework", "QuartzCore", "-o", out.path, source.path,
    )
    mustRunAfter(tasks.matching { it.name == "bundleVlc" })
}
tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(videoLayer) }
// Compose's app image task does not notice changed resources by itself; a new helper must rebuild it.
tasks.matching { it.name == "createDistributable" || it.name == "createReleaseDistributable" }
    .configureEach { inputs.files(videoLayer.map { it.outputs.files }) }

// jpackage needs MAJOR >= 1; untagged development builds package as 1.0.0.
val versionName = (rootProject.extra["appVersionName.mac"] as String).substringBefore('-')
val installerVersion = versionName.takeIf { (it.substringBefore('.').toIntOrNull() ?: 0) >= 1 } ?: "1.0.0"

// DEV builds (-PksVariant=dev, KS-Suite "DEV and PROD side by side") install next to the
// production app: their own bundle ID, name, icon and settings, no file types claimed, no updater.
val dev = providers.gradleProperty("ksVariant").orNull == "dev"
val appName = if (dev) "JaiPlayer DEV" else "JaiPlayer"

compose.desktop {
    application {
        jvmArgs += listOf("-Djaiplayer.version=${rootProject.extra["appVersionName.mac"]}")
        mainClass = "com.ks.jaiplayer.mac.MainKt"
        jvmArgs += listOf("-Dapple.awt.application.appearance=NSAppearanceNameDarkAqua")
        // Trackpad pinch (MacIntegration.pinch) uses the JDK's macOS gesture classes.
        jvmArgs += listOf("--add-exports=java.desktop/com.apple.eawt.event=ALL-UNNAMED")
        jvmArgs += listOf(
            "-XX:+UseG1GC",
            "-Xms64m",
            "-Xmx512m",
            "-XX:MinHeapFreeRatio=20",
            "-XX:MaxHeapFreeRatio=40",
        )
        if (dev) jvmArgs += listOf("-Djaiplayer.variant=dev")
        nativeDistributions {
            targetFormats(TargetFormat.Dmg)
            packageName = appName
            packageVersion = installerVersion
            description = "JaiPlayer, a media player"
            vendor = "KS Labs"
            appResourcesRootDir.set(layout.buildDirectory.dir("vlc-resources"))
            modules("java.prefs", "java.desktop", "jdk.unsupported", "jdk.crypto.ec")
            macOS {
                bundleID = if (dev) "com.ks.jaiplayer.dev" else "com.ks.jaiplayer"
                // JaiPlayer's icon (a blue tile with a ring and a play mark) on the macOS icon grid.
                iconFile.set(project.file(if (dev) "packaging/icon-dev.icns" else "packaging/icon.icns"))
                appCategory = "public.app-category.video"
                infoPlist {
                    // Video and audio files, at rank Alternate: listed in Open With, never the default
                    // app unless the user picks it. DEV needs them too, or macOS hands it no files.
                    extraKeysRawXml = file("packaging/document-types.plist").readText()
                }
            }
        }
        // Release builds are shrunk by ProGuard (unused library code removed; names kept).
        buildTypes.release.proguard {
            isEnabled.set(true)
            obfuscate.set(false)
            configurationFiles.from(rootProject.file("shared/proguard/desktop.pro"))
        }
    }
}

// Temurin 25 for the bundled Mac runtime (hardware AES/SHA on Apple silicon) and CDS archive.
apply(from = rootProject.file("ks-utility/kotlin/desktop/mac-runtime.gradle.kts"))
apply(from = rootProject.file("ks-utility/kotlin/desktop/class-sharing.gradle.kts"))

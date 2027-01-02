import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Code used by two or more platforms: the player core and the whole interface (commonMain),
// the libVLC engine shared by macOS and Windows (desktopMain), and the Media3 engine shared by
// Android phones and Google TV (androidMain).
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

// DEV builds (-PksVariant=dev) carry the built-in self-test (specs/self-test.md): its code, its clip and the ks-utility helper are
// compiled in only then. A production build gets the stub folder src/desktopProd, so it holds none of it and ignores KS_SELFTEST.
val dev = providers.gradleProperty("ksVariant").orNull == "dev"

kotlin {
    jvmToolchain(17)

    jvm("desktop") {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    android {
        namespace = "com.ks.jaiplayer.shared"
        compileSdk = libs.versions.androidCompileSdk.get().toInt()
        minSdk = libs.versions.androidMinSdk.get().toInt()
        androidResources { enable = true }
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    sourceSets {
        commonMain.dependencies {
            // The player and its engines; the apps and plugins see its types.
            api(libs.ks.playback.engine)
            api(libs.ks.playback.ui)
            // The shared updater: its section in Settings, its pop-up and the installers.
            api(libs.ks.app.update.ui)
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.material3)
            implementation(libs.compose.resources)
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        // JVM code shared by desktop and Android (ks-utility is JVM-only): app updates and local ledger.
        val jvmSharedMain by creating {
            dependsOn(commonMain.get())
            dependencies {
                implementation(libs.ks.utility)
                implementation(libs.ks.journal)
            }
        }
        val desktopMain by getting {
            dependsOn(jvmSharedMain)
            dependencies {
                implementation(libs.ks.utility)
                implementation(libs.jna)
                implementation(libs.kotlinx.coroutines.swing)
            }
            if (dev) {
                kotlin.srcDir("src/desktopDev/kotlin")
                // The generated clip and the settings of an earlier release (selftest/resources/selftest).
                resources.srcDir("selftest/resources")
                dependencies { implementation(libs.ks.selftest) }
            } else {
                kotlin.srcDir("src/desktopProd/kotlin")
            }
        }
        val desktopTest by getting {
            if (dev) {
                kotlin.srcDir("src/desktopDevTest/kotlin")
                // The plain part of the Android self-test: its TV remote is tested here on the real TV screens.
                kotlin.srcDir("selftest/common/kotlin")
            }
            dependencies {
                implementation(libs.kotlinx.coroutines.test)
                // Skia's native library for this machine, so tests can draw video frames (VideoColourTest).
                implementation(compose.desktop.currentOs)
                // Lays the screens out at several sizes and checks nothing is cut off (LayoutSizesTest).
                @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
                implementation(compose.uiTest)
            }
        }
        androidMain.get().dependsOn(jvmSharedMain)
        androidMain.dependencies {
            implementation(libs.ks.utility)
            implementation(libs.androidx.activity.compose)
            implementation(libs.media3.exoplayer)
            implementation(libs.media3.ui.compose)
            implementation(libs.media3.session)
            implementation(libs.androidx.tvprovider)
            implementation(libs.kotlinx.coroutines.android)
        }
    }
}

// ---- Interface text: ks-utility language files → Compose resources ------------------------------
// The app's en.json / hi.json and ks-utility's shared catalogue are converted to Android-style
// strings.xml, which Compose Multiplatform resources read on every platform. Needs Node 23.6+.
val langTool = rootProject.file("ks-utility/typescript/tools/lang.mjs")
val langDir = layout.projectDirectory.dir("src/commonMain/lang")
val sharedLangDir = rootProject.layout.projectDirectory.dir("ks-utility/lang/common")
val langResources = layout.buildDirectory.dir("generated/lang/composeResources")

val languageResources by tasks.registering(Exec::class) {
    description = "Converts the language files into Compose string resources."
    inputs.dir(langDir)
    inputs.dir(sharedLangDir)
    outputs.dir(langResources)
    val out = langResources.get().asFile
    // compose, not android: Compose Multiplatform shows Android escapes (You\'re) as they are (ks-utility v0.5.0).
    commandLine("node", langTool.path, "compose", langDir.asFile.path, "--out", out.path)
}

val checkLanguageFiles by tasks.registering(Exec::class) {
    description = "Checks the language files with the KS-Suite language-file check."
    inputs.dir(langDir)
    inputs.dir(sharedLangDir)
    commandLine("node", langTool.path, "check", langDir.asFile.path)
}

tasks.named("check") { dependsOn(checkLanguageFiles, ":testReleaseVersionRules") }

compose.resources {
    publicResClass = true
    packageOfResClass = "com.ks.jaiplayer.resources"
    generateResClass = always
    customDirectory(
        sourceSetName = "commonMain",
        directoryProvider = languageResources.map { langResources.get() },
    )
}

// The tests play with the libVLC that :desktop:mac:bundleVlc copies, when it is there: never from a half-copied folder.
// Only a Mac has that task, and naming a missing one stops the build (found by CI on Linux).
if (System.getProperty("os.name").startsWith("Mac")) {
    tasks.matching { it.name == "desktopTest" }.configureEach { mustRunAfter(":desktop:mac:bundleVlc") }
}

// The libVLC integration test plays the file named by JAIPLAYER_TEST_MEDIA, when set.
tasks.withType<Test>().configureEach {
    // The interface tests start AWT, which on macOS makes the test process the active app and takes the
    // keyboard from whoever is working. As a background app it never does.
    systemProperty("apple.awt.UIElement", "true")
    // SelfTestCompiledOutTest: the build under test is a DEV build or it is not.
    systemProperty("ks.variant.dev", dev.toString())
    listOf("JAIPLAYER_TEST_MEDIA", "JAIPLAYER_VLC_LOG").forEach { name ->
        providers.environmentVariable(name).orNull?.let { environment(name, it) }
    }
}

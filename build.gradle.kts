// Plugins are declared once here and applied in the modules that use them.
plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.kmp.library) apply false
}

// ---- Versioning (never hardcoded) ----------------------------------------------------------------
// Each platform has its own version (specs/plan-per-platform.md): a tag <platform>-vX.Y.Z releases
// that platform, a plain vX.Y.Z every platform. Priority: -PversionName / -PversionCode (the release
// workflow passes them from the tag), then the higher of the platform's latest own tag and the latest
// plain tag, then a development fallback. The modules read appVersionName.<platform> and
// appVersionCode.
fun git(vararg args: String): String? = runCatching {
    val result = providers.exec {
        commandLine("git", *args)
        isIgnoreExitValue = true
    }
    if (result.result.get().exitValue == 0) result.standardOutput.asText.get().trim().ifEmpty { null } else null
}.getOrNull()

fun versionParts(v: String) = v.split('.').map { it.toIntOrNull() ?: 0 }
fun higherVersion(a: String, b: String): String {
    val x = versionParts(a)
    val y = versionParts(b)
    for (i in 0 until maxOf(x.size, y.size)) {
        val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
        if (d != 0) return if (d > 0) a else b
    }
    return a
}
val plainTagVersion: String? = git("describe", "--tags", "--abbrev=0", "--match", "v[0-9]*")?.removePrefix("v")

// DEV builds (-PksVariant=dev, KS-Suite "DEV and PROD side by side") install next to production.
val devVariant = providers.gradleProperty("ksVariant").orNull == "dev"

/** The tag a CI release run builds (vX.Y.Z or <platform>-vX.Y.Z), or null outside a tag run. */
val releaseTag: String? = providers.environmentVariable("GITHUB_REF_NAME").orNull
    ?.takeIf { providers.environmentVariable("GITHUB_REF_TYPE").orNull == "tag" }

/** Platforms: android, google-tv, mac, windows (the tag prefixes). */
fun appVersionNameOf(platform: String): String = ReleaseVersions.choose(
    dev = devVariant,
    devVersion = providers.gradleProperty("ksDevVersion").orNull,
    tag = releaseTag,
    versionName = providers.gradleProperty("versionName").orNull,
) {
    listOfNotNull(
        plainTagVersion,
        git("describe", "--tags", "--abbrev=0", "--match", "$platform-v[0-9]*")?.removePrefix("$platform-v"),
    ).reduceOrNull(::higherVersion)
}


val appVersionCode: Int =
    providers.gradleProperty("versionCode").orNull?.toIntOrNull()
        ?: git("rev-list", "--count", "HEAD")?.toIntOrNull()
        ?: 1

for (platform in listOf("android", "google-tv", "mac", "windows")) extra["appVersionName.$platform"] = appVersionNameOf(platform)
extra["appVersionCode"] = appVersionCode

// ---- The two Android apps: phone (mobile/android) and Google TV (tv/google-tv) ---------------------
// Separate APKs and AABs with the same package name, version and keystore, so other KS apps hand
// playback to com.ks.jaiplayer whichever one is installed, and each updates over itself. Google
// Play needs a different versionCode for every bundle of one app: the TV app adds TV_CODE_OFFSET,
// which also stops the phone build from being installed over the TV build (a lower code).
val TV_CODE_OFFSET = 1_000_000_000
val keystoreProperties = java.util.Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use(::load)
}

// Blank counts as missing: GitHub Actions passes an unset secret as an empty string.
fun signingValue(env: String, key: String): String? =
    providers.environmentVariable(env).orNull?.takeIf { it.isNotBlank() }
        ?: keystoreProperties.getProperty(key)?.takeIf { it.isNotBlank() }

// DEV builds: application ID + ".dev" (so their own data), "JaiPlayer DEV", DEV-marked icon and
// banner, and no updater. Production's ID, name and signing are unchanged; DEV signs with the DEV
// keystore secrets.

// -PksCheckFiles=<folder> points the version checks at other built files, a published release's say.
val checkedFiles: String? = providers.gradleProperty("ksCheckFiles").orNull

val androidCompileSdk = libs.versions.androidCompileSdk.get().toInt()
val androidMinSdk = libs.versions.androidMinSdk.get().toInt()
val androidTargetSdk = libs.versions.androidTargetSdk.get().toInt()
val androidNdk = libs.versions.androidNdk.get()

subprojects {
    plugins.withId("com.android.application") {
        val tv = path == ":tv:google-tv"
        extensions.configure<com.android.build.api.dsl.ApplicationExtension> {
            compileSdk = androidCompileSdk
            // The NDK that built shared/ffmpeg also strips its library when packaging.
            ndkVersion = androidNdk
            defaultConfig {
                applicationId = "com.ks.jaiplayer"
                minSdk = androidMinSdk
                targetSdk = androidTargetSdk
                versionCode = appVersionCode + if (tv) TV_CODE_OFFSET else 0
                versionName = appVersionNameOf(if (tv) "google-tv" else "android")
                manifestPlaceholders["appLabel"] = if (devVariant) "JaiPlayer DEV" else "JaiPlayer"
                if (devVariant) applicationIdSuffix = ".dev"
                // The built-in self-test (shared/selftest/android, specs/self-test.md): a separate test APK that runs inside this app.
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                providers.gradleProperty("ks.selftest").orNull?.let { testInstrumentationRunnerArguments["ks.selftest"] = it }
                if (tv) manifestPlaceholders["tvBanner"] = if (devVariant) "@drawable/tv_banner_dev" else "@drawable/tv_banner"
            }
            if (devVariant) {
                sourceSets.getByName("main").res.srcDir(rootProject.file("shared/android-dev/res"))
            }
            // The self-test: the same suite for the phone and the TV (it asks the app which one it is), with the generated clip.
            sourceSets.getByName("androidTest").kotlin.srcDir(rootProject.file("shared/selftest/android/kotlin"))
            sourceSets.getByName("androidTest").kotlin.srcDir(rootProject.file("shared/selftest/common/kotlin"))
            sourceSets.getByName("androidTest").assets.srcDir(rootProject.file("shared/selftest/resources"))
            val storeFilePath = signingValue("SIGNING_STORE_FILE", "storeFile")
            if (storeFilePath != null) {
                signingConfigs.create("release") {
                    storeFile = file(storeFilePath)
                    storePassword = signingValue("SIGNING_STORE_PASSWORD", "storePassword")
                    keyAlias = signingValue("SIGNING_KEY_ALIAS", "keyAlias")
                    keyPassword = signingValue("SIGNING_KEY_PASSWORD", "keyPassword")
                }
            }
            // R8 removes unused code and resources: a smaller APK/AAB and a faster start (also for the
            // `play` build, which starts from this one). Libraries bring their own keep rules.
            buildTypes.getByName("release") {
                isMinifyEnabled = true
                isShrinkResources = true
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
                signingConfig = signingConfigs.findByName("release")
            }
            // The Google Play build (the AABs, ks-utility release workflow `play-build-type`): the
            // release build without the in-app updater, which Play forbids.
            buildTypes.create("play") {
                initWith(buildTypes.getByName("release"))
                matchingFallbacks += "release"
            }
            sourceSets.getByName("play").manifest.srcFile(rootProject.file("shared/android-play/AndroidManifest.xml"))
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            androidResources { localeFilters += listOf("en", "hi") }
        }
        dependencies.add("implementation", project(":shared"))
        // androidTest only, so no APK a user installs holds it (ks-suite-check: dev-only dependency).
        for (notation in listOf(libs.androidx.test.runner, libs.androidx.test.ext.junit, libs.androidx.test.uiautomator, libs.ks.selftest)) {
            dependencies.add("androidTestImplementation", notation)
        }
        // An APK or AAB that reports anything but this build's version fails the build.
        run {
            val version = appVersionNameOf(if (tv) "google-tv" else "android")
            val sdk = extensions.getByType<com.android.build.api.variant.ApplicationAndroidComponentsExtension>().sdkComponents.sdkDirectory
            for ((builds, kind, folder) in listOf(
                Triple("assembleRelease", "apk", "outputs/apk/release"),
                Triple("bundleRelease", "aab", "outputs/bundle/release"),
                Triple("bundlePlay", "aab", "outputs/bundle/play"),
            )) {
                val check = tasks.register<CheckBuiltVersion>("checkVersionOf" + builds.replaceFirstChar { it.uppercase() }) {
                    this.kind.set(kind)
                    expected.set(version)
                    dev.set(devVariant)
                    files.from(checkedFiles ?: layout.buildDirectory.dir(folder))
                    if (kind == "apk") androidSdk.set(sdk)
                }
                tasks.matching { it.name == builds }.configureEach { finalizedBy(check) }
            }
        }
    }
}

// ---- The desktop installers ------------------------------------------------------------------------
// After a dmg or msi is built, the file itself and the app inside it must report this build's
// version. DEV builds are checked too, so the check has run on both runners before a release.
run {
    for ((module, platform, kind, task) in listOf(
        listOf(":desktop:mac", "mac", "dmg", "packageReleaseDmg"),
        listOf(":desktop:windows", "windows", "msi", "packageReleaseMsi"),
    )) {
        findProject(module)?.let { desktop ->
            val version = appVersionNameOf(platform)
            desktop.afterEvaluate {
                val check = tasks.register<CheckBuiltVersion>("checkBuiltVersion") {
                    this.kind.set(kind)
                    expected.set(version)
                    dev.set(devVariant)
                    files.from(checkedFiles ?: layout.buildDirectory.dir("compose/binaries/main-release/$kind"))
                    if (kind == "msi") appImage.from(layout.buildDirectory.dir("compose/binaries/main-release/app"))
                }
                tasks.matching { it.name == task }.configureEach { finalizedBy(check) }
            }
        }
    }
}

// The rules themselves, checked with every test run (:shared:check).
tasks.register<TestReleaseVersionRules>("testReleaseVersionRules")

// ---- Release versions (specs/release-version-check.md) ---------------------------------------------

object ReleaseVersions {
    private val PLAIN = Regex("""\d+\.\d+\.\d+""")
    private val TAG = Regex("""(?:[a-z-]+-)?v(\d+\.\d+\.\d+)""")

    /**
     * The version a build carries. A DEV build takes the DEV version it is given. A production
     * build takes it from the release tag, else -PversionName, else the latest git tag, and never
     * from the DEV version, which ks-utility's release workflow passes on production runs too.
     * Without any, "0.0.0": a build from source, which never checks for updates by itself.
     */
    fun choose(dev: Boolean, devVersion: String?, tag: String?, versionName: String?, fromGit: () -> String?): String {
        if (dev) devVersion?.takeIf { it.isNotBlank() }?.let { return it }
        if (!dev && tag != null) {
            return TAG.matchEntire(tag)?.groupValues?.get(1) ?: throw GradleException("Not a release tag: $tag")
        }
        val chosen = versionName?.takeIf { it.isNotBlank() } ?: fromGit() ?: "0.0.0"
        if (!dev && !PLAIN.matches(chosen)) throw GradleException("A production build needs a version X.Y.Z, not $chosen")
        return chosen
    }

    /** Why a built file reporting [found] is wrong for a build of [expected], or null. */
    fun problem(file: String, expected: String, found: String?, dev: Boolean = false): String? = when {
        found.isNullOrBlank() -> "$file reports no version"
        !dev && "-dev" in found -> "$file reports the DEV version $found"
        found != expected -> "$file reports $found, not $expected"
        else -> null
    }
}

/** Reads the version out of each built release file and fails the build when it is wrong. */
abstract class CheckBuiltVersion : DefaultTask() {
    @get:Input abstract val kind: Property<String>
    @get:Input abstract val expected: Property<String>
    @get:Input abstract val dev: Property<Boolean>
    @get:Internal abstract val files: ConfigurableFileCollection
    @get:Internal abstract val appImage: ConfigurableFileCollection
    @get:Internal abstract val androidSdk: DirectoryProperty

    private companion object {
        /** PowerShell that prints an msi's ProductVersion (§ stands for the dollar sign). */
        val MSI_VERSION_SCRIPT = """
param([string]§Msi)
§ErrorActionPreference = 'Stop'
§installer = New-Object -ComObject WindowsInstaller.Installer
§db = §installer.GetType().InvokeMember('OpenDatabase', 'InvokeMethod', §null, §installer, @(§Msi, 0))
§view = §db.GetType().InvokeMember('OpenView', 'InvokeMethod', §null, §db, @("SELECT Value FROM Property WHERE Property='ProductVersion'"))
§view.GetType().InvokeMember('Execute', 'InvokeMethod', §null, §view, §null) | Out-Null
§record = §view.GetType().InvokeMember('Fetch', 'InvokeMethod', §null, §view, §null)
§record.GetType().InvokeMember('StringData', 'GetProperty', §null, §record, @(1))
""".trimIndent()
    }

    private fun run(vararg command: String): String {
        val process = ProcessBuilder(*command).redirectErrorStream(true).start()
        val out = process.inputStream.bufferedReader().readText()
        if (process.waitFor() != 0) throw GradleException("${command.first()} failed: $out")
        return out
    }

    /** `-Djaiplayer.version=` in the launcher configuration of the app in [root]: what the app reports. */
    private fun appVersionIn(root: File): String? = root.walkTopDown().filter { it.extension == "cfg" }
        .flatMap { it.readLines().asSequence() }
        .firstNotNullOfOrNull { Regex("""-Djaiplayer\.version=(\S+)""").find(it)?.groupValues?.get(1) }

    @TaskAction fun check() {
        val extension = kind.get()
        val built = files.asFileTree.files.filter { it.extension == extension }
        if (built.isEmpty()) throw GradleException("No $extension to check in ${files.files}")
        val want = expected.get()
        val problems = mutableListOf<String>()
        fun see(what: String, found: String?, expectedHere: String = want) {
            logger.lifecycle("$what: $found")
            ReleaseVersions.problem(what, expectedHere, found, dev.get())?.let(problems::add)
        }
        // The installers' own version fields hold numbers only (a DEV build's suffix is the app's).
        val numbers = want.substringBefore('-')
        for (file in built) when (extension) {
            "apk" -> {
                val tools = androidSdk.get().asFile.resolve("build-tools").listFiles().orEmpty().sortedBy { it.name }
                val aapt = tools.last().resolve(if (System.getProperty("os.name").startsWith("Windows")) "aapt2.exe" else "aapt2")
                see("${file.name} versionName", Regex("versionName='([^']*)'").find(run(aapt.path, "dump", "badging", file.path))?.groupValues?.get(1))
            }
            "aab" -> {
                // The bundle's manifest is a protocol buffer; the version name is a string in it.
                val manifest = java.util.zip.ZipFile(file).use { zip ->
                    zip.getInputStream(zip.getEntry("base/manifest/AndroidManifest.xml")).readBytes().toString(Charsets.ISO_8859_1)
                }
                val after = manifest.substringAfter("versionName", "")
                val found = Regex("""\d+\.\d+\.\d+(-dev(\+[0-9A-Za-z]+)?)?""").find(after)?.value
                see("${file.name} versionName", found)
            }
            "dmg" -> {
                val mount = temporaryDir.resolve("mount").apply { mkdirs() }
                run("hdiutil", "attach", "-nobrowse", "-readonly", "-mountpoint", mount.path, file.path)
                try {
                    val app = mount.listFiles().orEmpty().single { it.extension == "app" }
                    see("${file.name} Info.plist CFBundleShortVersionString",
                        run("plutil", "-extract", "CFBundleShortVersionString", "raw", app.resolve("Contents/Info.plist").path).trim(), numbers)
                    see("${file.name} app version", appVersionIn(app.resolve("Contents/app")))
                } finally {
                    run("hdiutil", "detach", mount.path)
                }
            }
            "msi" -> {
                // As a script file: Windows mangles the quotes of a script given on the command line.
                val script = temporaryDir.resolve("msi-version.ps1").apply { writeText(MSI_VERSION_SCRIPT.replace('§', '$')) }
                see("${file.name} ProductVersion", run("powershell", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", script.path, file.absolutePath).trim().lines().last().trim(), numbers)
                see("${file.name} app version", appImage.files.firstNotNullOfOrNull(::appVersionIn))
            }
        }
        if (problems.isNotEmpty()) throw GradleException("Release version check failed (expected $want): ${problems.joinToString("; ")}")
    }
}

/** The version rules against the cases that matter, the 1.12.0 release's among them. */
abstract class TestReleaseVersionRules : DefaultTask() {
    @TaskAction fun test() {
        fun expect(what: String, want: Any?, got: Any?) {
            if (want != got) throw GradleException("$what: expected $want, got $got")
        }
        fun fails(what: String, block: () -> Unit) {
            if (runCatching(block).isSuccess) throw GradleException("$what: expected a failure")
        }
        val git = { "1.11.3" }
        // 1.12.0: a production tag run that was also given the DEV version.
        expect("production ignores the DEV version", "1.12.1",
            ReleaseVersions.choose(false, "1.12.1-dev+9d9a815", "v1.12.1", "1.12.1", git))
        expect("production takes the tag", "1.12.1", ReleaseVersions.choose(false, null, "v1.12.1", "9.9.9", git))
        expect("a platform tag", "1.12.1", ReleaseVersions.choose(false, null, "google-tv-v1.12.1", null, git))
        expect("production without a tag", "1.12.1", ReleaseVersions.choose(false, "1.12.1-dev+abc", null, "1.12.1", git))
        expect("production from git", "1.11.3", ReleaseVersions.choose(false, null, null, null, git))
        expect("from source", "0.0.0", ReleaseVersions.choose(false, null, null, null) { null })
        expect("DEV takes the DEV version", "1.12.1-dev+abc1234", ReleaseVersions.choose(true, "1.12.1-dev+abc1234", null, "1.12.1", git))
        fails("a DEV version name on production") { ReleaseVersions.choose(false, null, null, "1.12.1-dev+abc", git) }
        fails("a tag that is not a release") { ReleaseVersions.choose(false, null, "v1.12.1-rc1", null, git) }
        expect("a right file", null, ReleaseVersions.problem("a.apk", "1.12.1", "1.12.1"))
        expect("a right DEV file", null, ReleaseVersions.problem("a.apk", "1.12.1-dev+abc", "1.12.1-dev+abc", dev = true))
        for (bad in listOf("1.12.1-dev+9d9a815", "1.12.0", "", null)) {
            if (ReleaseVersions.problem("a.apk", "1.12.1", bad) == null) throw GradleException("accepted the version $bad")
        }
        logger.lifecycle("Release version rules: all cases pass")
    }
}

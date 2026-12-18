pluginManagement {
    repositories {
        google()
        mavenCentral()
        // Google's copy of Maven Central, used when Central refuses a CI runner (rate limits).
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Google's copy of Maven Central, used when Central refuses a CI runner (rate limits).
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
    }
}

rootProject.name = "ks-jaiplayer"

// Generic KS-Suite helpers (com.ks:utility), the playback engine and the shared player screen,
// from the pinned submodule.
includeBuild("ks-utility/kotlin")
includeBuild("ks-utility/kotlin/utility-app-update-ui")
includeBuild("ks-utility/kotlin/playback-engine")
includeBuild("ks-utility/kotlin/playback-ui")

include(":shared")
include(":desktop:mac", ":desktop:windows")
// A sample third-party plugin for the desktop apps; never part of an installer.
include(":desktop:plugin-sample")
include(":mobile:android", ":tv:google-tv")

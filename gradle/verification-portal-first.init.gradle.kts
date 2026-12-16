// Asks the Gradle Plugin Portal first for plugins, in every build (ks-utility's included builds too), so a write records the
// Portal's copies of files it serves differently from Maven Central (specs/dependency-verification.md, JP-040).
beforeSettings {
    pluginManagement.repositories.gradlePluginPortal()
}

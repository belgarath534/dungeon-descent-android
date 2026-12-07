pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Google's mirror of Maven Central first: Central limits downloads of
        // Robolectric's large jars per IP, which shared CI machines hit.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "DungeonDescent"
// core: the game's rules in plain Kotlin (a port of the iPhone's DungeonCore),
// tested on any computer. app: the Android screens.
// music: the game's music, an install-time asset pack (Google Play).
include(":core", ":app", ":music")

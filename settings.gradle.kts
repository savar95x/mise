pluginManagement {
    repositories {
        google()
        // Google's mirror of Maven Central first (CI hit Sonatype's 429 rate limit in 0.45 and 0.51); the real
        // Maven Central stays as the fallback for anything the mirror lacks.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Google's mirror of Maven Central first (CI hit Sonatype's 429 rate limit in 0.45 and 0.51); the real
        // Maven Central stays as the fallback for anything the mirror lacks.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
rootProject.name = "Rivedi"
include(":app")

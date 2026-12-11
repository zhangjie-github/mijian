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
        mavenCentral()
    }
}

rootProject.name = "MijianKeepass"
include(":app")
include(":database")
include(":crypto")
include(":crypto-spike")
include(":crypto-api")
include(":crypto-bc")
include(":database-core")
include(":core")
include(":vault-kdbx")
include(":platform-android")
include(":platform-desktop")
include(":desktop-app")

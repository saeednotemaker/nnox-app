pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}
rootProject.name = "Nnox"
include(":app")
include(":Bcore")
include(":Bcore:black-fake")
include(":Bcore:black-hook")
include(":Bcore:pine-xposed")
include(":Bcore:pine-core")
include(":Bcore:pine-xposed-res")
include(":android-mirror")

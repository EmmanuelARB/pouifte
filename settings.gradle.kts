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

rootProject.name = "pouifte"



// :domain is pure Kotlin/JVM (rules, physics, protocols, geometry): a separate JVM module makes any
// Android import a compile error. :app is the Android app.
include(":domain")
include(":app")

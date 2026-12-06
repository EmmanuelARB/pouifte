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

// Pure Kotlin/JVM: rules, physics, protocols, geometry. A separate JVM module makes any Android
// import a compile error, which is the point. The Android app module comes after the data model.
include(":domain")

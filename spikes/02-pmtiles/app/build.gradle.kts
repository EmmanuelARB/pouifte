plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

// No Compose here: the spike measures MapLibre's own MapView rendering, plain Views keep it isolated.
android {
    namespace = "app.pouifte.spike.map"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.pouifte.spike.map"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
    }

    // Reuse the pure-Kotlin PMTiles extraction code of spike 2b without copying it.
    sourceSets["main"].java.srcDir("../../02b-extract/src/main/kotlin")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.activity)
    implementation(libs.maplibre.android)
}

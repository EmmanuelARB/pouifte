// Pure Kotlin/JVM: this code is meant for the app's Android-free domain layer.
plugins {
    kotlin("jvm") version "2.4.20"
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}

tasks.test {
    // Fixtures are read relative to the project directory.
    workingDir = projectDir
}

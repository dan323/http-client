// Lets Gradle download the JDK 21 toolchain (`jvmToolchain(21)`) when it is not installed.
// The version is written here because the settings `plugins` block cannot read gradle/libs.versions.toml.
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "http-client"

include(":core", ":adapters", ":view-model", ":cli", ":intellij-plugin", ":desktop", ":mock-server", ":mcp-server", ":quality-reports", ":user-guide")

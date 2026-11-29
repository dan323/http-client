// Build-only project (not shipped, not in the coverage report): holds the user guide (site/, built by Jekyll
// in the Pages workflow) and generates the parts of it that come from the code. See README.md.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

repositories {
    google()
}

dependencies {
    implementation(project(":core"))
    implementation(project(":adapters"))
    implementation(project(":desktop"))
    implementation(project(":cli"))
    implementation(project(":mock-server"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    // Renders the composables headless (runDesktopComposeUiTest); used by a program here, not by tests.
    implementation(compose.desktop.uiTestJUnit4)
}

val guideDir = layout.projectDirectory.dir("site")
val samplesDir = rootProject.layout.projectDirectory.dir("samples")

tasks.register<JavaExec>("desktopScreenshots") {
    group = "documentation"
    description = "Renders the desktop screenshots of the user guide into user-guide/site/assets/desktop (commit the ones made on Linux)."
    mainClass = "com.dan323.httpclient.guide.DesktopScreenshotsKt"
    classpath = sourceSets.main.get().runtimeClasspath
    args(guideDir.dir("assets/desktop").asFile.path, samplesDir.asFile.path)
    systemProperty("java.awt.headless", "true")
}

tasks.register<JavaExec>("cliTranscripts") {
    group = "documentation"
    description = "Fills the httpc transcripts of the user guide with real output against the mock server."
    mainClass = "com.dan323.httpclient.guide.CliTranscriptsKt"
    classpath = sourceSets.main.get().runtimeClasspath
    args(samplesDir.asFile.path, guideDir.file("cli.md").asFile.path)
}

tasks.register<Exec>("checkLinks") {
    group = "verification"
    description = "Checks the guide's links into the repository, between its pages and to its images (needs bash; CI runs it in guide-build.yml)."
    workingDir = rootProject.projectDir
    commandLine("bash", "user-guide/check-links.sh")
}
